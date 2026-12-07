package edu.nyu.cs6103.maze.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Deeply immutable weighted map, safe to share between workers and UI panels. */
public final class GridSnapshot {
    private final boolean[][] walls;
    private final int[][] costs;
    private final Cell start;
    private final Cell goal;
    private final GenerationSettings generationSettings;
    private final int minimumTerrainCost;

    public GridSnapshot(boolean[][] walls, int[][] costs, Cell start, Cell goal) {
        this(walls, costs, start, goal, null);
    }

    public GridSnapshot(boolean[][] walls, int[][] costs, Cell start, Cell goal,
                        GenerationSettings generationSettings) {
        Objects.requireNonNull(walls, "walls");
        Objects.requireNonNull(costs, "costs");
        int columns = walls.length == 0 || walls[0] == null ? 0 : walls[0].length;
        GridRules.dimensions(walls.length, columns);
        if (costs.length != walls.length) {
            throw new IllegalArgumentException("Walls and terrain must have matching dimensions");
        }
        this.walls = new boolean[walls.length][];
        this.costs = new int[walls.length][];
        int minimum = Integer.MAX_VALUE;
        for (int r = 0; r < walls.length; r++) {
            if (walls[r] == null || costs[r] == null
                    || walls[r].length != columns || costs[r].length != columns) {
                throw new IllegalArgumentException("Walls and terrain must be rectangular and match");
            }
            this.walls[r] = walls[r].clone();
            this.costs[r] = costs[r].clone();
            for (int c = 0; c < columns; c++) {
                GridRules.cost(this.costs[r][c]);
                if (!this.walls[r][c]) {
                    minimum = Math.min(minimum, this.costs[r][c]);
                }
            }
        }
        requireOpen(start);
        requireOpen(goal);
        this.start = start;
        this.goal = goal;
        if (generationSettings != null && (generationSettings.rows() != rows()
                || generationSettings.columns() != columns())) {
            throw new IllegalArgumentException("Generation settings must match snapshot dimensions");
        }
        this.generationSettings = generationSettings;
        minimumTerrainCost = minimum;
    }

    public int rows() { return walls.length; }
    public int columns() { return walls[0].length; }
    public Cell start() { return start; }
    public Cell goal() { return goal; }
    public int minimumTerrainCost() { return minimumTerrainCost; }
    public Optional<GenerationSettings> generationSettings() {
        return Optional.ofNullable(generationSettings);
    }

    public boolean contains(Cell cell) {
        return cell != null && cell.row() < rows() && cell.column() < columns();
    }

    public boolean isWall(Cell cell) {
        requireBounds(cell);
        return walls[cell.row()][cell.column()];
    }

    public int terrainCost(Cell cell) {
        requireBounds(cell);
        return costs[cell.row()][cell.column()];
    }

    /** Traversable neighbors in the proposal's north, east, south, west order. */
    public List<Cell> neighbors(Cell cell) {
        requireBounds(cell);
        List<Cell> result = new ArrayList<>(4);
        int[] dr = {-1, 0, 1, 0};
        int[] dc = {0, 1, 0, -1};
        for (int d = 0; d < 4; d++) {
            int r = cell.row() + dr[d], c = cell.column() + dc[d];
            if (r >= 0 && r < rows() && c >= 0 && c < columns() && !walls[r][c]) {
                result.add(new Cell(r, c));
            }
        }
        return List.copyOf(result);
    }

    public boolean[][] copyWalls() {
        return Arrays.stream(walls).map(boolean[]::clone).toArray(boolean[][]::new);
    }

    public int[][] copyTerrainCosts() {
        return Arrays.stream(costs).map(int[]::clone).toArray(int[][]::new);
    }

    private void requireBounds(Cell cell) {
        if (!contains(cell)) {
            throw new IllegalArgumentException("Cell is outside the grid: " + cell);
        }
    }

    private void requireOpen(Cell cell) {
        requireBounds(cell);
        if (isWall(cell)) {
            throw new IllegalArgumentException("Endpoint cannot be a wall: " + cell);
        }
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof GridSnapshot that)) { return false; }
        return start.equals(that.start) && goal.equals(that.goal)
                && Arrays.deepEquals(walls, that.walls) && Arrays.deepEquals(costs, that.costs)
                && Objects.equals(generationSettings, that.generationSettings);
    }

    @Override
    public int hashCode() {
        return Objects.hash(Arrays.deepHashCode(walls), Arrays.deepHashCode(costs),
                start, goal, generationSettings);
    }
}
