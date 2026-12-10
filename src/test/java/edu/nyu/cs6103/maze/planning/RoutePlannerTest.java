package edu.nyu.cs6103.maze.planning;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.PathValidator;
import edu.nyu.cs6103.maze.search.SearchOptions;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.junit.jupiter.api.Assertions.*;

class RoutePlannerTest {
    private final RoutePlanner planner = new RoutePlanner();

    @ParameterizedTest
    @EnumSource(value = Algorithm.class, names = {"DIJKSTRA", "ASTAR"})
    void noWaypointsMatchesExistingSearchIncludingTrace(Algorithm algorithm) {
        var map = weightedMap();
        var direct = algorithm.search(map);
        var route = planner.plan(new RouteRequest(map, List.of(), algorithm));
        assertEquals(direct.outcome(), route.outcome());
        assertEquals(direct.path(), route.path());
        assertEquals(direct.pathCost(), route.pathCost());
        assertEquals(direct.exploredCells(), route.totalExploredCells());
        assertEquals(direct.steps(), route.segments().getFirst().steps());
        assertTrue(route.failedSegmentIndex().isEmpty());
    }

    @ParameterizedTest
    @EnumSource(value = Algorithm.class, names = {"DIJKSTRA", "ASTAR"})
    void weightedDetourHasKnownMinimumAndSegmentLocalTraces(Algorithm algorithm) {
        var request = new RouteRequest(weightedMap(), List.of(new Cell(0, 2)), algorithm);
        var route = planner.plan(request);
        assertEquals(6, route.pathCost().orElseThrow());
        assertEquals(6, route.pathLength().orElseThrow());
        assertValidRoute(route);
        for (int i = 0; i < route.segments().size(); i++) {
            assertTrue(PathValidator.validateResult(request.segmentSnapshot(i), route.segments().get(i)).valid());
            assertEquals(request.segmentStart(i), route.segments().get(i).steps().getFirst().processed());
        }
    }

    @Test
    void weightedJunctionIsChargedOnceAndOriginalStartIsFree() {
        var map = line(5, 3, 5);
        var route = planner.plan(new RouteRequest(map, List.of(new Cell(0, 1)), Algorithm.DIJKSTRA));
        assertEquals(List.of(new Cell(0, 0), new Cell(0, 1), new Cell(0, 2)), route.path());
        assertEquals(8, route.pathCost().orElseThrow());
        assertEquals(2, route.pathLength().orElseThrow());
    }

    @Test
    void mayPassFutureTargetEarlyAndMustReturnForItsOrderedVisit() {
        var request = new RouteRequest(line(5, 3, 1, 1),
                List.of(new Cell(0, 2), new Cell(0, 1)), Algorithm.ASTAR);
        var route = planner.plan(request);
        assertEquals(List.of(new Cell(0, 0), new Cell(0, 1), new Cell(0, 2),
                new Cell(0, 1), new Cell(0, 2), new Cell(0, 3)), route.path());
        assertEquals(9, route.pathCost().orElseThrow());
        assertEquals(5, route.pathLength().orElseThrow());
        assertValidRoute(route);
    }

    @Test
    void repeatedAndCoincidentEndpointsIncludeEightZeroLengthLegs() {
        Cell only = new Cell(0, 0);
        var request = new RouteRequest(line(5), java.util.Collections.nCopies(8, only), Algorithm.ASTAR);
        var route = planner.plan(request);
        assertEquals(List.of(only), route.path());
        assertEquals(0, route.pathLength().orElseThrow());
        assertEquals(0, route.pathCost().orElseThrow());
        assertEquals(9, route.segments().size());
        assertEquals(9, route.totalExploredCells());
    }

    @Test
    void failedLaterLegDoesNotExposePartialRouteAsSuccess() {
        var request = new RouteRequest(line(1, 1, 0, 1), List.of(new Cell(0, 1)), Algorithm.DIJKSTRA);
        var route = planner.plan(request);
        assertEquals(SearchOutcome.FOUND, route.segments().getFirst().outcome());
        assertEquals(SearchOutcome.NO_PATH, route.outcome());
        assertEquals(1, route.failedSegmentIndex().orElseThrow());
        assertEquals(new Cell(0, 1), request.segmentStart(1));
        assertEquals(new Cell(0, 3), request.segmentGoal(1));
        assertNoWholeRoute(route);
    }

