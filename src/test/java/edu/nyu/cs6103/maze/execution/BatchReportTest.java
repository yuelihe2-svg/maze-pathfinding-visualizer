package edu.nyu.cs6103.maze.execution;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GenerationSettings;
import edu.nyu.cs6103.maze.model.MazeGenerator;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import edu.nyu.cs6103.maze.search.SearchResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class BatchReportTest {
    @TempDir Path directory;
    private static SessionUpdate.Run run(long seed, SearchResult result) {
        return new SessionUpdate.Run("generated-" + seed, new MazeGenerator().generate(new GenerationSettings(3, 3, seed, 0.25, true)), Algorithm.BFS, Optional.ofNullable(result));
    }
    private static SearchResult success(int moves, int cost, int explored, long nanos) {
        var path = List.of(new Cell(0, 0), new Cell(0, 1), new Cell(0, 2), new Cell(1, 2), new Cell(2, 2));
        return new SearchResult(Algorithm.BFS, SearchOutcome.FOUND, path.subList(0, moves + 1), OptionalInt.of(cost), explored, List.of(), nanos, null);
    }
    private static SearchResult absent(SearchOutcome outcome, int explored, long nanos) {
        return new SearchResult(Algorithm.BFS, outcome, List.of(), OptionalInt.empty(), explored, List.of(), nanos, null);
    }
    private static SessionUpdate mixed() {
        return new SessionUpdate(17, SessionUpdate.Mode.BATCH, Instant.parse("2026-12-10T00:00:00Z"), List.of(
                run(10, success(2, 6, 3, 10_000_000)), run(11, success(4, 10, 5, 20_000_000)),
                run(12, absent(SearchOutcome.NO_PATH, 7, 30_000_000)), run(13, absent(SearchOutcome.CANCELLED, 99, 999_000_000)),
                run(14, SearchResult.error(Algorithm.BFS, "CSV, \"quoted\"\nsecond line: café")), run(15, null)), true);
    }

    @Test void statisticsUseExplicitDenominatorsAndDoNotAverageMissingMetricsAsZero() {
        var summary = BatchReport.summarize(mixed()).getFirst();
        assertEquals(2, summary.found()); assertEquals(1, summary.noPath()); assertEquals(1, summary.cancelled());
        assertEquals(1, summary.errors()); assertEquals(1, summary.pending()); assertEquals(100.0 * 2 / 3, summary.successPercent(), 1e-9);
        assertEquals(3.0, summary.meanMoves()); assertEquals(8.0, summary.meanCost());
        assertEquals(5.0, summary.meanExplored()); assertEquals(20.0, summary.meanMillis());
        assertEquals(List.of(10L, 11L, 12L, 13L, 14L, 15L), summary.seeds());
    }

    @Test void conditionsAndAlgorithmsRemainSeparateAndAllCancelledHasNoAverages() {
        var samples = BatchPlan.parse("3,5", "1,2", "0,0.5", BatchPlan.Terrain.BOTH).generate(() -> false);
        var rows = new java.util.ArrayList<SessionUpdate.Run>();
        for (var sample : samples) {
            for (var algorithm : Algorithm.values()) { rows.add(new SessionUpdate.Run(sample.id(), sample.snapshot(), algorithm, Optional.empty())); }
        }
        var summaries = BatchReport.summarize(new SessionUpdate(1, SessionUpdate.Mode.BATCH, Instant.now(), rows, false));
        assertEquals(32, summaries.size()); assertTrue(summaries.stream().allMatch(value -> value.pending() == 2 && value.successPercent() == null && value.meanCost() == null));
        var cancelled = new SessionUpdate(2, SessionUpdate.Mode.BATCH, Instant.now(), List.of(run(0, absent(SearchOutcome.CANCELLED, 0, 0))), true);
        assertNull(BatchReport.summarize(cancelled).getFirst().meanExplored());
    }

    @Test void csvPreservesExactLongSeedsVersionsOutcomesAndEscapedText() throws Exception {
        Path output = directory.resolve("runs.csv");
        var rows = new java.util.ArrayList<>(mixed().runs()); rows.add(run(Long.MIN_VALUE, success(0, 0, 1, 0)));
        var update = new SessionUpdate(17, SessionUpdate.Mode.BATCH, mixed().startedAt(), rows, true);
        Files.writeString(output, "old export"); BatchReport.writeCsv(output, update, false);
        String csv = Files.readString(output);
        assertTrue(csv.startsWith("\"session_id\",\"started_at\"")); assertTrue(csv.contains("\"-9223372036854775808\""));
        assertTrue(csv.contains("\"generator_version\"")); assertTrue(csv.contains("\"algorithm_version\""));
        assertTrue(csv.contains("\"CSV, \"\"quoted\"\"\nsecond line: café\""));
        assertTrue(csv.contains("\"CANCELLED\",,,\"99\"")); assertTrue(csv.contains("\"PENDING\",,,,,"));
        BatchReport.writeCsv(directory.resolve("summary.csv"), update, true);
        String summary = Files.readString(directory.resolve("summary.csv"));
        assertTrue(summary.contains("\"planned_seeds\"")); assertTrue(summary.contains("10,11,12,13,14,15,-9223372036854775808"));
        assertTrue(summary.contains("\"found_percent_of_valid\""));
    }

    @Test void failedExportPreservesExistingDestinationAndCleansTemporaryFile() throws Exception {
        Path destination = Files.createDirectory(directory.resolve("folder.csv")); Files.writeString(destination.resolve("keep.txt"), "keep");
        assertThrows(java.io.IOException.class, () -> BatchReport.writeCsv(destination, mixed(), false));
        assertEquals("keep", Files.readString(destination.resolve("keep.txt")));
        try (var files = Files.list(directory)) { assertEquals(List.of(destination), files.toList()); }
        var notBatch = new SessionUpdate(1, SessionUpdate.Mode.SINGLE, Instant.now(), List.of(), false);
        assertThrows(IllegalArgumentException.class, () -> BatchReport.summarize(notBatch));
    }
}
