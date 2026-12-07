package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.Cell;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;

public record SearchResult(Outcome outcome, List<Cell> path, OptionalInt pathCost,
                           int exploredCells, List<SearchStep> steps) {
    public enum Outcome { FOUND, NO_PATH, CANCELLED, ERROR }

    public SearchResult {
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(pathCost, "pathCost");
        path = List.copyOf(path);
        steps = List.copyOf(steps);
        if (exploredCells < 0 || (pathCost.isPresent() && pathCost.getAsInt() < 0)) {
            throw new IllegalArgumentException("Metrics cannot be negative.");
        }
        if (outcome == Outcome.FOUND) {
            if (path.isEmpty() || pathCost.isEmpty()) {
                throw new IllegalArgumentException("A found result requires a path and cost.");
            }
        } else if (!path.isEmpty() || pathCost.isPresent()) {
            throw new IllegalArgumentException("Unsuccessful results have no path or path cost.");
        }
    }

    public OptionalInt pathLength() {
        return path.isEmpty() ? OptionalInt.empty() : OptionalInt.of(path.size() - 1);
    }
}