    @Test
    void unreachableFirstWaypointStopsBeforeRemainingLegs() {
        var map = new GridSnapshot(new int[][]{{1, 0, 1}, {1, 0, 1}}, new Cell(0, 0), new Cell(1, 0));
        var route = planner.plan(new RouteRequest(map, List.of(new Cell(0, 2)), Algorithm.ASTAR));
        assertEquals(SearchOutcome.NO_PATH, route.outcome());
        assertEquals(0, route.failedSegmentIndex().orElseThrow());
        assertEquals(1, route.segments().size());
        assertNoWholeRoute(route);
    }

    @Test
    void cancellationBeforeSearchIncludingCoincidentEndpointIsNotSuccess() {
        var route = planner.plan(new RouteRequest(line(1), List.of(), Algorithm.ASTAR),
                new SearchOptions(true, () -> true));
        assertEquals(SearchOutcome.CANCELLED, route.outcome());
        assertEquals(0, route.totalExploredCells());
        assertNoWholeRoute(route);
    }

    @Test
    void cancellationDuringSearchRetainsDiagnosticTraceOnly() {
        var checks = new AtomicInteger();
        var route = planner.plan(new RouteRequest(weightedMap(), List.of(), Algorithm.DIJKSTRA),
                new SearchOptions(true, () -> checks.incrementAndGet() >= 4));
        assertEquals(SearchOutcome.CANCELLED, route.outcome());
        assertTrue(route.totalExploredCells() > 0);
        assertEquals(route.totalExploredCells(), route.segments().getFirst().steps().size());
        assertNoWholeRoute(route);
    }

    @Test
    void cancellationAtSecondLegPreservesCompletedFirstLeg() {
        // Zero-length first leg: one pre-processing check, then planner's post-search check.
        var checks = new AtomicInteger();
        var route = planner.plan(new RouteRequest(line(1, 1), List.of(new Cell(0, 0)), Algorithm.ASTAR),
                new SearchOptions(false, () -> checks.incrementAndGet() >= 3));
        assertEquals(SearchOutcome.CANCELLED, route.outcome());
        assertEquals(1, route.failedSegmentIndex().orElseThrow());
        assertEquals(SearchOutcome.FOUND, route.segments().getFirst().outcome());
        assertNoWholeRoute(route);
    }

    @Test
    void cancellationObservedAfterFinalSearchOverridesFound() {
        var checks = new AtomicInteger();
        var route = planner.plan(new RouteRequest(line(1), List.of(), Algorithm.ASTAR),
                new SearchOptions(true, () -> checks.incrementAndGet() == 2));
        assertEquals(SearchOutcome.CANCELLED, route.outcome());
        assertNoWholeRoute(route);
    }

    @Test
    void interruptCancelsAndIsNotCleared() {
        try {
            Thread.currentThread().interrupt();
            var route = planner.plan(new RouteRequest(line(1, 1), List.of(), Algorithm.DIJKSTRA));
            assertEquals(SearchOutcome.CANCELLED, route.outcome());
            assertTrue(Thread.currentThread().isInterrupted());
            assertNoWholeRoute(route);
        } finally { Thread.interrupted(); }
    }

    @Test
    void requestAndResultAreImmutableAndSearchDoesNotEditMap() {
        var map = weightedMap();
        var before = new GridSnapshot(map.copyWalls(), map.copyTerrainCosts(), map.start(), map.goal());
        var targets = new ArrayList<>(List.of(new Cell(0, 2)));
        var request = new RouteRequest(map, targets, Algorithm.ASTAR);
        targets.clear();
        var route = planner.plan(request);
        assertEquals(1, request.waypoints().size());
        assertEquals(before, map);
        assertThrows(UnsupportedOperationException.class, () -> request.waypoints().clear());
        assertThrows(UnsupportedOperationException.class, () -> route.path().clear());
        assertThrows(UnsupportedOperationException.class, () -> route.segments().clear());
    }

