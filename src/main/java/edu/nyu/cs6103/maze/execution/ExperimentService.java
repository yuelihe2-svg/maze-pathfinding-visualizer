package edu.nyu.cs6103.maze.execution;

import edu.nyu.cs6103.maze.model.GridSnapshot;
import edu.nyu.cs6103.maze.model.SampleMaps;
import edu.nyu.cs6103.maze.planning.RoutePlanner;
import edu.nyu.cs6103.maze.planning.RouteOptimizer;
import edu.nyu.cs6103.maze.planning.RouteOptimization;
import edu.nyu.cs6103.maze.planning.RouteRequest;
import edu.nyu.cs6103.maze.planning.RouteResult;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.SearchOptions;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import edu.nyu.cs6103.maze.search.SearchResult;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.BiFunction;
import javax.swing.SwingUtilities;

/** Owns search concurrency and session validity. No search executes on the caller/EDT. */
public final class ExperimentService implements AutoCloseable {
    public static final int MAX_SEARCH_WORKERS = 2;
    public static final int QUEUE_CAPACITY = 16;

    @FunctionalInterface
    interface SearchRunner {
        SearchResult search(Algorithm algorithm, GridSnapshot snapshot, SearchOptions options);
    }

    private static final class Session {
        final long id;
        final SessionUpdate.Mode mode;
        final Instant startedAt = Instant.now();
        final List<SessionUpdate.Run> runs;
        final List<FutureTask<Void>> tasks = new ArrayList<>();
        final AtomicBoolean cancelled = new AtomicBoolean();
        final Consumer<SessionUpdate> listener;
        long revision;
        int nextRun;

        Session(long id, SessionUpdate.Mode mode, List<SessionUpdate.Run> runs, Consumer<SessionUpdate> listener) {
            this.id = id;
            this.mode = mode;
            this.runs = new ArrayList<>(runs);
            this.listener = listener;
        }

        SessionUpdate snapshot() { return new SessionUpdate(id, mode, startedAt, runs, cancelled.get()); }
    }

    private final ThreadPoolExecutor workers;
    private final Executor callbacks;
    private final SearchRunner runner;
    private final BiFunction<RouteRequest, SearchOptions, RouteResult> routeRunner;
    private final BiFunction<RouteRequest, SearchOptions, RouteOptimization> optimizer;
    private Session current;
    private RouteSession route;
    private long nextSessionId;
    private boolean closed;

    /** Callbacks are delivered on the EDT and checked for staleness there. */
    public ExperimentService() { this(SwingUtilities::invokeLater); }

    public ExperimentService(Executor callbacks) {
        this(callbacks, (algorithm, map, options) -> algorithm.search(map, options));
    }

    ExperimentService(Executor callbacks, SearchRunner runner) {
        this(callbacks, runner, new RoutePlanner()::plan);
    }

    /** Alternate planner for integration testing; shares the same bounded search pool. */
    public ExperimentService(Executor callbacks, BiFunction<RouteRequest, SearchOptions, RouteResult> routeRunner) {
        this(callbacks, (algorithm, map, options) -> algorithm.search(map, options), routeRunner);
    }

    private ExperimentService(Executor callbacks, SearchRunner runner,
                              BiFunction<RouteRequest, SearchOptions, RouteResult> routeRunner) {
        this(callbacks, runner, routeRunner, new RouteOptimizer()::optimize);
    }

    public ExperimentService(Executor callbacks, BiFunction<RouteRequest, SearchOptions, RouteResult> routeRunner,
                             BiFunction<RouteRequest, SearchOptions, RouteOptimization> optimizer) {
        this(callbacks, (algorithm, map, options) -> algorithm.search(map, options), routeRunner, optimizer);
    }

    private ExperimentService(Executor callbacks, SearchRunner runner,
                              BiFunction<RouteRequest, SearchOptions, RouteResult> routeRunner,
                              BiFunction<RouteRequest, SearchOptions, RouteOptimization> optimizer) {
        this.callbacks = Objects.requireNonNull(callbacks, "callbacks");
        this.runner = Objects.requireNonNull(runner, "runner");
        this.routeRunner = Objects.requireNonNull(routeRunner, "routeRunner");
        this.optimizer = Objects.requireNonNull(optimizer, "optimizer");
        AtomicInteger number = new AtomicInteger();
        workers = new ThreadPoolExecutor(MAX_SEARCH_WORKERS, MAX_SEARCH_WORKERS, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY), task -> {
                    Thread thread = new Thread(task, "maze-search-" + number.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                }, new ThreadPoolExecutor.AbortPolicy());
    }

