package edu.nyu.cs6103.maze.model;

/** Zero-based row and column. Grid bounds are checked by the containing grid. */
public record Cell(int row, int column) {
    public Cell {
        if (row < 0 || column < 0) {
            throw new IllegalArgumentException("Cell coordinates must be nonnegative");
        }
    }
}
