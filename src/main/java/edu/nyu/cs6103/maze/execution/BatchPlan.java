package edu.nyu.cs6103.maze.execution;

import edu.nyu.cs6103.maze.model.GenerationSettings;
import edu.nyu.cs6103.maze.model.MazeGenerator;
import edu.nyu.cs6103.maze.model.SampleMaps;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;

/** A finite, reproducible Cartesian product; generation belongs on a background thread. */
public record BatchPlan(List<Size> sizes, List<Long> seeds, List<Double> passages, Terrain terrain) {
    public static final int MAX_MAPS = 200;
    public enum Terrain {
        UNIFORM("Uniform", List.of(false)), WEIGHTED("Weighted", List.of(true)), BOTH("Both", List.of(false, true));
        private final String label;
        private final List<Boolean> modes;
        Terrain(String label, List<Boolean> modes) { this.label = label; this.modes = modes; }
        @Override public String toString() { return label; }
    }
    public record Size(int rows, int columns) {
        public Size { new GenerationSettings(rows, columns, 0, 0, false); }
        @Override public String toString() { return rows + "x" + columns; }
    }

    public BatchPlan {
        sizes = distinct(sizes, "Sizes"); seeds = distinct(seeds, "Seeds");
        passages = distinct(passages.stream().map(value -> value == 0 ? 0.0 : value).toList(), "Passage probabilities");
        Objects.requireNonNull(terrain, "terrain");
        for (double probability : passages) { new GenerationSettings(1, 1, 0, probability, false); }
        if ((long) sizes.size() * seeds.size() * passages.size() * terrain.modes.size() > MAX_MAPS) {
            throw new IllegalArgumentException("Use at most " + MAX_MAPS + " maps (sizes × seeds × passages × terrain modes).");
        }
    }
    private static <T> List<T> distinct(List<T> values, String name) {
        List<T> copy = List.copyOf(values);
        if (copy.isEmpty() || copy.size() != new HashSet<>(copy).size()) {
            throw new IllegalArgumentException(name + " must be nonempty and contain no duplicates.");
        }
        return copy;
    }
    public int mapCount() { return sizes.size() * seeds.size() * passages.size() * terrain.modes.size(); }

    public static BatchPlan parse(String sizes, String seeds, String passages, Terrain terrain) {
        try {
            var dimensions = tokens(sizes).stream().map(token -> {
                String[] pair = token.toLowerCase(java.util.Locale.ROOT).replace('×', 'x').split("x", -1);
                if (pair.length > 2) { throw new IllegalArgumentException("Use sizes such as 11,31x21,51."); }
                int rows = Integer.parseInt(pair[0]);
                return new Size(rows, pair.length == 1 ? rows : Integer.parseInt(pair[1]));
            }).toList();
            return new BatchPlan(dimensions, tokens(seeds).stream().map(Long::parseLong).toList(),
                    tokens(passages).stream().map(Double::parseDouble).toList(), terrain);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Use comma-separated sizes, integer seeds, and passage probabilities from 0 to 1.", invalid);
        }
    }
    private static List<String> tokens(String text) { return Arrays.stream(text.split(",", -1)).map(String::strip).toList(); }

    /** Nonnegative 31-bit values are easy to copy and remain exact in spreadsheet numeric cells. */
    public static List<Long> randomSeeds(int count) {
        if (count < 1 || count > 50) { throw new IllegalArgumentException("Choose 1–50 random seeds."); }
        var values = new LinkedHashSet<Long>();
        while (values.size() < count) { values.add((long) ThreadLocalRandom.current().nextInt(Integer.MAX_VALUE)); }
        return List.copyOf(values);
    }

    public List<SampleMaps.Sample> generate(BooleanSupplier cancelled) {
        var samples = new ArrayList<SampleMaps.Sample>(); var generator = new MazeGenerator();
        for (Size size : sizes) {
            for (long seed : seeds) {
                for (double probability : passages) {
                    for (boolean weighted : terrain.modes) {
                        if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) { throw new CancellationException(); }
                        var settings = new GenerationSettings(size.rows(), size.columns(), seed, probability, weighted);
                        samples.add(new SampleMaps.Sample("generated-" + (samples.size() + 1),
                                size + ", seed " + seed + ", passages " + probability + ", " + (weighted ? "weighted" : "uniform"),
                                generator.generate(settings)));
                    }
                }
            }
        }
        if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) { throw new CancellationException(); }
        return List.copyOf(samples);
    }
}