    @Test
    void rejectsInvalidTargetsAndUnsupportedAlgorithmsBeforeExecution() {
        var map = line(1, 0, 1);
        assertThrows(IllegalArgumentException.class, () -> new RouteRequest(map, List.of(new Cell(0, 1)), Algorithm.ASTAR));
        assertThrows(IllegalArgumentException.class, () -> new RouteRequest(map, List.of(new Cell(1, 0)), Algorithm.ASTAR));
        assertThrows(IllegalArgumentException.class, () -> new RouteRequest(map, java.util.Collections.nCopies(9, map.start()), Algorithm.ASTAR));
        assertThrows(IllegalArgumentException.class, () -> new RouteRequest(map, List.of(), Algorithm.BFS));
        assertThrows(IllegalArgumentException.class, () -> new RouteRequest(map, List.of(), Algorithm.DFS));
        assertThrows(NullPointerException.class, () -> new RouteRequest(map, Arrays.asList((Cell) null), Algorithm.ASTAR));
        assertThrows(NullPointerException.class, () -> planner.plan(null));
        assertThrows(NullPointerException.class, () -> planner.plan(new RouteRequest(map, List.of(), Algorithm.ASTAR), null));
        var request = new RouteRequest(map, List.of(), Algorithm.ASTAR);
        assertThrows(IndexOutOfBoundsException.class, () -> request.segmentSnapshot(1));
        assertThrows(IndexOutOfBoundsException.class, () -> request.segmentStart(-1));
    }

    @ParameterizedTest
    @EnumSource(value = Algorithm.class, names = {"DIJKSTRA", "ASTAR"})
    void maximumGridAndEightWaypointsMatchInTracedAndMetricsModes(Algorithm algorithm) {
        int[][] costs = new int[51][51];
        for (int[] row : costs) { Arrays.fill(row, 1); }
        var map = new GridSnapshot(costs, new Cell(0, 0), new Cell(50, 50));
        var targets = List.of(new Cell(0, 50), new Cell(50, 0), new Cell(25, 25), new Cell(1, 49),
                new Cell(49, 1), new Cell(20, 30), new Cell(30, 20), new Cell(50, 49));
        var request = new RouteRequest(map, targets, algorithm);
        var traced = planner.plan(request);
        var metrics = planner.plan(request, SearchOptions.metricsOnly());
        var again = planner.plan(request);
        int expected = 0;
        for (int i = 0; i < request.segmentCount(); i++) {
            Cell a = request.segmentStart(i), b = request.segmentGoal(i);
            expected += Math.abs(a.row() - b.row()) + Math.abs(a.column() - b.column());
            assertEquals(traced.segments().get(i).steps(), again.segments().get(i).steps());
        }
        assertEquals(expected, traced.pathCost().orElseThrow());
        assertEquals(traced.path(), metrics.path());
        assertEquals(traced.pathCost(), metrics.pathCost());
        assertEquals(traced.totalExploredCells(), metrics.totalExploredCells());
        assertTrue(metrics.segments().stream().allMatch(s -> s.steps().isEmpty()));
        assertValidRoute(traced);
    }

    @Test
    void independentWholeRouteStateOracleAgreesOnRandomWeightedMaps() {
        Random random = new Random(6415);
        for (int trial = 0; trial < 80; trial++) {
            int[][] costs = new int[4][5];
            for (int[] row : costs) {
                for (int c = 0; c < row.length; c++) { row[c] = new int[]{0, 1, 3, 5}[random.nextInt(4)]; }
            }
            costs[0][0] = 5; costs[3][4] = 3;
            var targets = new ArrayList<Cell>();
            for (int i = 0, count = random.nextInt(4); i < count; i++) {
                var cell = new Cell(random.nextInt(4), random.nextInt(5));
                targets.add(cell); costs[cell.row()][cell.column()] = 3;
            }
            var map = new GridSnapshot(costs, new Cell(0, 0), new Cell(3, 4));
            int optimum = wholeRouteOracle(map, targets);
            for (Algorithm algorithm : List.of(Algorithm.DIJKSTRA, Algorithm.ASTAR)) {
                var route = planner.plan(new RouteRequest(map, targets, algorithm), SearchOptions.metricsOnly());
                if (optimum == Integer.MAX_VALUE) {
                    assertEquals(SearchOutcome.NO_PATH, route.outcome());
                    assertNoWholeRoute(route);
                } else {
                    assertEquals(optimum, route.pathCost().orElseThrow(), "trial " + trial + "/" + algorithm);
                    assertValidRoute(route);
                }
            }
        }
    }