    public long startSearch(GridSnapshot map, Algorithm algorithm, Consumer<SessionUpdate> listener) {
        return start(SessionUpdate.Mode.SINGLE, List.of(pending("interactive", map, algorithm)), listener);
    }

    public long startComparison(GridSnapshot map, Algorithm left, Algorithm right,
                                Consumer<SessionUpdate> listener) {
        if (left == right) { throw new IllegalArgumentException("Choose two distinct algorithms"); }
        return start(SessionUpdate.Mode.COMPARISON,
                List.of(pending("interactive", map, left), pending("interactive", map, right)), listener);
    }

    public long startPresetBatch(Consumer<SessionUpdate> listener) {
        return startBatch(SampleMaps.presets(), listener);
    }

    public long startBatch(List<SampleMaps.Sample> samples, Consumer<SessionUpdate> listener) {
        samples = List.copyOf(samples);
        if (samples.isEmpty() || samples.size() > BatchPlan.MAX_MAPS) {
            throw new IllegalArgumentException("A batch needs 1–" + BatchPlan.MAX_MAPS + " maps.");
        }
        var ids = new java.util.HashSet<String>();
        List<SessionUpdate.Run> runs = new ArrayList<>();
        for (SampleMaps.Sample sample : samples) {
            if (sample.id() == null || sample.id().isBlank() || !ids.add(sample.id())) {
                throw new IllegalArgumentException("Batch map IDs must be nonempty and unique.");
            }
            for (Algorithm algorithm : Algorithm.values()) {
                runs.add(pending(sample.id(), sample.snapshot(), algorithm));
            }
        }
        return start(SessionUpdate.Mode.BATCH, runs, listener);
    }

    private static SessionUpdate.Run pending(String mapId, GridSnapshot map, Algorithm algorithm) {
        return new SessionUpdate.Run(mapId, map, algorithm, Optional.empty());
    }

    private synchronized long start(SessionUpdate.Mode mode, List<SessionUpdate.Run> runs,
                                    Consumer<SessionUpdate> listener) {
        Objects.requireNonNull(listener, "listener");
        if (closed) { throw new IllegalStateException("Execution service is closed"); }
        if (isBusy() && (mode == SessionUpdate.Mode.BATCH || current != null && current.mode == SessionUpdate.Mode.BATCH)) {
            throw new IllegalStateException("Another session is running. Cancel it before starting a batch or search.");
        }
        Session previous = current;
        Session session = new Session(++nextSessionId, mode, runs, listener);
        current = session; // Invalidate old callbacks before interrupting their work.
        discardRoute();
        if (previous != null) { cancelTasks(previous); }
        // Two consumers drain a bounded plan instead of enqueuing hundreds of search jobs.
        for (int index = 0; index < Math.min(MAX_SEARCH_WORKERS, runs.size()); index++) {
            session.tasks.add(new FutureTask<>(() -> { consume(session); return null; }));
        }
        publish(session);
        for (int index = 0; index < session.tasks.size(); index++) {
            if (current != session || session.cancelled.get() || closed) { break; }
            try {
                workers.execute(session.tasks.get(index));
            } catch (RejectedExecutionException rejected) {
                for (FutureTask<Void> task : session.tasks) { task.cancel(true); workers.remove(task); }
                for (int row = 0; row < session.runs.size(); row++) {
                    SessionUpdate.Run run = session.runs.get(row);
                    if (run.result().isEmpty()) {
                        session.runs.set(row, new SessionUpdate.Run(run.mapId(), run.snapshot(), run.algorithm(),
                                Optional.of(SearchResult.error(run.algorithm(), "Search queue is unavailable; try again."))));
                    }
                }
                publish(session); break;
            }
        }
        return session.id;
    }

