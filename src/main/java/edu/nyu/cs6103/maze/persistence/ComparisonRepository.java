package edu.nyu.cs6103.maze.persistence;

import edu.nyu.cs6103.maze.execution.ComparisonResult;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.PathValidator;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import edu.nyu.cs6103.maze.search.SearchResult;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Consumer;

/** Synchronous JDBC boundary for CLI/workers. Swing callers use HistoryService. */
public final class ComparisonRepository {
    enum SaveStage { MAP, LEFT_RUN, BEFORE_COMMIT }
    private record StoredRun(SearchResult result, String version) { }
    private final Path database;
    private final Clock clock;
    private final Consumer<SaveStage> checkpoint;

    public ComparisonRepository(Path database) throws SQLException {
        this(database, Clock.systemUTC(), stage -> { });
    }

    ComparisonRepository(Path database, Clock clock, Consumer<SaveStage> checkpoint) throws SQLException {
        this.database = Objects.requireNonNull(database, "database").toAbsolutePath().normalize();
        this.clock = Objects.requireNonNull(clock, "clock");
        this.checkpoint = Objects.requireNonNull(checkpoint, "checkpoint");
        try { Files.createDirectories(this.database.getParent()); }
        catch (IOException failure) { throw new SQLException("Cannot create database directory", failure); }
        initialize();
    }

