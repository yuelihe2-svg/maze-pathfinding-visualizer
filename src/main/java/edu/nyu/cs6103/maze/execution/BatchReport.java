package edu.nyu.cs6103.maze.execution;

import edu.nyu.cs6103.maze.model.GenerationSettings;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;

/** Descriptive statistics across seeds, grouped by identical experimental conditions. */
public final class BatchReport {
    private BatchReport() { }
    public record Condition(String scenario, int rows, int columns, String terrain, Double passages, Algorithm algorithm) { }
    public record Summary(Condition condition, List<Long> seeds, int found, int noPath, int cancelled, int errors, int pending,
                          Double successPercent, Double meanMoves, Double meanCost, Double meanExplored, Double meanMillis) { }

    private static final class Totals {
        int found, noPath, cancelled, errors, pending;
        double moves, cost, explored, nanos;
        final java.util.Set<Long> seeds = new java.util.LinkedHashSet<>();
        void add(SessionUpdate.Run row) {
            row.snapshot().generationSettings().ifPresent(settings -> seeds.add(settings.seed()));
            if (row.result().isEmpty()) { pending++; return; }
            var result = row.result().orElseThrow();
            switch (result.outcome()) {
                case FOUND -> { found++; moves += result.pathLength().orElseThrow(); cost += result.pathCost().orElseThrow(); }
                case NO_PATH -> noPath++;
                case CANCELLED -> cancelled++;
                case ERROR -> errors++;
            }
            if (result.outcome() == SearchOutcome.FOUND || result.outcome() == SearchOutcome.NO_PATH) {
                explored += result.exploredCells(); nanos += result.elapsedNanos();
            }
        }
        Summary result(Condition condition) {
            int valid = found + noPath;
            return new Summary(condition, List.copyOf(seeds), found, noPath, cancelled, errors, pending,
                    average(100.0 * found, valid), average(moves, found), average(cost, found),
                    average(explored, valid), average(nanos / 1_000_000.0, valid));
        }
    }
    private static Double average(double sum, int count) { return count == 0 ? null : sum / count; }
    public static List<Summary> summarize(SessionUpdate update) {
        requireBatch(update);
        var groups = new LinkedHashMap<Condition, Totals>();
        for (var row : update.runs()) {
            var map = row.snapshot(); var settings = map.generationSettings();
            var condition = new Condition(settings.isPresent() ? "generated" : row.mapId(), map.rows(), map.columns(),
                    settings.map(value -> value.weightedTerrain() ? "Weighted" : "Uniform").orElse("Preset"),
                    settings.map(GenerationSettings::extraPassageProbability).orElse(null), row.algorithm());
            groups.computeIfAbsent(condition, ignored -> new Totals()).add(row);
        }
        return groups.entrySet().stream().map(entry -> entry.getValue().result(entry.getKey())).toList();
    }

    /** Capture the immutable update before dispatching this file operation off the EDT. */
    public static void writeCsv(Path destination, SessionUpdate update, boolean summary) throws IOException {
        requireBatch(update);
        Path target = destination.toAbsolutePath();
        Path temporary = Files.createTempFile(target.getParent(), ".maze-export-", ".tmp");
        try {
            try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                if (summary) { writeSummary(writer, update); } else { writeRuns(writer, update); }
            }
            try { Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException unsupported) { Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temporary); }
    }
    private static void requireBatch(SessionUpdate update) {
        if (update.mode() != SessionUpdate.Mode.BATCH) { throw new IllegalArgumentException("Expected a batch result."); }
    }
    private static void writeRuns(Writer writer, SessionUpdate update) throws IOException {
        row(writer, "session_id", "started_at", "map_id", "rows", "columns", "seed", "extra_passages", "terrain", "generator_version",
                "algorithm", "algorithm_version", "outcome", "moves", "cost", "explored", "elapsed_nanos", "error");
        for (var run : update.runs()) {
            var map = run.snapshot(); var settings = map.generationSettings().orElse(null); var result = run.result().orElse(null);
            row(writer, update.sessionId(), update.startedAt(), run.mapId(), map.rows(), map.columns(),
                    settings == null ? null : settings.seed(), settings == null ? null : settings.extraPassageProbability(),
                    settings == null ? "Preset" : settings.weightedTerrain() ? "Weighted" : "Uniform",
                    settings == null ? null : GenerationSettings.IMPLEMENTATION_VERSION, run.algorithm(), Algorithm.IMPLEMENTATION_VERSION,
                    result == null ? "PENDING" : result.outcome(),
                    result == null || result.pathLength().isEmpty() ? null : result.pathLength().getAsInt(),
                    result == null || result.pathCost().isEmpty() ? null : result.pathCost().getAsInt(),
                    result == null ? null : result.exploredCells(), result == null ? null : result.elapsedNanos(),
                    result == null ? null : result.errorMessage());
        }
    }
    private static void writeSummary(Writer writer, SessionUpdate update) throws IOException {
        row(writer, "session_id", "started_at", "scenario", "rows", "columns", "terrain", "extra_passages", "planned_seeds", "algorithm",
                "generator_version", "algorithm_version",
                "found", "no_path", "cancelled", "errors", "pending", "found_percent_of_valid", "mean_moves_found", "mean_cost_found",
                "mean_explored_valid", "mean_search_ms_valid");
        for (var value : summarize(update)) {
            var key = value.condition();
            row(writer, update.sessionId(), update.startedAt(), key.scenario(), key.rows(), key.columns(), key.terrain(), key.passages(),
                    value.seeds().stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(",")), key.algorithm(),
                    key.scenario().equals("generated") ? GenerationSettings.IMPLEMENTATION_VERSION : null, Algorithm.IMPLEMENTATION_VERSION,
                    value.found(), value.noPath(), value.cancelled(), value.errors(), value.pending(), value.successPercent(), value.meanMoves(),
                    value.meanCost(), value.meanExplored(), value.meanMillis());
        }
    }
    private static void row(Writer writer, Object... fields) throws IOException {
        for (int index = 0; index < fields.length; index++) {
            if (index > 0) { writer.write(','); }
            if (fields[index] != null) {
                writer.write('"'); writer.write(fields[index].toString().replace("\"", "\"\"")); writer.write('"');
            }
        }
        writer.write("\r\n");
    }
}
