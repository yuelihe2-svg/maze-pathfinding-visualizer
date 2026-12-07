package edu.nyu.cs6103.maze.search;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/** A cancellation supplier should be fast, thread-safe, and must not throw. */
public record SearchOptions(boolean captureTrace, BooleanSupplier cancellationRequested) {
    public SearchOptions {
        Objects.requireNonNull(cancellationRequested, "cancellationRequested");
    }

    public static SearchOptions traced() { return new SearchOptions(true, () -> false); }
    public static SearchOptions metricsOnly() { return new SearchOptions(false, () -> false); }

    boolean isCancelled() {
        return Thread.currentThread().isInterrupted() || cancellationRequested.getAsBoolean();
    }
}