    private void consume(Session session) {
        while (true) {
            int index; SessionUpdate.Run run;
            synchronized (this) {
                if (closed || current != session || session.cancelled.get() || Thread.currentThread().isInterrupted()
                        || session.nextRun >= session.runs.size()) { return; }
                index = session.nextRun++; run = session.runs.get(index);
                if (run.result().isPresent()) { continue; }
            }
            execute(session, index, run);
        }
    }

    private void execute(Session session, int index, SessionUpdate.Run run) {
        SearchResult result;
        try {
            result = Objects.requireNonNull(runner.search(run.algorithm(), run.snapshot(),
                    new SearchOptions(session.mode != SessionUpdate.Mode.BATCH, session.cancelled::get)), "search result");
            if (result.algorithm() != run.algorithm()) {
                throw new IllegalStateException("Search returned the wrong algorithm");
            }
        } catch (RuntimeException failure) {
            String message = failure.getMessage();
            result = SearchResult.error(run.algorithm(), message == null || message.isBlank()
                    ? failure.getClass().getSimpleName() : message);
        }
        finish(session, index, result);
    }

    private synchronized void finish(Session session, int index, SearchResult result) {
        if (closed || current != session || session.cancelled.get() || session.runs.get(index).result().isPresent()) { return; }
        SessionUpdate.Run run = session.runs.get(index);
        session.runs.set(index, new SessionUpdate.Run(run.mapId(), run.snapshot(), run.algorithm(), Optional.of(result)));
        publish(session);
    }

    /** Coalesce progress and reject stale results/errors at delivery time, including queued EDT callbacks. */
    private void publish(Session session) {
        long revision = ++session.revision;
        SessionUpdate update = session.snapshot();
        callbacks.execute(() -> {
            synchronized (ExperimentService.this) {
                if (!closed && current == session && session.revision == revision) {
                    session.listener.accept(update);
                }
            }
        });
    }

    public synchronized boolean isBusy() {
        return current != null && !current.snapshot().finished() || route != null && !route.update.finished();
    }

    private static final class RouteSession {
        final AtomicBoolean cancelled = new AtomicBoolean();
        final Consumer<RouteUpdate> listener;
        RouteUpdate update;
        FutureTask<Void> task;
        RouteSession(long id, RouteRequest request, Consumer<RouteUpdate> listener) {
            this.listener = listener;
            update = new RouteUpdate(id, request, RouteUpdate.State.RUNNING, Optional.empty(), null);
        }
    }

    /** Runs the entire fixed-order route on one of the existing two workers, without replay traces. */
    public synchronized long startRoute(RouteRequest request, Consumer<RouteUpdate> listener) {
        return startRoute(request, false, listener);
    }

    /** Both modes share cancellation, stale-result guards and the bounded worker pool. */
    public synchronized long startRoute(RouteRequest request, boolean optimize, Consumer<RouteUpdate> listener) {
        return startRoute(request, optimize, false, listener);
    }

    /** GUI routes capture segment traces; pairwise optimization searches remain metrics-only. */
    public synchronized long startRoute(RouteRequest request, boolean optimize, boolean captureTrace, Consumer<RouteUpdate> listener) {
        Objects.requireNonNull(request); Objects.requireNonNull(listener);
        if (closed) { throw new IllegalStateException("Execution service is closed"); }
        if (current != null && current.mode == SessionUpdate.Mode.BATCH && isBusy()) {
            throw new IllegalStateException("Cancel the batch before planning a route.");
        }
        invalidate();
        RouteSession session = new RouteSession(++nextSessionId, request, listener);
        route = session;
        session.task = new FutureTask<>(() -> {
            try {
                if (optimize) {
                    var comparison = Objects.requireNonNull(optimizer.apply(request,
                            new SearchOptions(captureTrace, session.cancelled::get)), "optimization");
                    if (!comparison.request().equals(request)) { throw new IllegalStateException("Optimizer returned a different request"); }
                    if (comparison.outcome() == SearchOutcome.CANCELLED) {
                        finishRoute(session, RouteUpdate.State.CANCELLED, null, null);
                    } else {
                        finishRoute(session, RouteUpdate.State.FINISHED,
                                comparison.optimized().or(() -> comparison.original()).orElseThrow(), null, comparison);
                    }
                    return null;
                }
                RouteResult result = Objects.requireNonNull(routeRunner.apply(request,
                        new SearchOptions(captureTrace, session.cancelled::get)), "route result");
                if (!result.request().equals(request)) { throw new IllegalStateException("Planner returned a different request"); }
                finishRoute(session, result.outcome() == SearchOutcome.CANCELLED ? RouteUpdate.State.CANCELLED : RouteUpdate.State.FINISHED,
                        result.outcome() == SearchOutcome.CANCELLED ? null : result, null);
            } catch (RuntimeException failure) {
                String message = failure.getMessage();
                finishRoute(session, RouteUpdate.State.ERROR, null,
                        message == null || message.isBlank() ? failure.getClass().getSimpleName() : message);
            }
            return null;
        });
        publishRoute(session);
        if (route == session && !session.cancelled.get() && !closed) {
            try { workers.execute(session.task); }
            catch (RejectedExecutionException rejected) {
                finishRoute(session, RouteUpdate.State.ERROR, null, "Search queue is unavailable; try again.");
            }
        }
        return session.update.sessionId();
    }

