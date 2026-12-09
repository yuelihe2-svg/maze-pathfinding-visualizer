import edu.nyu.cs6103.maze.execution.BatchPlan;
import edu.nyu.cs6103.maze.execution.BatchReport;
import edu.nyu.cs6103.maze.execution.ExperimentService;
import edu.nyu.cs6103.maze.execution.SessionUpdate;
import edu.nyu.cs6103.maze.search.PathValidator;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Run with JDK 21+: java -cp target/maze-visualizer.jar examples/BatchExperiment.java OUTPUT_DIR */
public class BatchExperiment {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) { throw new IllegalArgumentException("Supply an output directory for the two CSV files."); }
        var plan = BatchPlan.parse("11,31,51", "2026,2027,2028", "0,0.25", BatchPlan.Terrain.BOTH);
        var maps = plan.generate(() -> false); var finished = new CompletableFuture<SessionUpdate>();
        try (var service = new ExperimentService(Runnable::run)) {
            service.startBatch(maps, update -> { if (update.finished()) { finished.complete(update); } });
            var update = finished.get(30, TimeUnit.SECONDS);
            if (update.runs().size() != 144 || update.completedCount() != 144) { throw new IllegalStateException("Incomplete batch"); }
            for (var row : update.runs()) {
                var result = row.result().orElseThrow();
                if (result.outcome() != SearchOutcome.FOUND || !result.steps().isEmpty()
                        || !PathValidator.validateResult(row.snapshot(), result).valid()) { throw new IllegalStateException("Invalid generated-map result"); }
            }
            // The run order is BFS, DFS, Dijkstra, A* for each immutable snapshot.
            for (int index = 0; index < update.runs().size(); index += 4) {
                if (!update.runs().get(index + 2).result().orElseThrow().pathCost()
                        .equals(update.runs().get(index + 3).result().orElseThrow().pathCost())) {
                    throw new IllegalStateException("Weighted algorithms disagree on path cost");
                }
            }
            Path output = Files.createDirectories(Path.of(args[0]));
            BatchReport.writeCsv(output.resolve("batch-runs.csv"), update, false);
            BatchReport.writeCsv(output.resolve("batch-summary.csv"), update, true);
            System.out.println("Configured batch passed: 36 maps, 144 searches, " + BatchReport.summarize(update).size() + " condition/algorithm summaries.");
            System.out.println("Seeds: 2026,2027,2028; sizes: 11,31,51; passages: 0,0.25; terrain: uniform and weighted.");
            System.out.println("Every route independently validated. CSV files: " + output.toAbsolutePath());
            System.out.println("Generated mazes are connected; found rate is not a difficulty ranking. Timing is descriptive and excludes generation/playback/storage.");
        }
    }
}
