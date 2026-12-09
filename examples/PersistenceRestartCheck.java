import edu.nyu.cs6103.maze.persistence.HistoryService;
import edu.nyu.cs6103.maze.persistence.StoredComparison;
import edu.nyu.cs6103.maze.model.SampleMaps;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Launches the packaged application in separate JVMs against one temporary database. */
public class PersistenceRestartCheck {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) { throw new IllegalArgumentException("Expected the packaged JAR path"); }
        Path jar = Path.of(args[0]).toAbsolutePath();
        Path directory = Files.createTempDirectory("maze-restart-");
        Path database = directory.resolve("history.db");
        try {
            launch(jar, database);
            List<StoredComparison> before = read(database);
            require(before.size() == 2, "First process must save two comparisons");
            for (StoredComparison saved : before) {
                require(saved.comparison().snapshot().equals(SampleMaps.weightedDetour()), "Exact weighted snapshot");
                require(saved.comparison().left().pathCost().orElseThrow() == 16, "Stored BFS cost");
                require(saved.comparison().right().pathCost().orElseThrow() == 6, "Stored A* cost");
            }
            launch(jar, database);
            List<StoredComparison> after = read(database);
            require(after.size() == 4, "Second process must append two comparisons");
            require(after.subList(0, 2).equals(before), "Restart must preserve all old values, including timing and versions");
            require(after.stream().map(StoredComparison::mapVersionId).distinct().count() == 1,
                    "Identical maps must reuse their saved version across processes");
            System.out.println("Process restart check passed: 2 JVM launches, 4 saved comparisons, 1 map version; old records unchanged.");
        } finally {
            try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) { Files.deleteIfExists(path); }
            }
        }
    }

    private static void launch(Path jar, Path database) throws Exception {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Process process = new ProcessBuilder(java, "-Djava.awt.headless=true", "-jar", jar.toString(),
                "--experiments-demo", database.toString()).inheritIO().start();
        if (!process.waitFor(30, TimeUnit.SECONDS)) {
            process.destroyForcibly().waitFor();
            throw new IllegalStateException("Packaged application did not exit within 30 seconds");
        }
        require(process.exitValue() == 0, "Packaged application failed with exit " + process.exitValue());
    }

    private static List<StoredComparison> read(Path database) throws Exception {
        try (var history = new HistoryService(database)) {
            var entries = history.history(10, 0).get(5, TimeUnit.SECONDS);
            var comparisons = new ArrayList<StoredComparison>();
            for (var entry : entries) {
                comparisons.add(history.load(entry.id()).get(5, TimeUnit.SECONDS).orElseThrow());
            }
            comparisons.sort(Comparator.comparingLong(StoredComparison::id));
            return List.copyOf(comparisons);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) { throw new IllegalStateException(message); }
    }
}