    private Connection open() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
        try (var statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("PRAGMA busy_timeout = 5000");
        } catch (SQLException failure) {
            connection.close();
            throw failure;
        }
        return connection;
    }

    private void initialize() throws SQLException {
        try (Connection connection = open(); var statement = connection.createStatement()) {
            int version;
            try (ResultSet result = statement.executeQuery("PRAGMA user_version")) {
                result.next(); version = result.getInt(1);
            }
            if (version == 1) { return; }
            if (version != 0) { throw new SQLException("Unsupported database schema version: " + version); }
            try (var input = ComparisonRepository.class.getResourceAsStream("/db/schema.sql")) {
                if (input == null) { throw new SQLException("Missing database schema resource"); }
                String schema = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                connection.setAutoCommit(false);
                try {
                    for (String sql : schema.split(";")) {
                        if (!sql.isBlank()) { statement.execute(sql); }
                    }
                    statement.execute("PRAGMA user_version = 1");
                    connection.commit();
                } catch (SQLException failure) {
                    rollback(connection, failure);
                    throw failure;
                }
            } catch (IOException failure) { throw new SQLException("Cannot read database schema", failure); }
        }
    }

    /** Inserts an immutable history entry; identical snapshots reuse a map version. */
    public StoredComparison save(String name, ComparisonResult comparison) throws SQLException {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(comparison, "comparison");
        String label = name.strip();
        if (label.isEmpty() || label.length() > 120) {
            throw new IllegalArgumentException("Comparison name must contain 1-120 characters");
        }
        validate(comparison.snapshot(), comparison.left());
        validate(comparison.snapshot(), comparison.right());
        byte[] snapshot;
        try { snapshot = SnapshotCodec.encode(comparison.snapshot()); }
        catch (IOException failure) { throw new SQLException("Cannot encode snapshot", failure); }
        String fingerprint = fingerprint(snapshot);
        Instant savedAt = clock.instant();
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try {
                long mapId = saveMap(connection, snapshot, fingerprint, savedAt);
                checkpoint.accept(SaveStage.MAP);
                try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO comparison_sessions(map_version_id, session_token, name, started_at, saved_at)
                        VALUES (?, ?, ?, ?, ?)
                        """)) {
                    statement.setLong(1, mapId); statement.setLong(2, comparison.sessionId());
                    statement.setString(3, label); statement.setString(4, comparison.startedAt().toString());
                    statement.setString(5, savedAt.toString()); statement.executeUpdate();
                }
                long id = lastId(connection);
                saveRun(connection, id, 0, comparison.left());
                checkpoint.accept(SaveStage.LEFT_RUN);
                saveRun(connection, id, 1, comparison.right());
                StoredComparison saved = load(connection, id).orElseThrow(() -> new SQLException("Missing saved comparison"));
                checkpoint.accept(SaveStage.BEFORE_COMMIT);
                connection.commit();
                return saved;
            } catch (SQLException | RuntimeException failure) {
                rollback(connection, failure);
                throw failure;
            }
        }
    }

    private static void validate(GridSnapshot map, SearchResult result) {
        if (result.exploredCells() > map.rows() * map.columns()
                || result.path().size() > map.rows() * map.columns()) {
            throw new IllegalArgumentException("Search result exceeds the map's cell count");
        }
        if (result.outcome() == SearchOutcome.FOUND && !PathValidator.validateResult(map, result).valid()) {
            throw new IllegalArgumentException("Cannot save an invalid path or path metrics");
        }
    }

    private static long saveMap(Connection connection, byte[] snapshot, String fingerprint,
                                Instant createdAt) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO map_versions(fingerprint, encoding_version, snapshot, created_at)
                VALUES (?, ?, ?, ?) ON CONFLICT(fingerprint) DO NOTHING
                """)) {
            insert.setString(1, fingerprint); insert.setInt(2, SnapshotCodec.VERSION);
            insert.setBytes(3, snapshot); insert.setString(4, createdAt.toString()); insert.executeUpdate();
        }
        try (PreparedStatement select = connection.prepareStatement("SELECT id FROM map_versions WHERE fingerprint = ?")) {
            select.setString(1, fingerprint);
            try (ResultSet row = select.executeQuery()) {
                if (!row.next()) { throw new SQLException("Missing map version"); }
                return row.getLong(1);
            }
        }
    }

    private static void saveRun(Connection connection, long comparisonId, int side, SearchResult run) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO runs(comparison_id, side, algorithm, implementation_version, outcome,
                    path, moves, cost, explored, elapsed_nanos, error_message)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            statement.setLong(1, comparisonId); statement.setInt(2, side);
            statement.setString(3, run.algorithm().name()); statement.setString(4, run.implementationVersion());
            statement.setString(5, run.outcome().name()); statement.setBytes(6, SnapshotCodec.encodePath(run.path()));
            setOptional(statement, 7, run.pathLength()); setOptional(statement, 8, run.pathCost());
            statement.setInt(9, run.exploredCells()); statement.setLong(10, run.elapsedNanos());
            statement.setString(11, run.errorMessage()); statement.executeUpdate();
        } catch (IOException failure) { throw new SQLException("Cannot encode path", failure); }
    }

    public Optional<StoredComparison> load(long id) throws SQLException {
        if (id < 1) { throw new IllegalArgumentException("Comparison ID must be positive"); }
        try (Connection connection = open()) { return load(connection, id); }
    }

    private static Optional<StoredComparison> load(Connection connection, long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT c.*, m.snapshot, m.encoding_version FROM comparison_sessions c
                JOIN map_versions m ON m.id = c.map_version_id WHERE c.id = ?
                """)) {
            statement.setLong(1, id);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) { return Optional.empty(); }
                if (row.getInt("encoding_version") != SnapshotCodec.VERSION) {
                    throw new SQLException("Unsupported stored map version");
                }
                SnapshotCodec.Decoded decoded = SnapshotCodec.decode(row.getBytes("snapshot"));
                List<StoredRun> runs = loadRuns(connection, id);
                SearchResult left = runs.get(0).result(), right = runs.get(1).result();
                validate(decoded.snapshot(), left); validate(decoded.snapshot(), right);
                ComparisonResult comparison = new ComparisonResult(row.getLong("session_token"),
                        Instant.parse(row.getString("started_at")), decoded.snapshot(), left, right);
                return Optional.of(new StoredComparison(id, row.getLong("map_version_id"), row.getString("name"),
                        Instant.parse(row.getString("saved_at")), comparison, decoded.generatorVersion(),
                        runs.get(0).version(), runs.get(1).version()));
            }
        } catch (IOException | RuntimeException failure) {
            throw new SQLException("Invalid stored comparison " + id, failure);
        }
    }

    private static List<StoredRun> loadRuns(Connection connection, long id) throws SQLException, IOException {
        List<StoredRun> runs = new ArrayList<>(2);
        try (PreparedStatement statement = connection.prepareStatement("SELECT * FROM runs WHERE comparison_id = ? ORDER BY side")) {
            statement.setLong(1, id);
            try (ResultSet row = statement.executeQuery()) {
                while (row.next()) {
                    if (row.getInt("side") != runs.size()) { throw new SQLException("Invalid comparison sides"); }
                    SearchResult result = new SearchResult(Algorithm.valueOf(row.getString("algorithm")),
                            SearchOutcome.valueOf(row.getString("outcome")), SnapshotCodec.decodePath(row.getBytes("path")),
                            optional(row, "cost"), row.getInt("explored"), List.of(), row.getLong("elapsed_nanos"),
                            row.getString("error_message"));
                    if (!result.pathLength().equals(optional(row, "moves"))) {
                        throw new SQLException("Stored move count does not match path");
                    }
                    runs.add(new StoredRun(result, row.getString("implementation_version")));
                }
            }
        }
        if (runs.size() != 2) { throw new SQLException("A stored comparison requires exactly two runs"); }
        return runs;
    }

    /** Newest saves first, with bounded pagination. Batch rows cannot be saved through this API. */
    public List<HistoryEntry> history(int limit, int offset) throws SQLException {
        if (limit < 1 || limit > 200 || offset < 0) { throw new IllegalArgumentException("Invalid history page"); }
        try (Connection connection = open(); PreparedStatement statement = connection.prepareStatement(
                "SELECT id FROM comparison_sessions ORDER BY id DESC LIMIT ? OFFSET ?")) {
            statement.setInt(1, limit); statement.setInt(2, offset);
            List<Long> ids = new ArrayList<>();
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) { ids.add(rows.getLong(1)); }
            }
            List<HistoryEntry> history = new ArrayList<>();
            for (long id : ids) { history.add(HistoryEntry.from(load(connection, id).orElseThrow())); }
            return List.copyOf(history);
        }
    }

    private static void setOptional(PreparedStatement statement, int index, OptionalInt value) throws SQLException {
        if (value.isPresent()) { statement.setInt(index, value.getAsInt()); }
        else { statement.setNull(index, Types.INTEGER); }
    }

    private static OptionalInt optional(ResultSet row, String column) throws SQLException {
        int value = row.getInt(column);
        return row.wasNull() ? OptionalInt.empty() : OptionalInt.of(value);
    }

    private static long lastId(Connection connection) throws SQLException {
        try (var statement = connection.createStatement(); ResultSet row = statement.executeQuery("SELECT last_insert_rowid()")) {
            row.next(); return row.getLong(1);
        }
    }

    private static String fingerprint(byte[] data) throws SQLException {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)); }
        catch (NoSuchAlgorithmException failure) { throw new SQLException("SHA-256 unavailable", failure); }
    }

    private static void rollback(Connection connection, Throwable original) {
        try { connection.rollback(); }
        catch (SQLException rollbackFailure) { original.addSuppressed(rollbackFailure); }
    }
}
