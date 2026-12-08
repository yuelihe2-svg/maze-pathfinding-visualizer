package edu.nyu.cs6103.maze.demo;

import edu.nyu.cs6103.maze.execution.ComparisonResult;
import edu.nyu.cs6103.maze.execution.ExperimentService;
import edu.nyu.cs6103.maze.execution.SessionUpdate;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import edu.nyu.cs6103.maze.model.SampleMaps;
import edu.nyu.cs6103.maze.persistence.HistoryService;
import edu.nyu.cs6103.maze.persistence.StoredComparison;
import edu.nyu.cs6103.maze.search.Algorithm;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Packaged E4/E5 example: compare, save, reopen, restore, rerun, then run a preset batch. */
public final class ExperimentDemo {
    private ExperimentDemo() { }

    public static void run(Path database) throws Exception {
        StoredComparison saved;
        try (var execution = new ExperimentService(Runnable::run); var history = new HistoryService(database)) {
            ComparisonResult comparison = compare(execution, SampleMaps.weightedDetour());
            require(comparison.left().pathCost().orElseThrow() == 16, "Expected BFS cost 16");
            require(comparison.right().pathCost().orElseThrow() == 6, "Expected A* cost 6");
            saved = history.save("Weighted BFS vs A*", comparison).get(10, TimeUnit.SECONDS);
            System.out.printf("Saved comparison %d, map version %d: BFS cost 16, A* cost 6%n", saved.id(), saved.mapVersionId());
        }
        try (var execution = new ExperimentService(Runnable::run); var history = new HistoryService(database)) {
            StoredComparison restored = history.load(saved.id()).get(10, TimeUnit.SECONDS).orElseThrow();
            require(saved.equals(restored), "Restart must restore the exact saved data");
            require(restored.comparison().left().steps().isEmpty(), "History must not pretend to contain replay traces");
            StoredComparison rerun = history.save("Rerun of " + saved.id(),
                    compare(execution, restored.comparison().snapshot())).get(10, TimeUnit.SECONDS);
            require(rerun.id() != saved.id(), "A rerun must create a new comparison");
            require(rerun.mapVersionId() == saved.mapVersionId(), "The same snapshot should reuse its map version");
            require(saved.equals(history.load(saved.id()).get(10, TimeUnit.SECONDS).orElseThrow()), "Old history changed");
            var batch = new CompletableFuture<SessionUpdate>();
            execution.startPresetBatch(update -> { if (update.finished()) { batch.complete(update); } });
            SessionUpdate complete = batch.get(10, TimeUnit.SECONDS);
            require(complete.completedCount() == 12, "Expected one result per algorithm/preset");
            require(complete.runs().stream().allMatch(row -> row.result().orElseThrow().steps().isEmpty()),
                    "Preset batches must not retain traces");
            require(history.history(1, 0).get(10, TimeUnit.SECONDS).getFirst().id() == rerun.id(),
                    "Batch runs must not appear in saved comparison history");
            System.out.printf("Restored %d; rerun saved as %d; batch completed %d rows.%n", saved.id(), rerun.id(), complete.completedCount());
        }
        System.out.println("All E4/E5 experiment checks passed. Database: " + database.toAbsolutePath());
    }

    private static ComparisonResult compare(ExperimentService execution, GridSnapshot snapshot) throws Exception {
        var result = new CompletableFuture<ComparisonResult>();
        execution.startComparison(snapshot, Algorithm.BFS, Algorithm.ASTAR,
                update -> { if (update.finished()) { result.complete(update.comparison()); } });
        return result.get(10, TimeUnit.SECONDS);
    }

    private static void require(boolean condition, String message) {
        if (!condition) { throw new IllegalStateException(message); }
    }
}
