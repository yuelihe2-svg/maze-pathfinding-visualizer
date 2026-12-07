package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.Cell;
import java.util.List;
import java.util.Objects;

/** One processed cell: remove it from frontier, then apply additions and updates. */
public record SearchStep(int sequence, Cell processed, List<Cell> frontierAdded,
                         List<DistanceUpdate> distanceUpdates) {
    public SearchStep {
        if (sequence < 0) { throw new IllegalArgumentException("Sequence must be nonnegative"); }
        Objects.requireNonNull(processed, "processed");
        frontierAdded = List.copyOf(frontierAdded);
        distanceUpdates = List.copyOf(distanceUpdates);
    }
}
