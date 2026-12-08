package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.GridSnapshot;

/** Stateless algorithm instances can be shared by concurrent callers. */
public enum Algorithm implements SearchAlgorithm {
    BFS, DFS, DIJKSTRA, ASTAR;

    public static final String IMPLEMENTATION_VERSION = "1";

    @Override
    public Algorithm algorithm() { return this; }

    @Override
    public SearchResult search(GridSnapshot grid, SearchOptions options) {
        return SearchEngine.run(this, grid, options);
    }
}
