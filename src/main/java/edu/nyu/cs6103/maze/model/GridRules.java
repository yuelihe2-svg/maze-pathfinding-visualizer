package edu.nyu.cs6103.maze.model;

final class GridRules {
    private GridRules() { }

    static void dimensions(int rows, int columns) {
        if (rows < 1 || rows > 51 || columns < 1 || columns > 51) {
            throw new IllegalArgumentException("Grid dimensions must each be between 1 and 51");
        }
    }

    static void cost(int cost) {
        if (cost != 1 && cost != 3 && cost != 5) {
            throw new IllegalArgumentException("Terrain cost must be 1, 3, or 5: " + cost);
        }
    }
}
