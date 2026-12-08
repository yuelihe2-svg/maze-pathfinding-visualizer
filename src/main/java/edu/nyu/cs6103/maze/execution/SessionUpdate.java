package edu.nyu.cs6103.maze.execution;

import edu.nyu.cs6103.maze.model.GridSnapshot;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import edu.nyu.cs6103.maze.search.SearchResult;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Immutable progress; an empty result means queued/running, never a successful zero-cost run. */
public record SessionUpdate(long sessionId, Mode mode, Instant startedAt,
                            List<Run> runs, boolean cancelled) {
    public enum Mode { SINGLE, COMPARISON, BATCH }

    public record Run(String mapId, GridSnapshot snapshot, Algorithm algorithm, Optional<SearchResult> result) {
        public Run {
            Objects.requireNonNull(mapId, "mapId");
            Objects.requireNonNull(snapshot, "snapshot");
            Objects.requireNonNull(algorithm, "algorithm");
            Objects.requireNonNull(result, "result");
        }
    }

    public SessionUpdate { runs = List.copyOf(runs); }

    public boolean finished() { return runs.stream().allMatch(run -> run.result().isPresent()); }

    /** Completed rows retained on cancellation, including operational errors but excluding cancellations. */
    public long completedCount() {
        return runs.stream().filter(run -> run.result().isPresent()
                && run.result().orElseThrow().outcome() != SearchOutcome.CANCELLED).count();
    }

    public ComparisonResult comparison() {
        if (mode != Mode.COMPARISON || !finished()) {
            throw new IllegalStateException("Only a finished two-algorithm comparison can be saved");
        }
        return new ComparisonResult(sessionId, startedAt, runs.get(0).snapshot(),
                runs.get(0).result().orElseThrow(), runs.get(1).result().orElseThrow());
    }
}
