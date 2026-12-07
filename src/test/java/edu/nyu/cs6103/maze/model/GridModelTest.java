package edu.nyu.cs6103.maze.model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class GridModelTest {
    @Test
    void snapshotKeepsOriginalCostsAndEndpointsAfterEditing() {
        var model = new GridModel(3, 4);
        var snapshot = model.snapshot();
        model.setCost(new Cell(0, 1), 5);
        model.setStart(new Cell(0, 0));
        model.setGoal(new Cell(2, 3));

        assertEquals(1, snapshot.costAt(new Cell(0, 1)));
        assertEquals(new Cell(1, 0), snapshot.start());
        assertEquals(new Cell(1, 3), snapshot.goal());
    }

    @Test
    void snapshotCopiesCallerOwnedMatrix() {
        int[][] costs = {{1, 3}, {5, 1}};
        var snapshot = new GridSnapshot(costs, new Cell(0, 0), new Cell(1, 1));
        costs[0][1] = 0;
        costs[1] = new int[] {0, 0};

        assertEquals(3, snapshot.costAt(new Cell(0, 1)));
        assertEquals(5, snapshot.costAt(new Cell(1, 0)));
        assertTrue(snapshot.isOpen(snapshot.goal()));
    }

    @Test
    void rejectsInvalidDimensionsShapeAndCosts() {
        Cell origin = new Cell(0, 0);
        assertThrows(IllegalArgumentException.class, () -> new GridModel(0, 3));
        assertThrows(IllegalArgumentException.class, () -> new GridModel(3, 52));
        assertThrows(IllegalArgumentException.class,
                () -> new GridSnapshot(new int[0][], origin, origin));
        assertThrows(IllegalArgumentException.class,
                () -> new GridSnapshot(new int[][] {{1}, {1, 1}}, origin, origin));
        assertThrows(IllegalArgumentException.class,
                () -> new GridSnapshot(new int[][] {{1, 2}}, origin, origin));
        assertThrows(IllegalArgumentException.class,
                () -> new GridSnapshot(new int[][] {{1}, null}, origin, origin));
    }

    @Test
    void endpointsMustBeOpenAndCannotBePaintedAsWalls() {
        var model = new GridModel(3, 3);
        Cell wall = new Cell(0, 0);
        model.setCost(wall, 0);

        assertThrows(IllegalArgumentException.class, () -> model.setStart(wall));
        assertThrows(IllegalArgumentException.class, () -> model.setGoal(wall));
        assertThrows(IllegalArgumentException.class, () -> model.setCost(model.start(), 0));
        assertThrows(IllegalArgumentException.class, () -> model.setCost(model.goal(), 0));
        assertThrows(IllegalArgumentException.class, () -> model.setGoal(new Cell(3, 0)));
        assertThrows(IllegalArgumentException.class,
                () -> new GridSnapshot(new int[][] {{0, 1}}, wall, new Cell(0, 1)));
    }

    @Test
    void neighborsHaveFixedOrderAndExcludeWallsAndOutOfBoundsCells() {
        var model = new GridModel(3, 3);
        Cell center = new Cell(1, 1);
        assertEquals(List.of(new Cell(0, 1), new Cell(1, 2), new Cell(2, 1), new Cell(1, 0)),
                model.snapshot().neighbors(center));
        model.setCost(new Cell(0, 1), 0);
        assertEquals(List.of(new Cell(1, 2), new Cell(2, 1), new Cell(1, 0)),
                model.snapshot().neighbors(center));
        assertEquals(List.of(new Cell(1, 0)), model.snapshot().neighbors(new Cell(0, 0)));
    }
}
