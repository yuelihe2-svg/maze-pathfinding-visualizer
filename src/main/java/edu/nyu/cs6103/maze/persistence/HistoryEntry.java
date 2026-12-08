package edu.nyu.cs6103.maze.persistence;

import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import edu.nyu.cs6103.maze.search.SearchResult;
import java.time.Instant;
import java.util.OptionalInt;

/** Summary for a history table. No replay steps or paths are retained here. */
public record HistoryEntry(long id, long mapVersionId, String name, Instant startedAt,
                           Instant savedAt, RunSummary left, RunSummary right) {
    public record RunSummary(Algorithm algorithm, String implementationVersion, SearchOutcome outcome,
                             OptionalInt moves, OptionalInt cost, int exploredCells, long elapsedNanos) {
        static RunSummary from(SearchResult result, String version) {
            return new RunSummary(result.algorithm(), version, result.outcome(), result.pathLength(),
                    result.pathCost(), result.exploredCells(), result.elapsedNanos());
        }
    }

    static HistoryEntry from(StoredComparison saved) {
        return new HistoryEntry(saved.id(), saved.mapVersionId(), saved.name(), saved.comparison().startedAt(),
                saved.savedAt(), RunSummary.from(saved.comparison().left(), saved.leftAlgorithmVersion()),
                RunSummary.from(saved.comparison().right(), saved.rightAlgorithmVersion()));
    }
}
