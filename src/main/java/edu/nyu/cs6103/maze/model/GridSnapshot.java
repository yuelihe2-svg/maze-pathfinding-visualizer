package edu.nyu.cs6103.maze.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Immutable input shared by search, future playback, and persistence. */
public final class GridSnapshot {
    public static final int MAX_SIZE = 51;
    private final int[][] costs;
    private final Cell start;
    private final Cell goal;

    /** Zero means a wall; traversable cells cost 1, 3, or 5 to enter. */
    public GridSnapshot(int[][] costs, Cell start, Cell goal) {
        Objects.requireNonNull(costs, "costs");
        if (costs.length < 1 || costs.length > MAX_SIZE || costs[0] == null
                || costs[0].length < 1 || costs[0].length > MAX_SIZE) {
            throw new IllegalArgumentException("Grid dimensions must be between 1 and 51.");
        }
        int columns = costs[0].length;
        this.costs = new int[costs.length][columns];
        for (int row = 0; row < costs.length; row++) {
            if (costs[row] == null || costs[row].length != columns) {
                throw new IllegalArgumentException("The grid must be rectangular.");
            }
            for (int column = 0; column < columns; column++) {
                validateCost(costs[row][column]);
                this.costs[row][column] = costs[row][column];
            }
        }
        this.start = Objects.requireNonNull(start, "start");
        this.goal = Objects.requireNonNull(goal, "goal");
        if (!isOpen(start) || !isOpen(goal)) {
            throw new IllegalArgumentException("Start and goal must be open cells inside the grid.");
        }
    }

    static void validateCost(int cost) {
        if (cost != 0 && cost != 1 && cost != 3 && cost != 5) {
            throw new IllegalArgumentException("Cell cost must be 0 (wall), 1, 3, or 5.");
        }
    }

    public int rows() { return costs.length; }
    public int columns() { return costs[0].length; }
    public Cell start() { return start; }
    public Cell goal() { return goal; }

    public boolean contains(Cell cell) {
        return cell != null && cell.row() >= 0 && cell.row() < rows()
                && cell.column() >= 0 && cell.column() < columns();
    }

    public boolean isOpen(Cell cell) {
        return contains(cell) && costs[cell.row()][cell.column()] != 0;
    }

    public int costAt(Cell cell) {
        if (!contains(cell)) throw new IllegalArgumentException("Cell is outside the grid.");
        return costs[cell.row()][cell.column()];
    }

    /** Only open neighbors, in the contract's fixed north/east/south/west order. */
    public List<Cell> neighbors(Cell cell) {
        if (!contains(cell)) throw new IllegalArgumentException("Cell is outside the grid.");
        var neighbors = new ArrayList<Cell>(4);
        for (Cell candidate : List.of(new Cell(cell.row() - 1, cell.column()),
                new Cell(cell.row(), cell.column() + 1),
                new Cell(cell.row() + 1, cell.column()),
                new Cell(cell.row(), cell.column() - 1))) {
            if (isOpen(candidate)) neighbors.add(candidate);
        }
        return List.copyOf(neighbors);
    }
}
