package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.Cell;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;

/** Immutable outcome. Elapsed time is excluded from deterministic comparisons. */
public record SearchResult(Algorithm algorithm, SearchOutcome outcome, List<Cell> path,
                           OptionalInt pathCost, int exploredCells, List<SearchStep> steps,
                           long elapsedNanos, String errorMessage) {
    public SearchResult {
        Objects.requireNonNull(algorithm, "algorithm");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(pathCost, "pathCost");
        path = List.copyOf(path);
        steps = List.copyOf(steps);
        if (exploredCells < 0 || elapsedNanos < 0) {
            throw new IllegalArgumentException("Counts and elapsed time must be nonnegative");
        }
        if (outcome == SearchOutcome.FOUND) {
            if (path.isEmpty() || pathCost.isEmpty() || pathCost.getAsInt() < 0 || exploredCells < 1) {
                throw new IllegalArgumentException("Found results require a path, cost, and explored cell");
            }
        } else if (!path.isEmpty() || pathCost.isPresent()) {
            throw new IllegalArgumentException("Non-successful results cannot have path metrics");
        }
        if (!steps.isEmpty() && steps.size() != exploredCells) {
            throw new IllegalArgumentException("A trace must have one step per explored cell");
        }
        if (outcome == SearchOutcome.ERROR ? errorMessage == null || errorMessage.isBlank() : errorMessage != null) {
            throw new IllegalArgumentException("Only error outcomes require an error message");
        }
    }

    public OptionalInt pathLength() {
        return outcome == SearchOutcome.FOUND ? OptionalInt.of(path.size() - 1) : OptionalInt.empty();
    }

    public String implementationVersion() { return Algorithm.IMPLEMENTATION_VERSION; }

    /** Worker adapters can translate operational failures without claiming no path. */
    public static SearchResult error(Algorithm algorithm, String message) {
        return new SearchResult(algorithm, SearchOutcome.ERROR, List.of(), OptionalInt.empty(),
                0, List.of(), 0, Objects.requireNonNull(message, "message"));
    }
}
