package edu.nyu.cs6103.maze.persistence;

import static org.junit.jupiter.api.Assertions.*;

import edu.nyu.cs6103.maze.execution.ComparisonResult;
import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GenerationSettings;
import edu.nyu.cs6103.maze.model.GridModel;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import edu.nyu.cs6103.maze.model.MazeGenerator;
import edu.nyu.cs6103.maze.model.SampleMaps;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import edu.nyu.cs6103.maze.search.SearchResult;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class ComparisonRepositoryTest {
    @TempDir Path directory;
    private final Instant timestamp = Instant.parse("2026-12-08T12:34:56.123456789Z");

    @Test void restartRestoresExactSnapshotMetricsVersionsAndNewRerunKeepsHistory() throws Exception {
        Path file = directory.resolve("nested/experiments.db");
        GridSnapshot map = new MazeGenerator().generate(new GenerationSettings(11, 13, Long.MIN_VALUE + 7, 0.2, true));
        ComparisonResult original = compare(1, map);
        var repository = new ComparisonRepository(file, Clock.fixed(timestamp, ZoneOffset.UTC), stage -> { });
        StoredComparison saved = repository.save("Team's weighted map", original);
        StoredComparison loaded = new ComparisonRepository(file).load(saved.id()).orElseThrow();

        assertEquals(saved, loaded);
        assertEquals(map, loaded.comparison().snapshot());
        assertEquals(timestamp, loaded.savedAt());
        assertEquals(GenerationSettings.IMPLEMENTATION_VERSION, loaded.generatorVersion());
        assertEquals(original.left().implementationVersion(), loaded.leftAlgorithmVersion());
        assertEquals(original.right().implementationVersion(), loaded.rightAlgorithmVersion());
        assertEquals(original.left().path(), loaded.comparison().left().path());
        assertEquals(original.left().elapsedNanos(), loaded.comparison().left().elapsedNanos());
        assertEquals(original.left().exploredCells(), loaded.comparison().left().exploredCells());
        assertTrue(loaded.comparison().left().steps().isEmpty());
        assertTrue(loaded.comparison().right().steps().isEmpty());

        StoredComparison rerun = repository.save("rerun", compare(2, loaded.comparison().snapshot()));
        assertNotEquals(saved.id(), rerun.id());
        assertEquals(saved.mapVersionId(), rerun.mapVersionId());
        assertEquals(saved, repository.load(saved.id()).orElseThrow());
        var history = repository.history(1, 0);
        assertEquals(rerun.id(), history.getFirst().id());
        assertEquals(rerun.comparison().left().pathCost(), history.getFirst().left().cost());
        assertEquals(saved.id(), repository.history(1, 1).getFirst().id());
        assertTrue(repository.history(1, 2).isEmpty());
        assertTrue(repository.load(99999).isEmpty());
    }

    @Test void editedMapsKeepHiddenTerrainAndGetSeparateVersions() throws Exception {
        var repository = new ComparisonRepository(directory.resolve("history.db"));
        var editor = new GridModel(5, 5);
        Cell hidden = new Cell(2, 2);
        editor.setTerrainCost(hidden, 5); editor.setWall(hidden, true);
        StoredComparison first = repository.save("edited", compare(1, editor.snapshot()));
        editor.setTerrainCost(new Cell(1, 1), 3);
        StoredComparison second = repository.save("later edit", compare(2, editor.snapshot()));
        assertNotEquals(first.mapVersionId(), second.mapVersionId());
        GridSnapshot restored = repository.load(first.id()).orElseThrow().comparison().snapshot();
        assertTrue(restored.isWall(hidden));
        assertEquals(5, restored.terrainCost(hidden));
        assertEquals(1, restored.terrainCost(new Cell(1, 1)));
        assertTrue(restored.generationSettings().isEmpty());
    }

    @ParameterizedTest @EnumSource(SearchOutcome.class)
    void allOutcomesRoundTripWithoutInventingZeroMetrics(SearchOutcome outcome) throws Exception {
        Path file = directory.resolve("outcomes.db");
        var repository = new ComparisonRepository(file);
        GridSnapshot map = outcome == SearchOutcome.NO_PATH ? SampleMaps.unreachable() : new GridModel(1, 1).snapshot();
        SearchResult left = result(Algorithm.BFS, map, outcome), right = result(Algorithm.ASTAR, map, outcome);
        StoredComparison saved = repository.save("outcome", new ComparisonResult(1, timestamp, map, left, right));
        var loaded = new ComparisonRepository(file).load(saved.id()).orElseThrow().comparison();
        assertEquals(outcome, loaded.left().outcome());
        assertEquals(left.pathCost(), loaded.left().pathCost());
        assertEquals(left.errorMessage(), loaded.left().errorMessage());
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + file);
             var query = connection.createStatement();
             var row = query.executeQuery("SELECT moves, cost FROM runs WHERE side = 0")) {
            assertTrue(row.next());
            if (outcome == SearchOutcome.FOUND) {
                assertEquals(0, row.getInt("moves")); assertFalse(row.wasNull());
                assertEquals(0, row.getInt("cost")); assertFalse(row.wasNull());
            } else {
                assertNull(row.getObject("moves")); assertNull(row.getObject("cost"));
            }
        }
    }

    @ParameterizedTest @EnumSource(ComparisonRepository.SaveStage.class)
    void failureAtEverySaveStageRollsBackMapSessionAndBothRuns(ComparisonRepository.SaveStage stage) throws Exception {
        Path file = directory.resolve("rollback.db");
        var normal = new ComparisonRepository(file);
        StoredComparison old = normal.save("previous", compare(1, SampleMaps.weightedDetour()));
        var failing = new ComparisonRepository(file, Clock.systemUTC(), reached -> {
            if (reached == stage) { throw new IllegalStateException("injected failure"); }
        });
        assertThrows(IllegalStateException.class, () -> failing.save("failed", compare(2, new GridModel(7, 7).snapshot())));
        assertEquals(old, new ComparisonRepository(file).load(old.id()).orElseThrow());
        assertCounts(file, 1, 1, 2);
    }

    @Test void sqlFailureDuringSecondRunRollsBackAndForeignKeysAreEnabledForSaves() throws Exception {
        Path file = directory.resolve("sql-failure.db");
        var repository = new ComparisonRepository(file);
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + file); var sql = connection.createStatement()) {
            sql.execute("""
                    CREATE TRIGGER require_foreign_keys BEFORE INSERT ON comparison_sessions
                    WHEN (SELECT foreign_keys FROM pragma_foreign_keys) = 0
                    BEGIN SELECT RAISE(ABORT, 'foreign keys disabled'); END
                    """);
        }
        repository.save("previous", compare(1, SampleMaps.weightedDetour()));
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + file); var sql = connection.createStatement()) {
            sql.execute("""
                    CREATE TRIGGER fail_right_run BEFORE INSERT ON runs WHEN NEW.side = 1
                    BEGIN SELECT RAISE(ABORT, 'injected SQL failure'); END
                    """);
        }
        assertThrows(SQLException.class, () -> repository.save("failed", compare(2, new GridModel(4, 4).snapshot())));
        assertCounts(file, 1, 1, 2);
    }

    @Test void historicalAlgorithmVersionsAreNotRelabelledAsCurrent() throws Exception {
        Path file = directory.resolve("versions.db");
        var repository = new ComparisonRepository(file);
        StoredComparison saved = repository.save("old", compare(1, SampleMaps.weightedDetour()));
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + file); var sql = connection.createStatement()) {
            sql.executeUpdate("UPDATE runs SET implementation_version = 'legacy-version' WHERE side = 0");
        }
        assertEquals("legacy-version", repository.load(saved.id()).orElseThrow().leftAlgorithmVersion());
        assertEquals("legacy-version", repository.history(10, 0).getFirst().left().implementationVersion());
    }

    @Test void invalidFoundPathIsRejectedWithoutSavingAnything() throws Exception {
        Path file = directory.resolve("invalid.db");
        var repository = new ComparisonRepository(file);
        GridSnapshot map = SampleMaps.weightedDetour();
        SearchResult valid = Algorithm.BFS.search(map);
        SearchResult wrongCost = new SearchResult(Algorithm.BFS, SearchOutcome.FOUND, valid.path(),
                OptionalInt.of(999), valid.exploredCells(), List.of(), 1, null);
        assertThrows(IllegalArgumentException.class, () -> repository.save("bad", new ComparisonResult(
                1, timestamp, map, wrongCost, Algorithm.ASTAR.search(map))));
        assertCounts(file, 0, 0, 0);
    }

    @Test void unknownSchemaVersionIsNotOverwritten() throws Exception {
        Path file = directory.resolve("future.db");
        new ComparisonRepository(file);
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + file); var sql = connection.createStatement()) {
            sql.execute("PRAGMA user_version = 99");
        }
        assertThrows(SQLException.class, () -> new ComparisonRepository(file));
    }

    private ComparisonResult compare(long sessionId, GridSnapshot map) {
        return new ComparisonResult(sessionId, timestamp, map, Algorithm.BFS.search(map), Algorithm.ASTAR.search(map));
    }

    private static SearchResult result(Algorithm algorithm, GridSnapshot map, SearchOutcome outcome) {
        return switch (outcome) {
            case FOUND, NO_PATH -> algorithm.search(map);
            case CANCELLED -> new SearchResult(algorithm, outcome, List.of(), OptionalInt.empty(), 0, List.of(), 0, null);
            case ERROR -> SearchResult.error(algorithm, "Failed: team's controlled error");
        };
    }

    private static void assertCounts(Path file, int maps, int comparisons, int runs) throws SQLException {
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + file); var sql = connection.createStatement()) {
            int index = 0;
            int[] expected = {maps, comparisons, runs};
            for (String table : List.of("map_versions", "comparison_sessions", "runs")) {
                try (var row = sql.executeQuery("SELECT count(*) FROM " + table)) {
                    assertTrue(row.next()); assertEquals(expected[index++], row.getInt(1), table);
                }
            }
        }
    }
}
