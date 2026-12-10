package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.Cell;
import java.util.Objects;

/** A discovered or improved predecessor, with actual route moves and terrain cost. */
public record DistanceUpdate(Cell cell, Cell predecessor, int pathLength, int pathCost) {
    public DistanceUpdate {
        Objects.requireNonNull(cell, "cell");
        Objects.requireNonNull(predecessor, "predecessor");
        if (pathLength < 1 || pathCost < 1) {
            throw new IllegalArgumentException("A neighbor update requires positive length and cost");
        }
    }
}
