package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.PriorityQueue;

/** Shared bookkeeping keeps metric and replay semantics identical across frontiers. */
final class SearchEngine {
    private record Entry(int index, int cost, int priority, int heuristic, long insertion) { }

    private SearchEngine() { }

    static SearchResult run(Algorithm algorithm, GridSnapshot grid, SearchOptions options) {
        Objects.requireNonNull(grid, "grid");
        Objects.requireNonNull(options, "options");
        long started = System.nanoTime();
        int size = grid.rows() * grid.columns();
        int[] cost = new int[size], moves = new int[size], parent = new int[size];
        Arrays.fill(cost, Integer.MAX_VALUE);
        Arrays.fill(parent, -1);
        boolean[] processed = new boolean[size], inFrontier = new boolean[size];
        boolean weighted = algorithm == Algorithm.DIJKSTRA || algorithm == Algorithm.ASTAR;
        Deque<Integer> deque = new ArrayDeque<>();
        PriorityQueue<Entry> queue = new PriorityQueue<>(Comparator.comparingInt(Entry::priority)
                .thenComparingInt(Entry::heuristic).thenComparingLong(Entry::insertion));
        List<SearchStep> steps = options.captureTrace() ? new ArrayList<>() : List.of();
        int start = index(grid.start(), grid.columns()), goal = index(grid.goal(), grid.columns());
        long insertion = 0;
        cost[start] = 0;
        inFrontier[start] = true;
        int initialH = heuristic(algorithm, grid, grid.start());
        if (weighted) { queue.add(new Entry(start, 0, initialH, initialH, insertion++)); }
        else { deque.addLast(start); }
        int explored = 0;
        while (true) {
            // Check even when the frontier is empty, so a cancellation stays distinct from no-path.
            if (options.isCancelled()) {
                return finish(algorithm, SearchOutcome.CANCELLED, List.of(), OptionalInt.empty(),
                        explored, steps, started);
            }
            if (weighted ? queue.isEmpty() : deque.isEmpty()) {
                return finish(algorithm, SearchOutcome.NO_PATH, List.of(), OptionalInt.empty(),
                        explored, steps, started);
            }
            int current;
            if (weighted) {
                Entry entry = queue.remove();
                current = entry.index();
                if (processed[current] || entry.cost() != cost[current]) { continue; }
            } else {
                current = algorithm == Algorithm.DFS ? deque.removeLast() : deque.removeFirst();
            }
            processed[current] = true;
            inFrontier[current] = false;
            Cell cell = cell(current, grid.columns());
            List<Cell> added = options.captureTrace() ? new ArrayList<>() : List.of();
            List<DistanceUpdate> updates = options.captureTrace() ? new ArrayList<>() : List.of();
            if (current != goal) {
                List<Cell> neighbors = grid.neighbors(cell);
                for (int i = 0; i < neighbors.size(); i++) {
                    // Stack pushes are reversed so north is processed before east, south, west.
                    Cell neighbor = neighbors.get(algorithm == Algorithm.DFS ? neighbors.size() - 1 - i : i);
                    int next = index(neighbor, grid.columns());
                    int candidate = cost[current] + grid.terrainCost(neighbor);
                    if (processed[next] || (weighted ? candidate >= cost[next] : cost[next] != Integer.MAX_VALUE)) {
                        continue;
                    }
                    cost[next] = candidate;
                    moves[next] = moves[current] + 1;
                    parent[next] = current;
                    if (options.captureTrace()) {
                        if (!inFrontier[next]) { added.add(neighbor); }
                        updates.add(new DistanceUpdate(neighbor, cell, moves[next], candidate));
                    }
                    inFrontier[next] = true;
                    if (weighted) {
                        int h = heuristic(algorithm, grid, neighbor);
                        queue.add(new Entry(next, candidate, candidate + h, h, insertion++));
                    } else {
                        deque.addLast(next);
                    }
                }
            }
            if (options.captureTrace()) { steps.add(new SearchStep(explored, cell, added, updates)); }
            explored++;
            // Cost-based searches finish only after removing a non-stale goal entry.
            if (current == goal) {
                List<Cell> path = new ArrayList<>();
                for (int at = goal; at != -1; at = parent[at]) { path.add(cell(at, grid.columns())); }
                Collections.reverse(path);
                return finish(algorithm, SearchOutcome.FOUND, path, OptionalInt.of(cost[goal]),
                        explored, steps, started);
            }
        }
    }

    private static SearchResult finish(Algorithm algorithm, SearchOutcome outcome, List<Cell> path,
                                       OptionalInt cost, int explored, List<SearchStep> steps, long started) {
        return new SearchResult(algorithm, outcome, path, cost, explored, steps,
                System.nanoTime() - started, null);
    }

    private static int index(Cell cell, int columns) { return cell.row() * columns + cell.column(); }
    private static Cell cell(int index, int columns) { return new Cell(index / columns, index % columns); }

    private static int heuristic(Algorithm algorithm, GridSnapshot grid, Cell cell) {
        return algorithm == Algorithm.ASTAR ? grid.minimumTerrainCost()
                * (Math.abs(cell.row() - grid.goal().row()) + Math.abs(cell.column() - grid.goal().column())) : 0;
    }
}
