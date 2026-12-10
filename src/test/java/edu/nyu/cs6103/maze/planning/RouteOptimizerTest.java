package edu.nyu.cs6103.maze.planning;

import edu.nyu.cs6103.maze.model.*;
import edu.nyu.cs6103.maze.search.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RouteOptimizerTest {
    private final RouteOptimizer optimizer = new RouteOptimizer();

    @Test void reversedDetourImprovesTenToSixWithoutChangingInput() {
        var points = List.of(new Cell(0, 3), new Cell(0, 1));
        for (var algorithm : List.of(Algorithm.ASTAR, Algorithm.DIJKSTRA)) {
            var request = new RouteRequest(SampleMaps.weightedDetour(), points, algorithm);
            var result = optimizer.optimize(request);
            assertEquals(10, result.original().orElseThrow().pathCost().orElseThrow());
            assertEquals(6, result.optimized().orElseThrow().pathCost().orElseThrow());
            assertEquals(4, result.savings().orElseThrow()); assertEquals(List.of(1, 0), result.waypointOrder());
            assertEquals(points, request.waypoints()); assertTrue(result.elapsedNanos() >= 0);
            assertThrows(UnsupportedOperationException.class, () -> result.waypointOrder().add(0));
        }
    }

    @Test void exactOrderMatchesIndependentFloydWarshallAndExhaustivePermutations() {
        var random = new Random(61031209);
        for (int trial = 0; trial < 50; trial++) {
            int[][] terrain = new int[4][4]; var open = new ArrayList<Cell>();
            for (int r = 0; r < 4; r++) for (int c = 0; c < 4; c++) {
                terrain[r][c] = random.nextInt(5) == 0 ? 0 : 1 + 2 * random.nextInt(3);
            }
            terrain[0][0] = 5; terrain[3][3] = 3;
            for (int r = 0; r < 4; r++) for (int c = 0; c < 4; c++) if (terrain[r][c] != 0) open.add(new Cell(r, c));
            var map = new GridSnapshot(terrain, new Cell(0, 0), new Cell(3, 3));
            var points = new ArrayList<Cell>();
            for (int i = 0; i < trial % 6; i++) points.add(open.get(random.nextInt(open.size())));
            int[][] distances = distances(terrain);
            var oracle = new Oracle(); enumerate(points, distances, new ArrayList<>(), oracle);
            for (var algorithm : List.of(Algorithm.ASTAR, Algorithm.DIJKSTRA)) {
                var result = optimizer.optimize(new RouteRequest(map, points, algorithm), SearchOptions.metricsOnly());
                if (oracle.cost >= 100_000) { assertEquals(SearchOutcome.NO_PATH, result.outcome()); continue; }
                assertEquals(oracle.cost, result.optimized().orElseThrow().pathCost().orElseThrow(), "trial " + trial);
                assertEquals(oracle.order, result.waypointOrder(), "deterministic ties, trial " + trial);
                var route = result.optimized().orElseThrow(); int cost = 0;
                assertEquals(map.start(), route.path().getFirst()); assertEquals(map.goal(), route.path().getLast());
                for (int i = 1; i < route.path().size(); i++) {
                    Cell a = route.path().get(i - 1), b = route.path().get(i);
                    assertEquals(1, Math.abs(a.row() - b.row()) + Math.abs(a.column() - b.column()));
                    assertTrue(terrain[b.row()][b.column()] > 0); cost += terrain[b.row()][b.column()];
                }
                assertEquals(oracle.cost, cost);
                assertTrue(route.segments().stream().allMatch(s -> s.steps().isEmpty()));
            }
        }
    }

    @Test void directedEntryCostsAndDuplicateTargetsPreserveIdentity() {
        var map = new GridSnapshot(new int[][]{{5, 1, 3, 5, 1}}, new Cell(0, 0), new Cell(0, 4));
        var result = optimizer.optimize(new RouteRequest(map, List.of(new Cell(0, 3), new Cell(0, 1), new Cell(0, 1)), Algorithm.DIJKSTRA));
        assertEquals(List.of(1, 2, 0), result.waypointOrder());
        assertEquals(10, result.optimized().orElseThrow().pathCost().orElseThrow());
        assertEquals(22, result.original().orElseThrow().pathCost().orElseThrow());
    }

    @Test void zeroOneAndEightCoincidentTargetsKeepStableOrderIncludingStartAndGoal() {
        var map = new GridSnapshot(new int[][]{{5}}, new Cell(0, 0), new Cell(0, 0));
        for (int n : new int[]{0, 1, 8}) {
            var result = optimizer.optimize(new RouteRequest(map, Collections.nCopies(n, map.start()), Algorithm.ASTAR));
            assertEquals(java.util.stream.IntStream.range(0, n).boxed().toList(), result.waypointOrder());
            assertEquals(0, result.savings().orElseThrow()); assertEquals(0, result.optimized().orElseThrow().pathCost().orElseThrow());
        }
    }

    @Test void maximumGridAndEightTargetsCompleteWithNoWorseCost() {
        var model = new GridModel(51, 51);
        var points = List.of(new Cell(50, 0), new Cell(0, 50), new Cell(25, 25), new Cell(0, 0),
                new Cell(50, 50), new Cell(25, 0), new Cell(0, 25), new Cell(50, 25));
        var result = optimizer.optimize(new RouteRequest(model.snapshot(), points, Algorithm.ASTAR), SearchOptions.metricsOnly());
        assertEquals(8, result.waypointOrder().size()); assertTrue(result.savings().orElseThrow() >= 0);
    }

    @Test void disconnectedTargetsExposeOnlyOriginalFailureDiagnostics() {
        var result = optimizer.optimize(new RouteRequest(SampleMaps.unreachable(), List.of(new Cell(0, 1)), Algorithm.ASTAR));
        assertEquals(SearchOutcome.NO_PATH, result.outcome()); assertTrue(result.optimized().isEmpty());
        assertTrue(result.savings().isEmpty()); assertTrue(result.waypointOrder().isEmpty());
        assertEquals(SearchOutcome.NO_PATH, result.original().orElseThrow().outcome());
    }

    @Test void cancellationAtEveryObservedCheckpointNeverLeaksPartialMetrics() {
        var request = new RouteRequest(SampleMaps.weightedDetour(), List.of(new Cell(0, 3), new Cell(0, 1), new Cell(2, 2)), Algorithm.ASTAR);
        var total = new AtomicInteger();
        optimizer.optimize(request, new SearchOptions(false, () -> { total.incrementAndGet(); return false; }));
        for (int checkpoint = 1; checkpoint <= total.get(); checkpoint++) {
            int stopAt = checkpoint; var calls = new AtomicInteger();
            var result = optimizer.optimize(request, new SearchOptions(false, () -> calls.incrementAndGet() == stopAt));
            assertEquals(SearchOutcome.CANCELLED, result.outcome(), "checkpoint " + checkpoint);
            assertTrue(result.original().isEmpty()); assertTrue(result.optimized().isEmpty()); assertTrue(result.savings().isEmpty());
        }
    }

    @Test void threadInterruptionIsObservedWithoutClearingInterruptStatus() {
        try {
            Thread.currentThread().interrupt();
            var result = optimizer.optimize(new RouteRequest(SampleMaps.weightedDetour(), List.of(), Algorithm.ASTAR));
            assertEquals(SearchOutcome.CANCELLED, result.outcome()); assertTrue(Thread.currentThread().isInterrupted());
        } finally { Thread.interrupted(); }
    }

    // Independent all-pairs oracle: no production pathfinding or planning code is used.
    private static int[][] distances(int[][] terrain) {
        int[][] d = new int[16][16];
        for (int a = 0; a < 16; a++) {
            Arrays.fill(d[a], 100_000); d[a][a] = 0;
            if (terrain[a / 4][a % 4] == 0) continue;
            for (int b = 0; b < 16; b++) {
                if (terrain[b / 4][b % 4] > 0 && Math.abs(a / 4 - b / 4) + Math.abs(a % 4 - b % 4) == 1)
                    d[a][b] = terrain[b / 4][b % 4];
            }
        }
        for (int k = 0; k < 16; k++) for (int a = 0; a < 16; a++) for (int b = 0; b < 16; b++)
            d[a][b] = Math.min(d[a][b], d[a][k] + d[k][b]);
        return d;
    }
    private static final class Oracle { int cost = 100_000; List<Integer> order; }
    private static void enumerate(List<Cell> points, int[][] d, List<Integer> order, Oracle best) {
        if (order.size() == points.size()) {
            int cost = 0, previous = 0;
            for (int i : order) { Cell p = points.get(i); int next = p.row() * 4 + p.column(); cost += d[previous][next]; previous = next; }
            cost += d[previous][15];
            if (cost < best.cost) { best.cost = cost; best.order = List.copyOf(order); }
            return;
        }
        for (int i = 0; i < points.size(); i++) if (!order.contains(i)) {
            order.add(i); enumerate(points, d, order, best); order.removeLast();
        }
    }
}
