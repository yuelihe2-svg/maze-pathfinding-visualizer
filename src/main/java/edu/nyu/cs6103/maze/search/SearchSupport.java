package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.Cell;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.BooleanSupplier;

final class SearchSupport {
    private SearchSupport() { }

    static boolean isCancelled(BooleanSupplier requested) {
        return Thread.currentThread().isInterrupted() || requested.getAsBoolean();
    }

    static SearchResult found(Cell goal, Cell[][] parents, int cost,
                              int explored, List<SearchStep> steps) {
        var path = new ArrayList<Cell>();
        for (Cell cell = goal; cell != null; cell = parents[cell.row()][cell.column()]) {
            path.add(cell);
        }
        Collections.reverse(path);
        return new SearchResult(SearchResult.Outcome.FOUND, path, OptionalInt.of(cost), explored, steps);
    }

    static SearchResult unfinished(SearchResult.Outcome outcome, int explored, List<SearchStep> steps) {
        return new SearchResult(outcome, List.of(), OptionalInt.empty(), explored, steps);
    }
}
