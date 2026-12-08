package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.GridSnapshot;
import java.util.function.BooleanSupplier;

/** Pure synchronous computation. E4 chooses the worker and owns session IDs. */
public interface SearchAlgorithm {
    Algorithm algorithm();
    SearchResult search(GridSnapshot grid, SearchOptions options);

    default String name() { return algorithm().name(); }

    /** Adapter for the existing starter's worker API. */
    default SearchResult search(GridSnapshot grid, boolean captureTrace, BooleanSupplier cancelled) {
        return search(grid, new SearchOptions(captureTrace, cancelled));
    }

    default SearchResult search(GridSnapshot grid) {
        return search(grid, SearchOptions.traced());
    }
}
