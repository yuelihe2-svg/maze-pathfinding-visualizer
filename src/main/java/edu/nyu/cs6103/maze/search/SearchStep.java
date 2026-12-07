package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.Cell;
import java.util.List;
import java.util.Objects;

/** One processed cell and all frontier changes from that processing step. */
public record SearchStep(Cell current, List<FrontierUpdate> frontierUpdates) {
    public SearchStep {
        Objects.requireNonNull(current, "current");
        frontierUpdates = List.copyOf(frontierUpdates);
    }

    /** Accumulated terrain cost from the start, not queue priority or move count. */
    public record FrontierUpdate(Cell cell, int pathCost) {
        public FrontierUpdate {
            Objects.requireNonNull(cell, "cell");
            if (pathCost < 0) throw new IllegalArgumentException("Path cost cannot be negative.");
        }
    }
}
