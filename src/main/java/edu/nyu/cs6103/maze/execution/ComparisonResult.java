package edu.nyu.cs6103.maze.execution;

import edu.nyu.cs6103.maze.model.GridSnapshot;
import edu.nyu.cs6103.maze.search.SearchResult;
import java.time.Instant;
import java.util.Objects;

/** One interactive comparison, including completed, unreachable, cancelled, or failed runs. */
public record ComparisonResult(long sessionId, Instant startedAt, GridSnapshot snapshot,
                               SearchResult left, SearchResult right) {
    public ComparisonResult {
        if (sessionId < 1) { throw new IllegalArgumentException("Session ID must be positive"); }
        Objects.requireNonNull(startedAt, "startedAt");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(left, "left");
        Objects.requireNonNull(right, "right");
        if (left.algorithm() == right.algorithm()) {
            throw new IllegalArgumentException("Choose two distinct algorithms");
        }
    }
}
