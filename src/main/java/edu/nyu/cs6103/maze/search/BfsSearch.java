package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.GridSnapshot;

/** Starter-compatible facade; all algorithm logic lives in the tested E2 engine. */
public final class BfsSearch implements SearchAlgorithm {
    @Override public Algorithm algorithm() { return Algorithm.BFS; }
    @Override public SearchResult search(GridSnapshot grid, SearchOptions options) {
        return Algorithm.BFS.search(grid, options);
    }
}
