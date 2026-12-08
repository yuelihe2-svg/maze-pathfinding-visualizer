package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridModel;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import edu.nyu.cs6103.maze.model.SampleMaps;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;

class SearchAlgorithmsTest {
    static Stream<Arguments> cases() {
        return Fixtures.all().flatMap(f -> Arrays.stream(Algorithm.values()).map(a -> Arguments.of(f, a)));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("cases")
    void satisfiesVersionedFixtures(Fixtures.Fixture fixture, Algorithm algorithm) {
        GridSnapshot grid = fixture.grid();
        SearchResult result = algorithm.search(grid);
        assertEquals(algorithm, result.algorithm());
        assertEquals("1", result.implementationVersion());
        if (fixture.minimumMoves() < 0) {
            assertEquals(SearchOutcome.NO_PATH, result.outcome());
            assertTrue(result.path().isEmpty());
            assertTrue(result.pathCost().isEmpty());
            assertTrue(result.pathLength().isEmpty());
            assertEquals(3, result.exploredCells());
        } else {
            assertEquals(SearchOutcome.FOUND, result.outcome());
            assertTrue(PathValidator.validateResult(grid, result).valid());
            if (algorithm == Algorithm.BFS) {
                assertEquals(fixture.minimumMoves(), result.pathLength().orElseThrow());
            }
            if (algorithm == Algorithm.DIJKSTRA || algorithm == Algorithm.ASTAR) {
                assertEquals(fixture.minimumCost(), result.pathCost().orElseThrow());
            }
            if (fixture.minimumMoves() == 0) {
                assertEquals(0, result.pathLength().orElseThrow());
                assertEquals(0, result.pathCost().orElseThrow());
                assertEquals(1, result.exploredCells());
            }
        }
        verifyReplay(grid, result);
        SearchResult repeated = algorithm.search(grid);
        assertDeterministicEquals(result, repeated);
        assertEquals(result.steps(), repeated.steps());
        SearchResult metrics = algorithm.search(grid, SearchOptions.metricsOnly());
        assertDeterministicEquals(result, metrics);
        assertTrue(metrics.steps().isEmpty());
    }

    @Test
    void fixedAnswersAlsoMatchIndependentRelaxationOracle() {
        Fixtures.all().forEach(f -> {
            assertEquals(f.minimumMoves(), Fixtures.oracle(f.grid(), false), f.id());
            assertEquals(f.minimumCost(), Fixtures.oracle(f.grid(), true), f.id());
        });
    }

    @Test
    void weightedDetourDemonstratesMovesVersusCost() {
        GridSnapshot grid = SampleMaps.weightedDetour();
        SearchResult bfs = Algorithm.BFS.search(grid);
        SearchResult dijkstra = Algorithm.DIJKSTRA.search(grid);
        assertEquals(4, bfs.pathLength().orElseThrow());
        assertEquals(16, bfs.pathCost().orElseThrow());
        assertEquals(6, dijkstra.pathLength().orElseThrow());
        assertEquals(6, dijkstra.pathCost().orElseThrow());
        // A real integration input with different replay lengths for the two panels.
        assertNotEquals(bfs.steps().size(), dijkstra.steps().size());
    }

    @Test
    void aStarRelaxesCostsAndPredecessorsWithoutAddingDuplicateFrontierCells() {
        GridSnapshot grid = Fixtures.load("f5-improvement").grid();
        SearchResult result = Algorithm.ASTAR.search(grid);
        Cell target = new Cell(3, 2);
        List<DistanceUpdate> updates = result.steps().stream()
                .flatMap(step -> step.distanceUpdates().stream()).filter(u -> u.cell().equals(target)).toList();
        assertEquals(List.of(6, 4), updates.stream().map(DistanceUpdate::pathCost).toList());
        assertEquals(List.of(new Cell(2, 2), new Cell(3, 1)),
                updates.stream().map(DistanceUpdate::predecessor).toList());
        assertEquals(List.of(4, 2), updates.stream().map(DistanceUpdate::pathLength).toList());
        assertEquals(1, result.steps().stream().flatMap(step -> step.frontierAdded().stream())
                .filter(target::equals).count());
        assertEquals(1, result.steps().stream().filter(step -> step.processed().equals(target)).count());
        assertEquals(15, result.pathCost().orElseThrow());
    }

    @Test
    void staleEntriesAreDiscardedWhenAnUnreachableSearchExhaustsItsQueue() {
        // Keep the weighted F5 region, but put the goal beyond a complete wall barrier.
        GridSnapshot source = Fixtures.load("f5-improvement").grid();
        GridModel model = new GridModel(5, 6);
        model.setStart(source.start());
        for (int r = 0; r < model.rows(); r++) {
            for (int c = 0; c < model.columns(); c++) {
                Cell cell = new Cell(r, c);
                if (r < source.rows() && c < source.columns()) {
                    model.setTerrainCost(cell, source.terrainCost(cell));
                } else if (!cell.equals(model.goal())) {
                    model.setWall(cell, true);
                }
            }
        }
        GridSnapshot grid = model.snapshot();
        SearchResult result = Algorithm.ASTAR.search(grid);
        long relaxations = result.steps().stream().mapToLong(s -> s.distanceUpdates().size()).sum();
        long discoveries = result.steps().stream().mapToLong(s -> s.frontierAdded().size()).sum();
        assertTrue(relaxations > discoveries, "The fixture must create stale priority-queue entries");
        assertEquals(SearchOutcome.NO_PATH, result.outcome());
        assertEquals(20, result.exploredCells());
        assertEquals(20, result.steps().size());
        verifyReplay(grid, result);
    }

    @Test
    void aStarHandlesMinimumTerrainCostGreaterThanOne() {
        GridModel model = new GridModel(3, 3);
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) { model.setTerrainCost(new Cell(r, c), 3); }
        }
        model.setTerrainCost(new Cell(0, 1), 5);
        GridSnapshot grid = model.snapshot();
        assertEquals(3, grid.minimumTerrainCost());
        SearchResult result = Algorithm.ASTAR.search(grid);
        assertEquals(12, result.pathCost().orElseThrow());
        assertTrue(PathValidator.validateResult(grid, result).valid());
        assertEquals(Fixtures.oracle(grid, true), result.pathCost().orElseThrow());
    }

    @ParameterizedTest
    @EnumSource(Algorithm.class)
    void deterministicTiesPreferNorthAndDfsPushesInReverse(Algorithm algorithm) {
        GridModel model = new GridModel(3, 3);
        model.setEndpoints(new Cell(1, 1), new Cell(0, 2));
        SearchResult result = algorithm.search(model.snapshot());
        assertEquals(new Cell(0, 1), result.steps().get(1).processed());
        assertEquals(List.of(new Cell(1, 1), new Cell(0, 1), new Cell(0, 2)), result.path());
    }

    static IntStream randomSeeds() { return IntStream.range(0, 40); }

    @ParameterizedTest
    @MethodSource("randomSeeds")
    void randomWeightedMapsAgreeWithIndependentOracle(int seed) {
        Random random = new Random(seed);
        GridModel model = new GridModel(3 + random.nextInt(5), 3 + random.nextInt(5));
        for (int r = 0; r < model.rows(); r++) {
            for (int c = 0; c < model.columns(); c++) {
                Cell cell = new Cell(r, c);
                model.setTerrainCost(cell, 2 * random.nextInt(3) + 1);
                if (!cell.equals(model.start()) && !cell.equals(model.goal())) {
                    model.setWall(cell, random.nextDouble() < 0.28);
                }
            }
        }
        GridSnapshot grid = model.snapshot();
        int optimalMoves = Fixtures.oracle(grid, false), optimalCost = Fixtures.oracle(grid, true);
        for (Algorithm algorithm : Algorithm.values()) {
            SearchResult result = algorithm.search(grid);
            assertEquals(optimalMoves < 0 ? SearchOutcome.NO_PATH : SearchOutcome.FOUND, result.outcome());
            if (optimalMoves >= 0) {
                assertTrue(PathValidator.validateResult(grid, result).valid());
                if (algorithm == Algorithm.BFS) { assertEquals(optimalMoves, result.pathLength().orElseThrow()); }
                if (algorithm == Algorithm.ASTAR || algorithm == Algorithm.DIJKSTRA) {
                    assertEquals(optimalCost, result.pathCost().orElseThrow());
                }
            }
            verifyReplay(grid, result);
        }
    }

    @ParameterizedTest
    @EnumSource(Algorithm.class)
    void cancellationBeforeAndDuringSearchHasNoPathMetrics(Algorithm algorithm) {
        GridSnapshot grid = new GridModel(51, 51).snapshot();
        SearchResult before = algorithm.search(grid, new SearchOptions(true, () -> true));
        assertCancelled(before, 0);
        AtomicInteger checks = new AtomicInteger();
        SearchResult during = algorithm.search(grid, new SearchOptions(true, () -> checks.incrementAndGet() >= 4));
        assertCancelled(during, 3);
        verifyReplay(grid, during);
        AtomicInteger metricsChecks = new AtomicInteger();
        SearchResult metrics = algorithm.search(grid,
                new SearchOptions(false, () -> metricsChecks.incrementAndGet() >= 4));
        assertDeterministicEquals(during, metrics);
        assertTrue(metrics.steps().isEmpty());
    }

    @ParameterizedTest
    @EnumSource(Algorithm.class)
    void respectsThreadInterruptionWithoutClearingIt(Algorithm algorithm) {
        try {
            Thread.currentThread().interrupt();
            assertCancelled(algorithm.search(new GridModel(3, 3).snapshot()), 0);
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void immutableResultsAndOperationalErrorsHaveExplicitContracts() {
        SearchResult result = Algorithm.BFS.search(new GridModel(3, 3).snapshot());
        assertThrows(UnsupportedOperationException.class, () -> result.path().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.steps().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.steps().getFirst().frontierAdded().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.steps().getFirst().distanceUpdates().clear());
        SearchResult error = SearchResult.error(Algorithm.BFS, "Worker failed");
        assertEquals(SearchOutcome.ERROR, error.outcome());
        assertTrue(error.pathLength().isEmpty());
        assertTrue(error.pathCost().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> SearchResult.error(Algorithm.BFS, ""));
        assertThrows(IllegalArgumentException.class, () -> new SearchResult(Algorithm.BFS, SearchOutcome.NO_PATH,
                List.of(), OptionalInt.empty(), 0, List.of(), 0, " "));
        assertThrows(IllegalArgumentException.class, () -> new SearchResult(Algorithm.BFS, SearchOutcome.NO_PATH,
                List.of(new Cell(0, 0)), OptionalInt.of(0), 0, List.of(), 0, null));
    }

    private static void assertCancelled(SearchResult result, int explored) {
        assertEquals(SearchOutcome.CANCELLED, result.outcome());
        assertEquals(explored, result.exploredCells());
        assertTrue(result.path().isEmpty());
        assertTrue(result.pathLength().isEmpty());
        assertTrue(result.pathCost().isEmpty());
    }

    static void assertDeterministicEquals(SearchResult expected, SearchResult actual) {
        assertEquals(expected.algorithm(), actual.algorithm());
        assertEquals(expected.outcome(), actual.outcome());
        assertEquals(expected.path(), actual.path());
        assertEquals(expected.pathLength(), actual.pathLength());
        assertEquals(expected.pathCost(), actual.pathCost());
        assertEquals(expected.exploredCells(), actual.exploredCells());
    }

    static void verifyReplay(GridSnapshot grid, SearchResult result) {
        Set<Cell> frontier = new HashSet<>(List.of(grid.start()));
        Set<Cell> processed = new HashSet<>();
        Map<Cell, Integer> costs = new HashMap<>(), lengths = new HashMap<>();
        costs.put(grid.start(), 0);
        lengths.put(grid.start(), 0);
        assertEquals(result.exploredCells(), result.steps().size());
        for (int i = 0; i < result.steps().size(); i++) {
            SearchStep step = result.steps().get(i);
            assertEquals(i, step.sequence());
            assertTrue(frontier.remove(step.processed()), "Only a live frontier cell may be processed");
            assertTrue(processed.add(step.processed()), "Duplicate/stale entries must not be counted");
            assertFalse(grid.isWall(step.processed()));
            for (Cell added : step.frontierAdded()) {
                assertFalse(processed.contains(added));
                assertTrue(frontier.add(added), "A cheaper priority-queue entry is not a new frontier cell");
            }
            for (DistanceUpdate update : step.distanceUpdates()) {
                assertTrue(grid.isOpen(update.cell()));
                assertEquals(1, Math.abs(step.processed().row() - update.cell().row())
                        + Math.abs(step.processed().column() - update.cell().column()));
                assertTrue(frontier.contains(update.cell()));
                assertEquals(step.processed(), update.predecessor());
                assertEquals(costs.get(update.predecessor()) + grid.terrainCost(update.cell()), update.pathCost());
                assertEquals(lengths.get(update.predecessor()) + 1, update.pathLength());
                costs.put(update.cell(), update.pathCost());
                lengths.put(update.cell(), update.pathLength());
            }
        }
        if (result.outcome() == SearchOutcome.FOUND) {
            assertEquals(grid.goal(), result.steps().getLast().processed());
            assertEquals(costs.get(grid.goal()).intValue(), result.pathCost().orElseThrow());
        }
    }
}
