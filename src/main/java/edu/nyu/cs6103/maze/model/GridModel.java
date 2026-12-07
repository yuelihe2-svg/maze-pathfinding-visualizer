package edu.nyu.cs6103.maze.model;

import java.util.Arrays;
import java.util.Objects;

/** Mutable editor model. Confine it to the EDT; give workers snapshots instead. */
public final class GridModel {
    private final boolean[][] walls;
    private final int[][] costs;
    private Cell start;
    private Cell goal;
    private GenerationSettings generationSettings;

    public GridModel(int rows, int columns) {
        GridRules.dimensions(rows, columns);
        walls = new boolean[rows][columns];
        costs = new int[rows][columns];
        for (int[] row : costs) { Arrays.fill(row, 1); }
        start = new Cell(0, 0);
        goal = new Cell(rows - 1, columns - 1);
    }

    public GridModel(GridSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        walls = snapshot.copyWalls();
        costs = snapshot.copyTerrainCosts();
        start = snapshot.start();
        goal = snapshot.goal();
        generationSettings = snapshot.generationSettings().orElse(null);
    }

    public int rows() { return walls.length; }
    public int columns() { return walls[0].length; }
    public Cell start() { return start; }
    public Cell goal() { return goal; }

    public void setWall(Cell cell, boolean wall) {
        requireBounds(cell);
        if (wall && (cell.equals(start) || cell.equals(goal))) {
            throw new IllegalArgumentException("Start and goal must remain traversable");
        }
        walls[cell.row()][cell.column()] = wall;
        generationSettings = null;
    }

    public void setTerrainCost(Cell cell, int cost) {
        requireBounds(cell);
        GridRules.cost(cost);
        costs[cell.row()][cell.column()] = cost;
        generationSettings = null;
    }

    /** Validates both endpoints before mutating either of them. */
    public void setEndpoints(Cell start, Cell goal) {
        requireOpen(start);
        requireOpen(goal);
        this.start = start;
        this.goal = goal;
        generationSettings = null;
    }

    public void setStart(Cell start) { setEndpoints(start, goal); }
    public void setGoal(Cell goal) { setEndpoints(start, goal); }

    public GridSnapshot snapshot() {
        return new GridSnapshot(walls, costs, start, goal, generationSettings);
    }

    private void requireBounds(Cell cell) {
        if (cell == null || cell.row() >= rows() || cell.column() >= columns()) {
            throw new IllegalArgumentException("Cell is outside the grid: " + cell);
        }
    }

    private void requireOpen(Cell cell) {
        requireBounds(cell);
        if (walls[cell.row()][cell.column()]) {
            throw new IllegalArgumentException("Endpoint cannot be a wall: " + cell);
        }
    }
}
