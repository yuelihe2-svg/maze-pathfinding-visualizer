package edu.nyu.cs6103.maze.search;

import static org.junit.jupiter.api.Assertions.*;

import edu.nyu.cs6103.maze.demo.DemoMaps;
import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridModel;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import java.util.HashSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Compatibility adapters share the full engine assertions and retain the starter's exact answers. */
class SearchAlgorithmTest {
    static Stream<SearchAlgorithm> algorithms() { return Stream.of(new BfsSearch(), new DijkstraSearch()); }

    static Stream<Arguments> cases() {
        return Stream.of(
                scenario(DemoMaps.weightedDetour().snapshot(), 12, 56, 14, 14),
                scenario(new GridSnapshot(new int[][]{{1,1,1,1,1}, {1,0,0,0,1}, {1,1,1,1,1}},
                        new Cell(1, 0), new Cell(1, 4)), 6, 6, 6, 6),
                scenario(new GridSnapshot(new int[][]{{1,0,1}}, new Cell(0, 0), new Cell(0, 2)), -1, -1, -1, -1),
                scenario(new GridSnapshot(new int[][]{{5}}, new Cell(0, 0), new Cell(0, 0)), 0, 0, 0, 0),
                scenario(new GridSnapshot(new int[][]{{5,3}}, new Cell(0, 0), new Cell(0, 1)), 1, 3, 1, 3),
                scenario(new GridModel(51, 51).snapshot(), 100, 100, 100, 100)).flatMap(s -> s);
    }

    private static Stream<Arguments> scenario(GridSnapshot grid, int bfsMoves, int bfsCost, int moves, int cost) {
        return Stream.of(Arguments.of(new BfsSearch(), grid, bfsMoves, bfsCost),
                Arguments.of(new DijkstraSearch(), grid, moves, cost));
    }

    @ParameterizedTest
    @MethodSource("cases")
    void starterScenariosKeepAnswersAndContracts(SearchAlgorithm algorithm, GridSnapshot grid, int moves, int cost) {
        SearchResult result = algorithm.search(grid, true, () -> false);
        assertEquals(moves, result.pathLength().orElse(-1));
        assertEquals(cost, result.pathCost().orElse(-1));
        assertEquals(moves < 0 ? SearchOutcome.NO_PATH : SearchOutcome.FOUND, result.outcome());
        assertEquals(result.path().size(), new HashSet<>(result.path()).size(), "No path cycles");
        if (moves >= 0) { assertTrue(PathValidator.validateResult(grid, result).valid()); }
        if (moves <= 0) { assertEquals(1, result.exploredCells()); }
        if (moves == 6) { assertEquals(new Cell(0, 0), result.path().get(1), "North wins the tie"); }
        SearchAlgorithmsTest.verifyReplay(grid, result);
        assertEquals(stable(result), stable(algorithm.search(grid, true, () -> false)));
        SearchResult metrics = algorithm.search(grid, false, () -> false);
        SearchAlgorithmsTest.assertDeterministicEquals(result, metrics);
        assertTrue(metrics.steps().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> result.path().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.steps().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.steps().getFirst().distanceUpdates().clear());
    }

    static Stream<Arguments> adapterFixtures() {
        return Fixtures.all().flatMap(f -> algorithms().map(a -> Arguments.of(f, a)));
    }

    @ParameterizedTest
    @MethodSource("adapterFixtures")
    void adaptersMatchVersionedEngineFixtures(Fixtures.Fixture fixture, SearchAlgorithm adapter) {
        assertEquals(adapter.algorithm().name(), adapter.name());
        assertEquals(stable(adapter.algorithm().search(fixture.grid())), stable(adapter.search(fixture.grid())));
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void cancellationThroughLegacyApiRetainsPartialTrace(SearchAlgorithm algorithm) {
        GridSnapshot grid = new GridModel(51, 51).snapshot();
        for (int limit : new int[]{0, 5}) {
            AtomicInteger checks = new AtomicInteger();
            SearchResult result = algorithm.search(grid, true, () -> checks.incrementAndGet() > limit);
            assertEquals(SearchOutcome.CANCELLED, result.outcome());
            assertEquals(limit, result.exploredCells());
            assertTrue(result.path().isEmpty());
            assertTrue(result.pathCost().isEmpty());
            SearchAlgorithmsTest.verifyReplay(grid, result);
        }
    }

    private static SearchResult stable(SearchResult result) {
        return new SearchResult(result.algorithm(), result.outcome(), result.path(), result.pathCost(),
                result.exploredCells(), result.steps(), 0, result.errorMessage());
    }
}
