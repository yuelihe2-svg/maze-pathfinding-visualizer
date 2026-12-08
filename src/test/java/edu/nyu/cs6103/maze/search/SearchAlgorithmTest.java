package edu.nyu.cs6103.maze.search;

import static org.junit.jupiter.api.Assertions.*;

import edu.nyu.cs6103.maze.demo.DemoMaps;
import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridModel;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class SearchAlgorithmTest {
    static Stream<SearchAlgorithm> algorithms() {
        return Stream.of(new BfsSearch(), new DijkstraSearch());
    }

    @Test
    void weightedDemoSeparatesFewestMovesFromLowestCost() {
        var grid = DemoMaps.weightedDetour().snapshot();
        var bfs = new BfsSearch().search(grid, true, () -> false);
        var dijkstra = new DijkstraSearch().search(grid, true, () -> false);

        assertEquals(12, bfs.pathLength().orElseThrow());
        assertEquals(56, bfs.pathCost().orElseThrow());
        assertEquals(14, dijkstra.pathLength().orElseThrow());
        assertEquals(14, dijkstra.pathCost().orElseThrow());
        assertValidPath(grid, bfs);
        assertValidPath(grid, dijkstra);
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void findsShortestUniformRouteAroundWalls(SearchAlgorithm algorithm) {
        var grid = new GridSnapshot(new int[][] {
                {1, 1, 1, 1, 1},
                {1, 0, 0, 0, 1},
                {1, 1, 1, 1, 1}
        }, new Cell(1, 0), new Cell(1, 4));
        var result = algorithm.search(grid, true, () -> false);

        assertEquals(6, result.pathLength().orElseThrow());
        assertEquals(6, result.pathCost().orElseThrow());
        assertEquals(new Cell(0, 0), result.path().get(1), "Equal routes prefer north first");
        assertValidPath(grid, result);
        assertTrace(grid, result);
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void unreachableGoalHasNoInventedPathOrZeroCost(SearchAlgorithm algorithm) {
        var grid = new GridSnapshot(new int[][] {{1, 0, 1}}, new Cell(0, 0), new Cell(0, 2));
        var result = algorithm.search(grid, true, () -> false);

        assertEquals(SearchOutcome.NO_PATH, result.outcome());
        assertTrue(result.path().isEmpty());
        assertTrue(result.pathLength().isEmpty());
        assertTrue(result.pathCost().isEmpty());
        assertEquals(1, result.exploredCells());
        assertTrace(grid, result);
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void identicalEndpointsHaveZeroMovesAndDoNotChargeStartingCell(SearchAlgorithm algorithm) {
        var grid = new GridSnapshot(new int[][] {{5}}, new Cell(0, 0), new Cell(0, 0));
        var result = algorithm.search(grid, true, () -> false);

        assertEquals(List.of(grid.start()), result.path());
        assertEquals(0, result.pathLength().orElseThrow());
        assertEquals(0, result.pathCost().orElseThrow());
        assertEquals(1, result.exploredCells());
        assertValidPath(grid, result);
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void chargesEnteredGoalButNotStartingCell(SearchAlgorithm algorithm) {
        var grid = new GridSnapshot(new int[][] {{5, 3}}, new Cell(0, 0), new Cell(0, 1));
        var result = algorithm.search(grid, true, () -> false);

        assertEquals(3, result.pathCost().orElseThrow());
        assertEquals(1, result.pathLength().orElseThrow());
        assertValidPath(grid, result);
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void traceIsDeterministicAndDoesNotChangeMetrics(SearchAlgorithm algorithm) {
        var grid = DemoMaps.weightedDetour().snapshot();
        var first = algorithm.search(grid, true, () -> false);
        var repeated = algorithm.search(grid, true, () -> false);
        var metricsOnly = algorithm.search(grid, false, () -> false);

        assertEquals(first.outcome(), repeated.outcome());
        assertEquals(first.path(), repeated.path());
        assertEquals(first.pathCost(), repeated.pathCost());
        assertEquals(first.exploredCells(), repeated.exploredCells());
        assertEquals(first.steps(), repeated.steps());
        assertEquals(first.outcome(), metricsOnly.outcome());
        assertEquals(first.path(), metricsOnly.path());
        assertEquals(first.pathCost(), metricsOnly.pathCost());
        assertEquals(first.exploredCells(), metricsOnly.exploredCells());
        assertTrue(metricsOnly.steps().isEmpty());
        assertTrace(grid, first);
        assertThrows(UnsupportedOperationException.class, () -> first.path().clear());
        assertThrows(UnsupportedOperationException.class, () -> first.steps().clear());
        assertThrows(UnsupportedOperationException.class,
                () -> first.steps().getFirst().distanceUpdates().clear());
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void stopsBeforeWorkWhenCancelled(SearchAlgorithm algorithm) {
        var result = algorithm.search(DemoMaps.weightedDetour().snapshot(), true, () -> true);

        assertEquals(SearchOutcome.CANCELLED, result.outcome());
        assertEquals(0, result.exploredCells());
        assertTrue(result.steps().isEmpty());
        assertTrue(result.pathCost().isEmpty());
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void cancellationDuringSearchPreservesOnlyPartialTrace(SearchAlgorithm algorithm) {
        var grid = new GridModel(51, 51).snapshot();
        var checks = new AtomicInteger();
        var result = algorithm.search(grid, true, () -> checks.incrementAndGet() > 5);

        assertEquals(SearchOutcome.CANCELLED, result.outcome());
        assertTrue(result.exploredCells() > 0);
        assertTrue(result.exploredCells() < grid.rows() * grid.columns());
        assertTrue(result.path().isEmpty());
        assertTrue(result.pathCost().isEmpty());
        assertTrace(grid, result);
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void supportsMaximumGridSize(SearchAlgorithm algorithm) {
        var model = new GridModel(51, 51);
        model.setStart(new Cell(0, 0));
        model.setGoal(new Cell(50, 50));
        var grid = model.snapshot();
        var result = algorithm.search(grid, false, () -> false);

        assertEquals(100, result.pathLength().orElseThrow());
        assertEquals(100, result.pathCost().orElseThrow());
        assertTrue(result.exploredCells() <= 51 * 51);
        assertValidPath(grid, result);
    }

    private static void assertValidPath(GridSnapshot grid, SearchResult result) {
        assertEquals(SearchOutcome.FOUND, result.outcome());
        assertEquals(grid.start(), result.path().getFirst());
        assertEquals(grid.goal(), result.path().getLast());
        assertEquals(result.path().size(), new HashSet<>(result.path()).size(), "Path has no cycles");
        int measuredCost = 0;
        for (int index = 0; index < result.path().size(); index++) {
            Cell cell = result.path().get(index);
            assertTrue(grid.isOpen(cell), "Path stays inside open cells");
            if (index > 0) {
                Cell previous = result.path().get(index - 1);
                assertEquals(1, Math.abs(cell.row() - previous.row())
                        + Math.abs(cell.column() - previous.column()), "Only cardinal moves are legal");
                measuredCost += grid.costAt(cell);
            }
        }
        assertEquals(measuredCost, result.pathCost().orElseThrow());
    }

    private static void assertTrace(GridSnapshot grid, SearchResult result) {
        assertEquals(result.exploredCells(), result.steps().size());
        var processed = new HashSet<Cell>();
        for (SearchStep step : result.steps()) {
            assertTrue(grid.isOpen(step.processed()));
            assertTrue(processed.add(step.processed()), "A processed cell is counted once");
            for (DistanceUpdate update : step.distanceUpdates()) {
                assertTrue(grid.neighbors(step.processed()).contains(update.cell()));
                assertTrue(update.pathCost() > 0);
            }
        }
    }
}
