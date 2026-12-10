package edu.nyu.cs6103.maze.planning;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import edu.nyu.cs6103.maze.search.SearchOptions;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;

/** Exact subset dynamic programming over directed shortest-path costs, with fixed S and G. */
public final class RouteOptimizer {
    public RouteOptimization optimize(RouteRequest request) { return optimize(request, SearchOptions.traced()); }

    public RouteOptimization optimize(RouteRequest request, SearchOptions options) {
        Objects.requireNonNull(request); Objects.requireNonNull(options);
        long started = System.nanoTime(); boolean[] stopped = {false};
        BooleanSupplier cancelled = () -> stopped[0] = stopped[0] || Thread.currentThread().isInterrupted()
                || options.cancellationRequested().getAsBoolean();
        var routeOptions = new SearchOptions(options.captureTrace(), cancelled);
        var planner = new RoutePlanner();
        RouteResult original = planner.plan(request, routeOptions);
        if (cancelled.getAsBoolean() || original.outcome() == SearchOutcome.CANCELLED) { return cancelled(request, started); }
        if (original.outcome() != SearchOutcome.FOUND) {
            // Four-direction open-cell reachability is undirected: reordering cannot reconnect components.
            return new RouteOptimization(request, original.outcome(), Optional.of(original), Optional.empty(), List.of(), System.nanoTime() - started);
        }
        int n = request.waypoints().size();
        if (n < 2) { return success(request, original, original, IntStream.range(0, n).boxed().toList(), started); }
        var nodes = new ArrayList<Cell>(); nodes.add(request.map().start()); nodes.addAll(request.waypoints()); nodes.add(request.map().goal());
        int[][] cost = new int[n + 2][n + 2];
        for (int i = 0; i < cost.length; i++) { Arrays.fill(cost[i], -1); cost[i][i] = 0; }
        for (int i = 0; i <= n; i++) { cost[i][i + 1] = original.segments().get(i).pathCost().orElseThrow(); }
        var walls = request.map().copyWalls(); var terrain = request.map().copyTerrainCosts();
        for (int from = 0; from <= n; from++) {
            for (int to = 1; to <= n + 1; to++) {
                if (cancelled.getAsBoolean()) { return cancelled(request, started); }
                if (cost[from][to] >= 0 || from == 0 && to == n + 1) { continue; }
                var map = new GridSnapshot(walls, terrain, nodes.get(from), nodes.get(to));
                var leg = request.algorithm().search(map, new SearchOptions(false, cancelled));
                if (cancelled.getAsBoolean() || leg.outcome() == SearchOutcome.CANCELLED) { return cancelled(request, started); }
                if (leg.outcome() != SearchOutcome.FOUND) { throw new IllegalStateException("Previously connected targets became unreachable"); }
                cost[from][to] = leg.pathCost().orElseThrow();
            }
        }

        int states = 1 << n, infinity = Integer.MAX_VALUE / 4;
        int[][] best = new int[states][n], previous = new int[states][n];
        long[][] orderCode = new long[states][n];
        for (int mask = 0; mask < states; mask++) { Arrays.fill(best[mask], infinity); Arrays.fill(previous[mask], -1); }
        for (int last = 0; last < n; last++) { best[1 << last][last] = cost[0][last + 1]; orderCode[1 << last][last] = last + 1; }
        for (int mask = 1; mask < states; mask++) {
            if (cancelled.getAsBoolean()) { return cancelled(request, started); }
            for (int last = 0; last < n; last++) {
                if (best[mask][last] == infinity) { continue; }
                for (int next = 0; next < n; next++) {
                    if ((mask & 1 << next) != 0) { continue; }
                    int nextMask = mask | 1 << next, candidate = best[mask][last] + cost[last + 1][next + 1];
                    // Equal-length base-9 codes give deterministic lexicographic ties by original target index.
                    long code = orderCode[mask][last] * 9 + next + 1;
                    if (candidate < best[nextMask][next] || candidate == best[nextMask][next] && code < orderCode[nextMask][next]) {
                        best[nextMask][next] = candidate; orderCode[nextMask][next] = code; previous[nextMask][next] = last;
                    }
                }
            }
        }
        int full = states - 1, last = -1, optimum = infinity; long chosenCode = Long.MAX_VALUE;
        for (int end = 0; end < n; end++) {
            int candidate = best[full][end] + cost[end + 1][n + 1];
            if (candidate < optimum || candidate == optimum && orderCode[full][end] < chosenCode) {
                last = end; optimum = candidate; chosenCode = orderCode[full][end];
            }
        }
        var order = new ArrayList<Integer>(); int mask = full;
        while (last >= 0) { order.add(last); int before = previous[mask][last]; mask ^= 1 << last; last = before; }
        Collections.reverse(order);
        var reordered = new RouteRequest(request.map(), order.stream().map(request.waypoints()::get).toList(), request.algorithm());
        RouteResult optimized = reordered.equals(request) ? original : planner.plan(reordered, routeOptions);
        if (cancelled.getAsBoolean() || optimized.outcome() == SearchOutcome.CANCELLED) { return cancelled(request, started); }
        if (optimized.pathCost().orElseThrow() != optimum) { throw new IllegalStateException("Reconstructed route disagrees with optimal cost"); }
        return success(request, original, optimized, order, started);
    }

    private static RouteOptimization cancelled(RouteRequest request, long started) {
        return new RouteOptimization(request, SearchOutcome.CANCELLED, Optional.empty(), Optional.empty(), List.of(), System.nanoTime() - started);
    }
    private static RouteOptimization success(RouteRequest request, RouteResult original, RouteResult optimized, List<Integer> order, long started) {
        return new RouteOptimization(request, SearchOutcome.FOUND, Optional.of(original), Optional.of(optimized), order, System.nanoTime() - started);
    }
}
