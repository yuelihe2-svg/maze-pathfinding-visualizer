package edu.nyu.cs6103.maze.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Random;

/** Seeded iterative depth-first carving; supports odd, even, and single-cell sizes. */
public final class MazeGenerator {
    private static final int[] DR = {-1, 0, 1, 0};
    private static final int[] DC = {0, 1, 0, -1};

    public GridSnapshot generate(GenerationSettings settings) {
        Objects.requireNonNull(settings, "settings");
        int rows = settings.rows(), columns = settings.columns();
        boolean[][] walls = new boolean[rows][columns];
        for (boolean[] row : walls) { Arrays.fill(row, true); }
        Random random = new Random(settings.seed());
        Cell start = new Cell(0, 0), goal = new Cell(rows - 1, columns - 1);
        Deque<Cell> stack = new ArrayDeque<>();
        walls[0][0] = false;
        stack.push(start);
        while (!stack.isEmpty()) {
            Cell current = stack.peek();
            List<Cell> candidates = new ArrayList<>(4);
            for (int d = 0; d < 4; d++) {
                int r = current.row() + 2 * DR[d], c = current.column() + 2 * DC[d];
                if (r >= 0 && r < rows && c >= 0 && c < columns && walls[r][c]) {
                    candidates.add(new Cell(r, c));
                }
            }
            if (candidates.isEmpty()) {
                stack.pop();
            } else {
                Cell next = candidates.get(random.nextInt(candidates.size()));
                walls[(current.row() + next.row()) / 2][(current.column() + next.column()) / 2] = false;
                walls[next.row()][next.column()] = false;
                stack.push(next);
            }
        }
        // Connect a bottom/right boundary goal on even-sized grids to a carved room.
        int anchorRow = goal.row() - goal.row() % 2;
        int anchorColumn = goal.column() - goal.column() % 2;
        for (int r = anchorRow; r <= goal.row(); r++) { walls[r][anchorColumn] = false; }
        for (int c = anchorColumn; c <= goal.column(); c++) { walls[goal.row()][c] = false; }
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < columns; c++) {
                if (!walls[r][c]) { continue; }
                int openNeighbors = 0;
                for (int d = 0; d < 4; d++) {
                    int nr = r + DR[d], nc = c + DC[d];
                    if (nr >= 0 && nr < rows && nc >= 0 && nc < columns && !walls[nr][nc]) {
                        openNeighbors++;
                    }
                }
                if (openNeighbors >= 2 && random.nextDouble() < settings.extraPassageProbability()) {
                    walls[r][c] = false;
                }
            }
        }
        int[][] costs = new int[rows][columns];
        int[] choices = {1, 3, 5};
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < columns; c++) {
                costs[r][c] = settings.weightedTerrain() ? choices[random.nextInt(3)] : 1;
            }
        }
        return new GridSnapshot(walls, costs, start, goal, settings);
    }
}
