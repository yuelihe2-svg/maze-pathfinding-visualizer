package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.function.BooleanSupplier;

/** Finds the lowest terrain cost, breaking equal priorities by insertion order. */
public final class DijkstraSearch implements SearchAlgorithm {
    private record Entry(Cell cell, int cost, long order) { }

    @Override public String name() { return "Dijkstra (lowest cost)"; }

    @Override
    public SearchResult search(GridSnapshot grid, boolean recordTrace, BooleanSupplier cancellationRequested) {
        Objects.requireNonNull(grid, "grid");
        Objects.requireNonNull(cancellationRequested, "cancellationRequested");
        var frontier = new PriorityQueue<>(Comparator.comparingInt(Entry::cost).thenComparingLong(Entry::order));
        int[][] best = new int[grid.rows()][grid.columns()];
        for (int[] row : best) Arrays.fill(row, Integer.MAX_VALUE);
        Cell[][] parents = new Cell[grid.rows()][grid.columns()];
        List<SearchStep> steps = recordTrace ? new ArrayList<>() : List.of();
        long nextOrder = 0;
        best[grid.start().row()][grid.start().column()] = 0;
        frontier.add(new Entry(grid.start(), 0, nextOrder++));
        int explored = 0;

        while (!frontier.isEmpty()) {
            if (SearchSupport.isCancelled(cancellationRequested)) {
                return SearchSupport.unfinished(SearchResult.Outcome.CANCELLED, explored, steps);
            }
            Entry entry = frontier.remove();
            Cell current = entry.cell();
            if (entry.cost() != best[current.row()][current.column()]) continue;
            explored++;
            if (current.equals(grid.goal())) {
                if (recordTrace) steps.add(new SearchStep(current, List.of()));
                return SearchSupport.found(current, parents, entry.cost(), explored, steps);
            }
            List<SearchStep.FrontierUpdate> updates = recordTrace ? new ArrayList<>() : List.of();
            for (Cell neighbor : grid.neighbors(current)) {
                int candidateCost = entry.cost() + grid.costAt(neighbor);
                if (candidateCost < best[neighbor.row()][neighbor.column()]) {
                    best[neighbor.row()][neighbor.column()] = candidateCost;
                    parents[neighbor.row()][neighbor.column()] = current;
                    frontier.add(new Entry(neighbor, candidateCost, nextOrder++));
                    if (recordTrace) updates.add(new SearchStep.FrontierUpdate(neighbor, candidateCost));
                }
            }
            if (recordTrace) steps.add(new SearchStep(current, updates));
        }
        return SearchSupport.unfinished(SearchResult.Outcome.NO_PATH, explored, steps);
    }
}
