package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridModel;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalInt;
import static org.junit.jupiter.api.Assertions.*;

class PathValidatorTest {
    @Test
    void validatesManualPathAndExcludesStartingCost() {
        GridModel model = new GridModel(1, 3);
        model.setTerrainCost(model.start(), 5);
        model.setTerrainCost(new Cell(0, 1), 3);
        PathValidator.Validation validation = PathValidator.validate(model.snapshot(),
                List.of(new Cell(0, 0), new Cell(0, 1), new Cell(0, 2)));
        assertTrue(validation.valid());
        assertEquals(2, validation.pathLength().orElseThrow());
        assertEquals(4, validation.pathCost().orElseThrow());
    }

    @Test
    void catchesEmptyWrongEndpointsDiagonalsWallsAndOutsideCells() {
        GridModel model = new GridModel(3, 3);
        model.setWall(new Cell(0, 1), true);
        GridSnapshot grid = model.snapshot();
        List<List<Cell>> invalid = List.of(
                List.of(),
                List.of(new Cell(1, 0), new Cell(2, 0), new Cell(2, 1), new Cell(2, 2)),
                List.of(new Cell(0, 0), new Cell(1, 1), new Cell(2, 2)),
                List.of(new Cell(0, 0), new Cell(0, 1), new Cell(0, 2), new Cell(1, 2), new Cell(2, 2)),
                List.of(new Cell(0, 0), new Cell(3, 0), new Cell(2, 2)),
                List.of(new Cell(0, 0), new Cell(1, 0)),
                Arrays.asList(new Cell(0, 0), null, new Cell(2, 2)));
        for (List<Cell> path : invalid) {
            PathValidator.Validation validation = PathValidator.validate(grid, path);
            assertFalse(validation.valid());
            assertTrue(validation.pathCost().isEmpty());
        }
        assertFalse(PathValidator.validate(grid, null).valid());
    }

    @Test
    void rejectsIncorrectReportedCostWithoutTrustingSearchBookkeeping() {
        GridSnapshot grid = new GridModel(1, 2).snapshot();
        SearchResult incorrect = new SearchResult(Algorithm.BFS, SearchOutcome.FOUND,
                List.of(new Cell(0, 0), new Cell(0, 1)), OptionalInt.of(99), 2, List.of(), 0, null);
        assertFalse(PathValidator.validateResult(grid, incorrect).valid());
        assertFalse(PathValidator.validateResult(grid, SearchResult.error(Algorithm.BFS, "failure")).valid());
    }
}
