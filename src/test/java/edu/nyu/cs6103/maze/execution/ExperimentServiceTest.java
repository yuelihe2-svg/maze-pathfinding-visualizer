package edu.nyu.cs6103.maze.execution;

import static org.junit.jupiter.api.Assertions.*;

import edu.nyu.cs6103.maze.model.GridModel;
import edu.nyu.cs6103.maze.model.SampleMaps;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import javax.swing.SwingUtilities;

@Timeout(15)
class ExperimentServiceTest {
    @Test void comparisonSharesOneSnapshotAndDeliversOnEdt() throws Exception {
        var map = SampleMaps.weightedDetour();
        var finished = new CompletableFuture<SessionUpdate>();
        AtomicBoolean computedOnEdt = new AtomicBoolean();
        AtomicBoolean deliveredOnEdt = new AtomicBoolean();
        try (var service = new ExperimentService(SwingUtilities::invokeLater, (algorithm, input, options) -> {
            assertSame(map, input);
            if (SwingUtilities.isEventDispatchThread()) { computedOnEdt.set(true); }
            return algorithm.search(input, options);
        })) {
            service.startComparison(map, Algorithm.BFS, Algorithm.ASTAR, update -> {
                deliveredOnEdt.set(SwingUtilities.isEventDispatchThread());
                if (update.finished()) { finished.complete(update); }
            });
            ComparisonResult result = finished.get(5, TimeUnit.SECONDS).comparison();
            assertSame(map, result.snapshot());
            assertEquals(16, result.left().pathCost().orElseThrow());
            assertEquals(6, result.right().pathCost().orElseThrow());
            assertFalse(result.left().steps().isEmpty());
            assertFalse(computedOnEdt.get());
            assertTrue(deliveredOnEdt.get());
            assertFalse(service.isBusy());
        }
    }

    @Test void presetBatchProducesTwelveMetricsOnlyRows() throws Exception {
        var done = new CompletableFuture<SessionUpdate>();
        try (var service = new ExperimentService(Runnable::run)) {
            service.startPresetBatch(update -> { if (update.finished()) { done.complete(update); } });
            SessionUpdate update = done.get(5, TimeUnit.SECONDS);
            assertEquals(12, update.runs().size());
            assertEquals(12, update.completedCount());
            var keys = new HashSet<String>();
            for (SessionUpdate.Run row : update.runs()) {
                assertTrue(keys.add(row.mapId() + "/" + row.algorithm()));
                var result = row.result().orElseThrow();
                assertTrue(result.steps().isEmpty());
                assertTrue(result.outcome() == SearchOutcome.FOUND || result.outcome() == SearchOutcome.NO_PATH);
            }
            assertThrows(IllegalStateException.class, update::comparison);
        }
    }

    @Test void cancelRetainsCompletedRowsAndRejectsLateSuccess() throws Exception {
        CountDownLatch blocked = new CountDownLatch(2), release = new CountDownLatch(1), exited = new CountDownLatch(2);
        AtomicInteger calls = new AtomicInteger(), active = new AtomicInteger(), maximum = new AtomicInteger();
        var firstResult = new CompletableFuture<SessionUpdate>();
        try (var service = new ExperimentService(Runnable::run, (algorithm, map, options) -> {
            int count = active.incrementAndGet(); maximum.accumulateAndGet(count, Math::max);
            boolean held = calls.incrementAndGet() > 1;
            try {
                if (held) { blocked.countDown(); awaitIgnoringInterrupt(release); }
                // Deliberately ignores cancellation to exercise the service's final guard.
                return algorithm.search(map, false, () -> false);
            } finally {
                active.decrementAndGet();
                if (held) { exited.countDown(); }
            }
        })) {
            service.startPresetBatch(update -> {
                if (update.completedCount() == 1) { firstResult.complete(update); }
            });
            firstResult.get(5, TimeUnit.SECONDS);
            assertTrue(blocked.await(5, TimeUnit.SECONDS));
            assertEquals(2, maximum.get());
            assertThrows(IllegalStateException.class,
                    () -> service.startSearch(new GridModel(2, 2).snapshot(), Algorithm.BFS, update -> { }));
            service.cancel();
            SessionUpdate cancelled = service.current().orElseThrow();
            assertTrue(cancelled.finished());
            assertTrue(cancelled.cancelled());
            assertEquals(1, cancelled.completedCount());
            assertEquals(11, cancelled.runs().stream().filter(row ->
                    row.result().orElseThrow().outcome() == SearchOutcome.CANCELLED).count());
            release.countDown();
            assertTrue(exited.await(5, TimeUnit.SECONDS));
            assertEquals(cancelled, service.current().orElseThrow());
        } finally { release.countDown(); }
    }

