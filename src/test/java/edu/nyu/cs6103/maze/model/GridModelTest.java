package edu.nyu.cs6103.maze.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class GridModelTest {
    @ParameterizedTest
    @CsvSource({"0,1", "1,0", "52,1", "1,52", "-1,3"})
    void rejectsUnsupportedDimensions(int rows, int columns) {
        assertThrows(IllegalArgumentException.class, () -> new GridModel(rows, columns));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2, 4, -1, 6})
    void invalidCostDoesNotMutateModel(int cost) {
        GridModel model = new GridModel(2, 2);
        GridSnapshot before = model.snapshot();
        assertThrows(IllegalArgumentException.class, () -> model.setTerrainCost(new Cell(0, 1), cost));
        assertEquals(before, model.snapshot());
    }

    @Test
    void preservesAllCostsWallsAndCoincidentEndpoints() {
        GridModel model = new GridModel(2, 3);
        model.setTerrainCost(new Cell(0, 1), 3);
        model.setTerrainCost(new Cell(1, 1), 5);
        model.setWall(new Cell(1, 1), true);
        model.setEndpoints(new Cell(0, 1), new Cell(0, 1));
        GridSnapshot grid = model.snapshot();
        assertEquals(1, grid.terrainCost(new Cell(0, 0)));
        assertEquals(3, grid.terrainCost(grid.start()));
        assertEquals(5, grid.terrainCost(new Cell(1, 1)));
        assertTrue(grid.isWall(new Cell(1, 1)));
        assertEquals(grid.start(), grid.goal());
    }

    @Test
    void rejectsBlockedAndOutsideEndpointsAtomically() {
        GridModel model = new GridModel(3, 3);
        model.setWall(new Cell(1, 1), true);
        GridSnapshot before = model.snapshot();
        assertThrows(IllegalArgumentException.class, () -> model.setEndpoints(new Cell(0, 1), new Cell(1, 1)));
        assertThrows(IllegalArgumentException.class, () -> model.setGoal(new Cell(3, 0)));
        assertThrows(IllegalArgumentException.class, () -> model.setStart(new Cell(1, 1)));
        assertThrows(IllegalArgumentException.class, () -> model.setWall(model.start(), true));
        assertThrows(IllegalArgumentException.class, () -> model.setWall(model.goal(), true));
        assertEquals(before, model.snapshot());
    }

    @Test
    void snapshotCannotBeChangedThroughAnyArrayOrModelAlias() {
        boolean[][] walls = {{false, false}, {false, false}};
        int[][] costs = {{1, 3}, {5, 1}};
        GridSnapshot snapshot = new GridSnapshot(walls, costs, new Cell(0, 0), new Cell(1, 1));
        walls[0][1] = true;
        costs[0][1] = 5;
        snapshot.copyWalls()[0][1] = true;
        snapshot.copyTerrainCosts()[0][1] = 5;
        GridModel editable = new GridModel(snapshot);
        editable.setWall(new Cell(0, 1), true);
        editable.setTerrainCost(new Cell(1, 0), 1);
        editable.setStart(new Cell(1, 0));
        assertFalse(snapshot.isWall(new Cell(0, 1)));
        assertEquals(3, snapshot.terrainCost(new Cell(0, 1)));
        assertEquals(5, snapshot.terrainCost(new Cell(1, 0)));
        assertEquals(new Cell(0, 0), snapshot.start());
        assertEquals(snapshot, new GridModel(snapshot).snapshot());
        assertEquals(snapshot.hashCode(), new GridModel(snapshot).snapshot().hashCode());
    }

    @Test
    void validatesImportedArraysAndEndpoints() {
        Cell origin = new Cell(0, 0);
        assertThrows(IllegalArgumentException.class, () -> new GridSnapshot(new boolean[0][], new int[0][], origin, origin));
        assertThrows(IllegalArgumentException.class, () -> new GridSnapshot(new boolean[][]{{false}, {}}, new int[][]{{1}, {1}}, origin, origin));
        assertThrows(IllegalArgumentException.class, () -> new GridSnapshot(new boolean[][]{{false}}, new int[][]{{2}}, origin, origin));
        assertThrows(IllegalArgumentException.class, () -> new GridSnapshot(new boolean[][]{{true}}, new int[][]{{1}}, origin, origin));
        assertThrows(IllegalArgumentException.class, () -> new GridSnapshot(new boolean[][]{{false}}, new int[][]{{1}}, origin, new Cell(0, 1)));
        assertThrows(IllegalArgumentException.class, () -> new Cell(-1, 0));
    }

    @Test
    void neighborsUseNeswOrderAndExcludeWallsAndBoundaries() {
        GridModel model = new GridModel(3, 3);
        assertEquals(List.of(new Cell(0, 1), new Cell(1, 2), new Cell(2, 1), new Cell(1, 0)),
                model.snapshot().neighbors(new Cell(1, 1)));
        model.setWall(new Cell(0, 1), true);
        assertEquals(List.of(new Cell(1, 0)), model.snapshot().neighbors(new Cell(0, 0)));
        assertFalse(model.snapshot().contains(new Cell(3, 0)));
        assertThrows(IllegalArgumentException.class, () -> model.snapshot().terrainCost(new Cell(3, 0)));
        assertThrows(UnsupportedOperationException.class, () -> model.snapshot().neighbors(new Cell(1, 1)).clear());
    }

    @Test
    void minimumCostIgnoresBlockedTerrain() {
        GridSnapshot grid = new GridSnapshot(new boolean[][]{{false, true, false}},
                new int[][]{{3, 1, 5}}, new Cell(0, 0), new Cell(0, 2));
        assertEquals(3, grid.minimumTerrainCost());
    }
}
