package edu.nyu.cs6103.maze.execution;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.SampleMaps;
import edu.nyu.cs6103.maze.planning.RoutePlanner;
import edu.nyu.cs6103.maze.planning.RouteOptimizer;
import edu.nyu.cs6103.maze.planning.RouteRequest;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.SearchOptions;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RouteExecutionTest {
    private static RouteRequest request() {
        return new RouteRequest(SampleMaps.weightedDetour(), List.of(new Cell(0, 2)), Algorithm.ASTAR);
    }

    @Test void routeRunsOffCallerOnSharedPoolWithoutTraces() throws Exception {
        var updates = new LinkedBlockingQueue<RouteUpdate>();
        Thread caller = Thread.currentThread(); var background = new AtomicBoolean();
        try (var service = new ExperimentService(Runnable::run, (request, options) -> {
            background.set(Thread.currentThread() != caller && Thread.currentThread().getName().startsWith("maze-search-"));
            return new RoutePlanner().plan(request, options);
        })) {
            service.startRoute(request(), updates::add);
            RouteUpdate done = terminal(updates);
            assertEquals(RouteUpdate.State.FINISHED, done.state()); assertTrue(background.get());
            assertTrue(done.result().orElseThrow().segments().stream().allMatch(s -> s.steps().isEmpty()));
            assertFalse(service.isBusy());
        }
    }

    @Test void cancelledWorkerCannotPublishLateSuccessAndCanRetry() throws Exception {
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1); var calls = new AtomicInteger();
        var updates = new LinkedBlockingQueue<RouteUpdate>();
        try (var service = new ExperimentService(Runnable::run, (request, options) -> {
            if (calls.getAndIncrement() == 0) { entered.countDown(); ignoreInterruptsUntil(release); }
            return new RoutePlanner().plan(request, SearchOptions.metricsOnly());
        })) {
            long old = service.startRoute(request(), updates::add); assertTrue(entered.await(5, TimeUnit.SECONDS));
            service.cancel(); assertEquals(RouteUpdate.State.CANCELLED, terminal(updates).state());
            long next = service.startRoute(request(), updates::add); assertTrue(next > old);
            release.countDown(); RouteUpdate done = terminal(updates);
            assertEquals(next, done.sessionId()); assertEquals(RouteUpdate.State.FINISHED, done.state());
            assertEquals(next, service.currentRoute().orElseThrow().sessionId());
        } finally { release.countDown(); }
    }

    @Test void queuedCompletionIsSuppressedByCancelInvalidateAndClose() throws Exception {
        for (int action = 0; action < 3; action++) {
            var callbacks = new LinkedBlockingQueue<Runnable>(); var received = new java.util.ArrayList<RouteUpdate>();
            try (var service = new ExperimentService(callbacks::add)) {
                service.startRoute(request(), received::add);
                await(() -> service.currentRoute().orElseThrow().finished());
                if (action == 0) { service.cancel(); } else if (action == 1) { service.invalidate(); } else { service.close(); }
                Runnable callback; while ((callback = callbacks.poll()) != null) { callback.run(); }
                if (action == 0) {
                    assertEquals(1, received.size()); assertEquals(RouteUpdate.State.CANCELLED, received.getFirst().state());
                } else { assertTrue(received.isEmpty()); }
            }
        }
    }

    @Test void failuresAreVisibleAndRetryable() throws Exception {
        var updates = new LinkedBlockingQueue<RouteUpdate>(); var calls = new AtomicInteger();
        try (var service = new ExperimentService(Runnable::run, (request, options) -> {
            if (calls.getAndIncrement() == 0) { throw new IllegalStateException("controlled failure"); }
            return new RoutePlanner().plan(request, options);
        })) {
            service.startRoute(request(), updates::add);
            RouteUpdate failed = terminal(updates); assertEquals(RouteUpdate.State.ERROR, failed.state());
            assertEquals("controlled failure", failed.errorMessage()); assertTrue(failed.result().isEmpty());
            service.startRoute(request(), updates::add); assertEquals(RouteUpdate.State.FINISHED, terminal(updates).state());
        }
    }

    @Test void routeAndBatchConflictAndComparisonReplacesRouteWithoutExtraWorkers() throws Exception {
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
        var calls = new AtomicInteger(); var active = new AtomicInteger(); var maximum = new AtomicInteger();
        try (var service = new ExperimentService(Runnable::run, (request, options) -> {
            calls.incrementAndGet(); maximum.accumulateAndGet(active.incrementAndGet(), Math::max); entered.countDown();
            try { ignoreInterruptsUntil(release); return new RoutePlanner().plan(request, SearchOptions.metricsOnly()); }
            finally { active.decrementAndGet(); }
        })) {
            service.startRoute(request(), update -> { }); assertTrue(entered.await(5, TimeUnit.SECONDS));
            assertThrows(IllegalStateException.class, () -> service.startPresetBatch(update -> { }));
            for (int i = 0; i < 24; i++) { service.startRoute(request(), update -> { }); }
            assertTrue(maximum.get() <= 2); assertTrue(calls.get() <= 2);
            var compared = new LinkedBlockingQueue<SessionUpdate>();
            service.startComparison(SampleMaps.weightedDetour(), Algorithm.BFS, Algorithm.ASTAR, compared::add);
            assertTrue(service.currentRoute().isEmpty()); release.countDown();
            SessionUpdate done;
            do { done = compared.poll(5, TimeUnit.SECONDS); assertNotNull(done); } while (!done.finished());
            assertNotNull(done.comparison());
        } finally { release.countDown(); }
    }

    @Test void runningBatchRejectsRouteWithoutDiscardingBatch() throws Exception {
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
        try (var service = new ExperimentService(Runnable::run, (algorithm, map, options) -> {
            entered.countDown(); ignoreInterruptsUntil(release); return algorithm.search(map, options);
        })) {
            long id = service.startPresetBatch(update -> { }); assertTrue(entered.await(5, TimeUnit.SECONDS));
            assertThrows(IllegalStateException.class, () -> service.startRoute(request(), update -> { }));
            assertEquals(id, service.current().orElseThrow().sessionId());
        } finally { release.countDown(); }
    }

    @Test void optimizedRouteUsesSharedWorkerAndCarriesBothMetricsOnlyResults() throws Exception {
        var updates = new LinkedBlockingQueue<RouteUpdate>(); var background = new AtomicBoolean();
        try (var service = new ExperimentService(Runnable::run, new RoutePlanner()::plan, (request, options) -> {
            background.set(Thread.currentThread().getName().startsWith("maze-search-"));
            return new RouteOptimizer().optimize(request, options);
        })) {
            var request = new RouteRequest(SampleMaps.weightedDetour(), List.of(new Cell(0, 3), new Cell(0, 1)), Algorithm.ASTAR);
            service.startRoute(request, true, updates::add);
            var done = terminal(updates); assertTrue(background.get());
            assertEquals(4, done.optimization().orElseThrow().savings().orElseThrow());
            assertEquals(6, done.result().orElseThrow().pathCost().orElseThrow());
            assertTrue(done.result().orElseThrow().segments().stream().allMatch(s -> s.steps().isEmpty()));
            assertTrue(done.optimization().orElseThrow().original().orElseThrow().segments().stream().allMatch(s -> s.steps().isEmpty()));
        }
    }

    @Test void queuedOptimizedCompletionIsSuppressedByCancelInvalidateAndClose() throws Exception {
        for (int action = 0; action < 3; action++) {
            var callbacks = new LinkedBlockingQueue<Runnable>(); var received = new java.util.ArrayList<RouteUpdate>();
            try (var service = new ExperimentService(callbacks::add)) {
                service.startRoute(request(), true, received::add);
                await(() -> service.currentRoute().orElseThrow().finished());
                if (action == 0) service.cancel(); else if (action == 1) service.invalidate(); else service.close();
                Runnable callback; while ((callback = callbacks.poll()) != null) callback.run();
                if (action == 0) {
                    assertEquals(1, received.size()); assertEquals(RouteUpdate.State.CANCELLED, received.getFirst().state());
                    assertTrue(received.getFirst().optimization().isEmpty());
                } else assertTrue(received.isEmpty());
            }
        }
    }

    @Test void lateOptimizerFailureAfterCancelCannotReplaceNewManualRoute() throws Exception {
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1); var returned = new CountDownLatch(1);
        var updates = new LinkedBlockingQueue<RouteUpdate>();
        try (var service = new ExperimentService(Runnable::run, new RoutePlanner()::plan, (request, options) -> {
            entered.countDown(); ignoreInterruptsUntil(release); returned.countDown(); throw new IllegalStateException("late failure");
        })) {
            service.startRoute(request(), true, updates::add); assertTrue(entered.await(5, TimeUnit.SECONDS));
            service.cancel(); assertEquals(RouteUpdate.State.CANCELLED, terminal(updates).state());
            long next = service.startRoute(request(), false, updates::add);
            release.countDown(); assertTrue(returned.await(5, TimeUnit.SECONDS));
            var done = terminal(updates); assertEquals(next, done.sessionId()); assertEquals(RouteUpdate.State.FINISHED, done.state());
            assertTrue(done.optimization().isEmpty());
        } finally { release.countDown(); }
    }

    @Test void guiCanRequestFullTracesForManualAndBothOptimizedRoutes() throws Exception {
        var updates = new LinkedBlockingQueue<RouteUpdate>();
        try (var service = new ExperimentService(Runnable::run)) {
            for (boolean optimize : new boolean[]{false, true}) {
                var request = new RouteRequest(SampleMaps.weightedDetour(), List.of(new Cell(0, 3), new Cell(0, 1)), Algorithm.DIJKSTRA);
                service.startRoute(request, optimize, true, updates::add);
                var done = terminal(updates);
                assertEquals(RouteUpdate.State.FINISHED, done.state());
                assertTrue(done.result().orElseThrow().segments().stream().allMatch(s -> s.exploredCells() == s.steps().size()));
                if (optimize) assertTrue(done.optimization().orElseThrow().original().orElseThrow().segments().stream()
                        .allMatch(s -> s.exploredCells() == s.steps().size()));
            }
        }
    }

    private static RouteUpdate terminal(BlockingQueue<RouteUpdate> updates) throws Exception {
        RouteUpdate update;
        do { update = updates.poll(5, TimeUnit.SECONDS); assertNotNull(update); } while (!update.finished());
        return update;
    }
    private static void ignoreInterruptsUntil(CountDownLatch release) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            try { if (release.await(20, TimeUnit.MILLISECONDS)) { return; } }
            catch (InterruptedException ignored) { }
        }
        throw new IllegalStateException("Delayed worker not released");
    }
    private static void await(java.util.function.BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) { if (condition.getAsBoolean()) { return; } Thread.sleep(5); }
        fail("Worker did not finish");
    }
}