    @Test void rapidReplacementRemovesQueuedWorkAndNeverExceedsTwoSearches() throws Exception {
        var oldMap = new GridModel(2, 2).snapshot();
        var newMap = SampleMaps.weightedDetour();
        CountDownLatch entered = new CountDownLatch(2), release = new CountDownLatch(1);
        AtomicInteger active = new AtomicInteger(), maximum = new AtomicInteger(), calls = new AtomicInteger();
        AtomicInteger staleNotifications = new AtomicInteger();
        var finalResult = new CompletableFuture<SessionUpdate>();
        try (var service = new ExperimentService(Runnable::run, (algorithm, map, options) -> {
            calls.incrementAndGet();
            maximum.accumulateAndGet(active.incrementAndGet(), Math::max);
            try {
                if (map == oldMap) { entered.countDown(); awaitIgnoringInterrupt(release); }
                return algorithm.search(map, options);
            } finally { active.decrementAndGet(); }
        })) {
            service.startComparison(oldMap, Algorithm.BFS, Algorithm.DIJKSTRA,
                    update -> { if (update.finished()) { staleNotifications.incrementAndGet(); } });
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            for (int i = 0; i < 50; i++) {
                service.startComparison(newMap, Algorithm.BFS, Algorithm.ASTAR,
                        update -> { if (update.finished()) { staleNotifications.incrementAndGet(); } });
            }
            long id = service.startComparison(newMap, Algorithm.BFS, Algorithm.ASTAR,
                    update -> { if (update.finished()) { finalResult.complete(update); } });
            release.countDown();
            SessionUpdate completed = finalResult.get(5, TimeUnit.SECONDS);
            assertEquals(id, completed.sessionId());
            assertEquals(0, staleNotifications.get());
            assertEquals(2, maximum.get());
            assertEquals(4, calls.get(), "Only two old running jobs and the final pair should execute");
            assertEquals(SearchOutcome.FOUND, completed.comparison().right().outcome());
        } finally { release.countDown(); }
    }

    @Test void editInvalidatesAlreadyFinishedCallbacksWaitingForEdt() throws Exception {
        var delivery = new LinkedBlockingQueue<Runnable>();
        AtomicInteger notifications = new AtomicInteger();
        try (var service = new ExperimentService(delivery::add)) {
            service.startComparison(SampleMaps.weightedDetour(), Algorithm.BFS, Algorithm.ASTAR,
                    update -> notifications.incrementAndGet());
            List<Runnable> queued = take(delivery, 3); // initial + both worker completions
            assertTrue(service.current().orElseThrow().finished());
            service.invalidate();
            queued.forEach(Runnable::run);
            assertEquals(0, notifications.get());
            assertTrue(service.current().isEmpty());
        }
    }

    @Test void replacementDropsOldQueuedErrorCallbacks() throws Exception {
        var delivery = new LinkedBlockingQueue<Runnable>();
        AtomicInteger oldNotifications = new AtomicInteger();
        var received = new ArrayList<SessionUpdate>();
        try (var service = new ExperimentService(delivery::add, (algorithm, map, options) -> {
            if (algorithm == Algorithm.DFS) { throw new IllegalStateException("controlled failure"); }
            return algorithm.search(map, options);
        })) {
            service.startComparison(SampleMaps.weightedDetour(), Algorithm.DFS, Algorithm.BFS,
                    update -> oldNotifications.incrementAndGet());
            List<Runnable> old = take(delivery, 3);
            service.startComparison(SampleMaps.weightedDetour(), Algorithm.DIJKSTRA, Algorithm.ASTAR, received::add);
            List<Runnable> fresh = take(delivery, 3);
            old.forEach(Runnable::run); fresh.forEach(Runnable::run);
            assertEquals(0, oldNotifications.get());
            assertEquals(1, received.size(), "Progress is coalesced to the newest immutable snapshot");
            assertTrue(received.getFirst().finished());
        }
    }

    @Test void operationalFailureCompletesComparisonWithError() throws Exception {
        var done = new CompletableFuture<SessionUpdate>();
        try (var service = new ExperimentService(Runnable::run, (algorithm, map, options) -> {
            if (algorithm == Algorithm.BFS) { throw new IllegalStateException("controlled failure"); }
            return algorithm.search(map, options);
        })) {
            service.startComparison(SampleMaps.weightedDetour(), Algorithm.BFS, Algorithm.ASTAR,
                    update -> { if (update.finished()) { done.complete(update); } });
            var result = done.get(5, TimeUnit.SECONDS).comparison();
            assertEquals(SearchOutcome.ERROR, result.left().outcome());
            assertEquals("controlled failure", result.left().errorMessage());
            assertEquals(SearchOutcome.FOUND, result.right().outcome());
            assertFalse(service.isBusy());
        }
    }

    @Test void invalidPairDoesNotReplaceExistingSessionAndClosedServiceRejectsWork() throws Exception {
        CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        var service = new ExperimentService(Runnable::run, (algorithm, map, options) -> {
            started.countDown(); awaitIgnoringInterrupt(release); return algorithm.search(map, options);
        });
        try {
            long id = service.startSearch(SampleMaps.weightedDetour(), Algorithm.BFS, update -> { });
            assertTrue(started.await(5, TimeUnit.SECONDS));
            assertThrows(IllegalArgumentException.class, () -> service.startComparison(
                    SampleMaps.weightedDetour(), Algorithm.BFS, Algorithm.BFS, update -> { }));
            assertEquals(id, service.current().orElseThrow().sessionId());
            assertThrows(IllegalStateException.class, () -> service.startPresetBatch(update -> { }));
            service.close();
            assertThrows(IllegalStateException.class, () -> service.startPresetBatch(update -> { }));
        } finally { release.countDown(); service.close(); }
    }