    @Test
    void plannerCanBeSharedByIndependentWorkers() throws Exception {
        var request = new RouteRequest(weightedMap(), List.of(new Cell(0, 2)), Algorithm.ASTAR);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var cancelled = workers.submit(() -> planner.plan(request, new SearchOptions(false, () -> true)));
            var success = workers.submit(() -> planner.plan(request));
            assertEquals(SearchOutcome.CANCELLED, cancelled.get().outcome());
            assertEquals(6, success.get().pathCost().orElseThrow());
        }
    }

    private static void assertNoWholeRoute(RouteResult route) {
        assertTrue(route.path().isEmpty());
        assertTrue(route.pathCost().isEmpty());
        assertTrue(route.pathLength().isEmpty());
    }

    private static void assertValidRoute(RouteResult route) {
        assertEquals(SearchOutcome.FOUND, route.outcome());
        var map = route.request().map();
        var path = route.path();
        assertEquals(map.start(), path.getFirst());
        assertEquals(map.goal(), path.getLast());
        int cost = 0, next = 0;
        var targets = new ArrayList<>(route.request().waypoints()); targets.add(map.goal());
        for (int i = 0; i < path.size(); i++) {
            Cell cell = path.get(i);
            assertTrue(map.isOpen(cell));
            while (next < targets.size() && targets.get(next).equals(cell)) { next++; }
            if (i > 0) {
                Cell previous = path.get(i - 1);
                assertEquals(1, Math.abs(previous.row() - cell.row()) + Math.abs(previous.column() - cell.column()));
                cost += map.terrainCost(cell);
            }
        }
        assertEquals(targets.size(), next);
        assertEquals(cost, route.pathCost().orElseThrow());
        assertEquals(path.size() - 1, route.pathLength().orElseThrow());
    }

    // Independent repeated relaxation on (cell, ordered-target progress), not segment searches.
    private static int wholeRouteOracle(GridSnapshot map, List<Cell> waypoints) {
        var targets = new ArrayList<>(waypoints); targets.add(map.goal());
        int cells = map.rows() * map.columns(), stages = targets.size() + 1;
        int[][] best = new int[stages][cells];
        for (int[] distances : best) { Arrays.fill(distances, Integer.MAX_VALUE); }
        int initial = advance(targets, 0, map.start());
        best[initial][map.start().row() * map.columns() + map.start().column()] = 0;
        for (int pass = 0; pass < stages * cells; pass++) {
            boolean changed = false;
            for (int stage = 0; stage < stages - 1; stage++) {
                for (int cell = 0; cell < cells; cell++) {
                    if (best[stage][cell] == Integer.MAX_VALUE) { continue; }
                    int row = cell / map.columns(), col = cell % map.columns();
                    for (int[] delta : new int[][]{{-1, 0}, {0, 1}, {1, 0}, {0, -1}}) {
                        int r = row + delta[0], c = col + delta[1];
                        if (r < 0 || c < 0 || r >= map.rows() || c >= map.columns()) { continue; }
                        Cell neighbor = new Cell(r, c);
                        if (map.isWall(neighbor)) { continue; }
                        int next = advance(targets, stage, neighbor), index = r * map.columns() + c;
                        int candidate = best[stage][cell] + map.terrainCost(neighbor);
                        if (candidate < best[next][index]) {
                            best[next][index] = candidate; changed = true;
                        }
                    }
                }
            }
            if (!changed) { break; }
        }
        return best[stages - 1][map.goal().row() * map.columns() + map.goal().column()];
    }

    private static int advance(List<Cell> targets, int stage, Cell cell) {
        while (stage < targets.size() && targets.get(stage).equals(cell)) { stage++; }
        return stage;
    }

    private static GridSnapshot weightedMap() {
        return new GridSnapshot(new int[][]{{1, 1, 1, 1, 1}, {1, 5, 5, 5, 1}, {1, 1, 1, 1, 1}},
                new Cell(1, 0), new Cell(1, 4));
    }

    private static GridSnapshot line(int... costs) {
        return new GridSnapshot(new int[][]{costs}, new Cell(0, 0), new Cell(0, costs.length - 1));
    }
}