    private synchronized void finishRoute(RouteSession session, RouteUpdate.State state, RouteResult result, String error) {
        finishRoute(session, state, result, error, null);
    }

    private synchronized void finishRoute(RouteSession session, RouteUpdate.State state, RouteResult result,
                                          String error, RouteOptimization optimization) {
        if (closed || route != session || session.cancelled.get() || session.update.finished()) { return; }
        session.update = new RouteUpdate(session.update.sessionId(), session.update.request(), state,
                Optional.ofNullable(result), error, Optional.ofNullable(optimization));
        publishRoute(session);
    }

    private void publishRoute(RouteSession session) {
        RouteUpdate captured = session.update;
        callbacks.execute(() -> {
            synchronized (ExperimentService.this) {
                if (!closed && route == session && session.update == captured) { session.listener.accept(captured); }
            }
        });
    }

    public synchronized Optional<RouteUpdate> currentRoute() {
        return route == null ? Optional.empty() : Optional.of(route.update);
    }

    private void discardRoute() {
        RouteSession previous = route; route = null;
        if (previous != null) {
            previous.cancelled.set(true);
            if (previous.task != null) { previous.task.cancel(true); workers.remove(previous.task); }
        }
    }

    public synchronized Optional<SessionUpdate> current() {
        return current == null ? Optional.empty() : Optional.of(current.snapshot());
    }

    /** Edit/load/reset invalidates even a finished result still waiting in the EDT queue. */
    public synchronized void invalidate() {
        Session previous = current;
        current = null;
        discardRoute();
        nextSessionId++;
        if (previous != null) { cancelTasks(previous); }
    }

    /** Retains completed batch rows; every unfinished row becomes CANCELLED immediately. */
    public synchronized void cancel() {
        if (route != null && route.update.state() != RouteUpdate.State.CANCELLED && !closed) {
            RouteSession session = route;
            session.cancelled.set(true); session.task.cancel(true); workers.remove(session.task);
            session.update = new RouteUpdate(session.update.sessionId(), session.update.request(),
                    RouteUpdate.State.CANCELLED, Optional.empty(), null);
            publishRoute(session); return;
        }
        if (current == null || !isBusy() || closed) { return; }
        cancelTasks(current);
        for (int index = 0; index < current.runs.size(); index++) {
            SessionUpdate.Run run = current.runs.get(index);
            if (run.result().isEmpty()) {
                SearchResult result = new SearchResult(run.algorithm(), SearchOutcome.CANCELLED,
                        List.of(), OptionalInt.empty(), 0, List.of(), 0, null);
                current.runs.set(index, new SessionUpdate.Run(run.mapId(), run.snapshot(), run.algorithm(), Optional.of(result)));
            }
        }
        publish(current);
    }

    private void cancelTasks(Session session) {
        session.cancelled.set(true);
        for (FutureTask<Void> task : session.tasks) {
            task.cancel(true);
            workers.remove(task);
        }
    }

    @Override public synchronized void close() {
        if (closed) { return; }
        closed = true;
        discardRoute();
        if (current != null) { cancelTasks(current); }
        workers.shutdownNow();
    }
}