    @Test void configuredBatchLargerThanQueueRunsEveryAlgorithmOnTheSameSnapshots() throws Exception {
        var samples = BatchPlan.parse("11,31,51", "1,2,3", "0,0.25", BatchPlan.Terrain.BOTH).generate(() -> false);
        var done = new CompletableFuture<SessionUpdate>(); AtomicInteger active = new AtomicInteger(), maximum = new AtomicInteger();
        try (var service = new ExperimentService(Runnable::run, (algorithm, map, options) -> {
            maximum.accumulateAndGet(active.incrementAndGet(), Math::max);
            try { assertFalse(SwingUtilities.isEventDispatchThread()); return algorithm.search(map, options); }
            finally { active.decrementAndGet(); }
        })) {
            service.startBatch(samples, update -> { if (update.finished()) { done.complete(update); } });
            var update = done.get(5, TimeUnit.SECONDS); assertEquals(144, update.completedCount());
            assertTrue(maximum.get() <= 2); assertEquals(144, update.runs().size());
            var seen = new HashSet<String>();
            for (int row = 0; row < update.runs().size(); row++) {
                var run = update.runs().get(row); assertSame(samples.get(row / 4).snapshot(), run.snapshot());
                assertTrue(seen.add(run.mapId() + "/" + run.algorithm()));
                assertEquals(SearchOutcome.FOUND, run.result().orElseThrow().outcome());
                assertTrue(run.result().orElseThrow().steps().isEmpty());
            }
        }
    }

    @Test void cancellingLargeBatchStopsConsumersBeforeUnclaimedRowsAndAllowsNewWork() throws Exception {
        var samples = BatchPlan.parse("11", "1,2,3,4,5", "0,0.5", BatchPlan.Terrain.BOTH).generate(() -> false);
        CountDownLatch entered = new CountDownLatch(2), release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger(); var fresh = new CompletableFuture<SessionUpdate>();
        try (var service = new ExperimentService(Runnable::run, (algorithm, map, options) -> {
            if (calls.incrementAndGet() <= 2) { entered.countDown(); awaitIgnoringInterrupt(release); }
            return algorithm.search(map, false, () -> false);
        })) {
            service.startBatch(samples, update -> { }); assertTrue(entered.await(5, TimeUnit.SECONDS)); service.cancel();
            var cancelled = service.current().orElseThrow(); assertTrue(cancelled.finished()); assertEquals(0, cancelled.completedCount());
            assertEquals(80, cancelled.runs().size());
            assertTrue(cancelled.runs().stream().allMatch(run -> run.result().orElseThrow().outcome() == SearchOutcome.CANCELLED));
            service.startComparison(SampleMaps.weightedDetour(), Algorithm.BFS, Algorithm.ASTAR,
                    update -> { if (update.finished()) { fresh.complete(update); } });
            release.countDown(); assertEquals(6, fresh.get(5, TimeUnit.SECONDS).comparison().right().pathCost().orElseThrow());
            assertEquals(4, calls.get(), "Cancelled consumers must not claim any of the remaining 78 rows");
        } finally { release.countDown(); }
    }

    @Test void invalidBatchDoesNotReplaceTheCurrentSession() throws Exception {
        var done = new CompletableFuture<SessionUpdate>();
        try (var service = new ExperimentService(Runnable::run)) {
            long id = service.startSearch(SampleMaps.weightedDetour(), Algorithm.BFS, update -> { if (update.finished()) { done.complete(update); } });
            done.get(5, TimeUnit.SECONDS);
            assertThrows(IllegalArgumentException.class, () -> service.startBatch(List.of(), update -> { }));
            var sample = SampleMaps.presets().getFirst();
            assertThrows(IllegalArgumentException.class, () -> service.startBatch(List.of(sample, sample), update -> { }));
            assertThrows(IllegalArgumentException.class, () -> service.startBatch(java.util.Collections.nCopies(201, sample), update -> { }));
            assertEquals(id, service.current().orElseThrow().sessionId());
        }
    }

    private static List<Runnable> take(LinkedBlockingQueue<Runnable> delivery, int count) throws Exception {
        List<Runnable> tasks = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Runnable task = delivery.poll(5, TimeUnit.SECONDS);
            assertNotNull(task, "Expected progress callback"); tasks.add(task);
        }
        return tasks;
    }

    private static void awaitIgnoringInterrupt(CountDownLatch latch) {
        while (true) {
            try {
                if (!latch.await(5, TimeUnit.SECONDS)) { throw new IllegalStateException("Controlled worker was not released"); }
                return;
            }
            catch (InterruptedException ignored) { /* Simulate a worker that returns after cancellation. */ }
        }
    }
}
