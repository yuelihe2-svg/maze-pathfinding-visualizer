package edu.nyu.cs6103.maze.model;

/** All inputs required to reproduce generation within the same generator version. */
public record GenerationSettings(int rows, int columns, long seed,
                                 double extraPassageProbability, boolean weightedTerrain) {
    public static final String IMPLEMENTATION_VERSION = "1";

    public GenerationSettings {
        GridRules.dimensions(rows, columns);
        if (!Double.isFinite(extraPassageProbability)
                || extraPassageProbability < 0 || extraPassageProbability > 1) {
            throw new IllegalArgumentException("Extra passage probability must be in [0, 1]");
        }
    }
}
