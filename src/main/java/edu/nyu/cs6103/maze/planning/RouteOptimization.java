package edu.nyu.cs6103.maze.planning;

import edu.nyu.cs6103.maze.search.SearchOutcome;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/** Original target identities are zero-based indices, retained even for repeated coordinates. */
public record RouteOptimization(RouteRequest request, SearchOutcome outcome, Optional<RouteResult> original,
                                Optional<RouteResult> optimized, List<Integer> waypointOrder, long elapsedNanos) {
    public RouteOptimization {
        Objects.requireNonNull(request); Objects.requireNonNull(outcome);
        Objects.requireNonNull(original); Objects.requireNonNull(optimized);
        if (outcome == SearchOutcome.ERROR) { throw new IllegalArgumentException("Planning errors are exceptions, not route outcomes"); }
        waypointOrder = List.copyOf(waypointOrder);
        if (elapsedNanos < 0) { throw new IllegalArgumentException("Negative elapsed time"); }
        if (original.isPresent() && !original.get().request().equals(request)) {
            throw new IllegalArgumentException("Original route must use the supplied order");
        }
        if (outcome == SearchOutcome.FOUND) {
            int count = request.waypoints().size();
            if (original.isEmpty() || optimized.isEmpty() || original.get().outcome() != SearchOutcome.FOUND
                    || optimized.get().outcome() != SearchOutcome.FOUND || waypointOrder.size() != count
                    || new java.util.HashSet<>(waypointOrder).size() != count
                    || waypointOrder.stream().anyMatch(i -> i < 0 || i >= count)) {
                throw new IllegalArgumentException("Success requires two routes and a complete permutation");
            }
            var reordered = new RouteRequest(request.map(), waypointOrder.stream().map(request.waypoints()::get).toList(), request.algorithm());
            if (!optimized.get().request().equals(reordered)
                    || optimized.get().pathCost().orElseThrow() > original.get().pathCost().orElseThrow()) {
                throw new IllegalArgumentException("Optimized route must match the order and not cost more");
            }
        } else if (optimized.isPresent() || !waypointOrder.isEmpty()
                || outcome == SearchOutcome.CANCELLED && original.isPresent()
                || outcome == SearchOutcome.NO_PATH && (original.isEmpty() || original.get().outcome() != SearchOutcome.NO_PATH)) {
            throw new IllegalArgumentException("Unsuccessful optimization cannot expose successful optimization metrics");
        }
    }
    public OptionalInt savings() {
        return outcome == SearchOutcome.FOUND ? OptionalInt.of(original.orElseThrow().pathCost().orElseThrow()
                - optimized.orElseThrow().pathCost().orElseThrow()) : OptionalInt.empty();
    }
}
