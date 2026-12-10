package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;

/** Independently checks paths without calling a search or reusing its bookkeeping. */
public final class PathValidator {
    private PathValidator() { }

    public record Validation(List<String> errors, OptionalInt pathLength, OptionalInt pathCost) {
        public Validation { errors = List.copyOf(errors); }
        public boolean valid() { return errors.isEmpty(); }
    }

    public static Validation validate(GridSnapshot grid, List<Cell> path) {
        Objects.requireNonNull(grid, "grid");
        List<String> errors = new ArrayList<>();
        if (path == null || path.isEmpty()) {
            return new Validation(List.of("A successful path must contain its endpoints"),
                    OptionalInt.empty(), OptionalInt.empty());
        }
        if (!grid.start().equals(path.getFirst())) { errors.add("Path does not begin at start"); }
        if (!grid.goal().equals(path.getLast())) { errors.add("Path does not end at goal"); }
        int cost = 0;
        for (int i = 0; i < path.size(); i++) {
            Cell cell = path.get(i);
            if (!grid.contains(cell)) {
                errors.add("Path cell is outside grid at index " + i);
            } else {
                if (grid.isWall(cell)) { errors.add("Path crosses a wall at index " + i); }
                if (i > 0) { cost += grid.terrainCost(cell); }
            }
            if (i > 0 && cell != null && path.get(i - 1) != null) {
                Cell previous = path.get(i - 1);
                long distance = Math.abs((long) cell.row() - previous.row())
                        + Math.abs((long) cell.column() - previous.column());
                if (distance != 1) { errors.add("Path cells must be cardinally adjacent at index " + i); }
            }
        }
        return new Validation(errors, errors.isEmpty() ? OptionalInt.of(path.size() - 1) : OptionalInt.empty(),
                errors.isEmpty() ? OptionalInt.of(cost) : OptionalInt.empty());
    }

    public static Validation validateResult(GridSnapshot grid, SearchResult result) {
        Objects.requireNonNull(result, "result");
        if (result.outcome() != SearchOutcome.FOUND) {
            return new Validation(List.of("Result has no successful path to validate"),
                    OptionalInt.empty(), OptionalInt.empty());
        }
        Validation checked = validate(grid, result.path());
        if (!checked.valid()) { return checked; }
        List<String> errors = new ArrayList<>();
        if (!checked.pathLength().equals(result.pathLength())) { errors.add("Reported move count is incorrect"); }
        if (!checked.pathCost().equals(result.pathCost())) { errors.add("Reported terrain cost is incorrect"); }
        return new Validation(errors, checked.pathLength(), checked.pathCost());
    }
}
