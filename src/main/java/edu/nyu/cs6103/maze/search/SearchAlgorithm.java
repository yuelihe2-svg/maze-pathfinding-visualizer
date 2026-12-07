package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.GridSnapshot;
import java.util.function.BooleanSupplier;

/** Implementations use only local search state and never modify a snapshot or Swing. */
public interface SearchAlgorithm {
    String name();

    /**
     * Cancellation is cooperative. False recordTrace preserves results/metrics but omits steps.
     * Search results contain no elapsed timing, so deterministic comparisons remain unambiguous.
     */
    SearchResult search(GridSnapshot grid, boolean recordTrace, BooleanSupplier cancellationRequested);
}
