package edu.nyu.cs6103.maze.model;

/** A zero-based position; the grid is responsible for checking its bounds. */
public record Cell(int row, int column) {
}
