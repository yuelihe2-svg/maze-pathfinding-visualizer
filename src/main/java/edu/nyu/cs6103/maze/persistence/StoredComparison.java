package edu.nyu.cs6103.maze.persistence;

import edu.nyu.cs6103.maze.execution.ComparisonResult;
import java.time.Instant;

/** Historical versions are separate from the current code's implementationVersion() method. */
public record StoredComparison(long id, long mapVersionId, String name, Instant savedAt,
                               ComparisonResult comparison, String generatorVersion,
                               String leftAlgorithmVersion, String rightAlgorithmVersion) { }
