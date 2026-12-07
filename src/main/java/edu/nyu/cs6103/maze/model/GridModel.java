package edu.nyu.cs6103.maze.model;

import java.util.Arrays;

/** Mutable editor state, owned exclusively by the Swing event dispatch thread. */
public final class GridModel {
    private final int[][] costs;
    private Cell start;
    private Cell goal;

    public GridModel(int rows, int columns) {
        if (rows < 1 || rows > GridSnapshot.MAX_SIZE || columns < 1 || columns > GridSnapshot.MAX_SIZE) {
            throw new IllegalArgumentException("Grid dimensions must be between 1 and 51.");
        }
        costs = new int[rows][columns];
        for (int[] row : costs) Arrays.fill(row, 1);
        start = new Cell(rows / 2, 0);
        goal = new Cell(rows / 2, columns - 1);
    }

    public int rows() { return costs.length; }
    public int columns() { return costs[0].length; }
    public Cell start() { return start; }
    public Cell goal() { return goal; }

    private void requireInside(Cell cell) {
        if (cell == null || cell.row() < 0 || cell.row() >= rows()
                || cell.column() < 0 || cell.column() >= columns()) {
            throw new IllegalArgumentException("Cell is outside the grid.");
        }
    }

    public int costAt(Cell cell) {
        requireInside(cell);
        return costs[cell.row()][cell.column()];
    }

    public boolean setCost(Cell cell, int cost) {
        requireInside(cell);
        GridSnapshot.validateCost(cost);
        if (cost == 0 && (cell.equals(start) || cell.equals(goal))) {
            throw new IllegalArgumentException("Move the start or goal before placing a wall here.");
        }
        if (costAt(cell) == cost) return false;
        costs[cell.row()][cell.column()] = cost;
        return true;
    }

    public boolean setStart(Cell cell) {
        requireOpen(cell);
        if (start.equals(cell)) return false;
        start = cell;
        return true;
    }

    public boolean setGoal(Cell cell) {
        requireOpen(cell);
        if (goal.equals(cell)) return false;
        goal = cell;
        return true;
    }

    private void requireOpen(Cell cell) {
        if (costAt(cell) == 0) throw new IllegalArgumentException("Choose an open cell for an endpoint.");
    }

    public GridSnapshot snapshot() {
        return new GridSnapshot(costs, start, goal);
    }
}
