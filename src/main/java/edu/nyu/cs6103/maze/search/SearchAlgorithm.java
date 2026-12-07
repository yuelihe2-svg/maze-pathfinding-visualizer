package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.GridSnapshot;

/** Pure synchronous computation. E4 chooses the worker and owns session IDs. */
public interface SearchAlgorithm {
    Algorithm algorithm();
    SearchResult search(GridSnapshot grid, SearchOptions options);

    default SearchResult search(GridSnapshot grid) {
        return search(grid, SearchOptions.traced());
    }
}
