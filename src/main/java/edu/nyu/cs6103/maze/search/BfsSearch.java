package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Finds the fewest moves; terrain cost is measured but does not affect queue order. */
public final class BfsSearch implements SearchAlgorithm {
    @Override public String name() { return "BFS (fewest moves)"; }

    @Override
    public SearchResult search(GridSnapshot grid, boolean recordTrace, BooleanSupplier cancellationRequested) {
        Objects.requireNonNull(grid, "grid");
        Objects.requireNonNull(cancellationRequested, "cancellationRequested");
        var queue = new ArrayDeque<Cell>();
        boolean[][] discovered = new boolean[grid.rows()][grid.columns()];
        Cell[][] parents = new Cell[grid.rows()][grid.columns()];
        int[][] costs = new int[grid.rows()][grid.columns()];
        List<SearchStep> steps = recordTrace ? new ArrayList<>() : List.of();
        queue.add(grid.start());
        discovered[grid.start().row()][grid.start().column()] = true;
        int explored = 0;

        while (!queue.isEmpty()) {
            if (SearchSupport.isCancelled(cancellationRequested)) {
                return SearchSupport.unfinished(SearchResult.Outcome.CANCELLED, explored, steps);
            }
            Cell current = queue.remove();
            explored++;
            if (current.equals(grid.goal())) {
                if (recordTrace) steps.add(new SearchStep(current, List.of()));
                return SearchSupport.found(current, parents, costs[current.row()][current.column()], explored, steps);
            }
            List<SearchStep.FrontierUpdate> updates = recordTrace ? new ArrayList<>() : List.of();
            for (Cell neighbor : grid.neighbors(current)) {
                if (!discovered[neighbor.row()][neighbor.column()]) {
                    discovered[neighbor.row()][neighbor.column()] = true;
                    parents[neighbor.row()][neighbor.column()] = current;
                    int cost = costs[current.row()][current.column()] + grid.costAt(neighbor);
                    costs[neighbor.row()][neighbor.column()] = cost;
                    queue.add(neighbor);
                    if (recordTrace) updates.add(new SearchStep.FrontierUpdate(neighbor, cost));
                }
            }
            if (recordTrace) steps.add(new SearchStep(current, updates));
        }
        return SearchSupport.unfinished(SearchResult.Outcome.NO_PATH, explored, steps);
    }
}
