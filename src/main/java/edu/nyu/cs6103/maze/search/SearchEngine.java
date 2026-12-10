package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.PriorityQueue;

/** Shared bookkeeping keeps metric and replay semantics identical across frontiers. */
final class SearchEngine {
    private static final int[] DR = {-1, 0, 1, 0}, DC = {0, 1, 0, -1};
    private record Entry(int index, int cost, int priority, int heuristic, long insertion)
            implements Comparable<Entry> {
        @Override public int compareTo(Entry other) {
            int order = Integer.compare(priority, other.priority);
            if (order == 0) { order = Integer.compare(heuristic, other.heuristic); }
            return order == 0 ? Long.compare(insertion, other.insertion) : order;
        }
    }

    private SearchEngine() { }

    static SearchResult run(Algorithm algorithm, GridSnapshot grid, SearchOptions options) {
        Objects.requireNonNull(grid, "grid");
        Objects.requireNonNull(options, "options");
        long started = System.nanoTime();
        int columns = grid.columns(), size = grid.rows() * columns;
        boolean traced = options.captureTrace();
        int[] cost = new int[size], parent = new int[size], moves = traced ? new int[size] : null;
        Arrays.fill(cost, Integer.MAX_VALUE);
        Arrays.fill(parent, -1);
        boolean[] processed = new boolean[size];
        boolean weighted = algorithm == Algorithm.DIJKSTRA || algorithm == Algorithm.ASTAR;
        // Each unweighted cell is enqueued once; a bounded primitive array serves as FIFO or stack.
        int[] frontier = weighted ? null : new int[size];
        int head = 0, tail = 0;
        PriorityQueue<Entry> queue = weighted ? new PriorityQueue<>() : null;
        List<SearchStep> steps = traced ? new ArrayList<>() : List.of();
        int start = index(grid.start(), columns), goal = index(grid.goal(), columns);
        long insertion = 0;
        cost[start] = 0;
        int initialH = heuristic(algorithm, grid, grid.start());
        if (weighted) { queue.add(new Entry(start, 0, initialH, initialH, insertion++)); }
        else { frontier[tail++] = start; }
        int explored = 0;
        while (true) {
            // Check even when the frontier is empty, so a cancellation stays distinct from no-path.
            if (options.isCancelled()) {
                return finish(algorithm, SearchOutcome.CANCELLED, List.of(), OptionalInt.empty(),
                        explored, steps, started);
            }
            if (weighted ? queue.isEmpty() : head == tail) {
                return finish(algorithm, SearchOutcome.NO_PATH, List.of(), OptionalInt.empty(),
                        explored, steps, started);
            }
            int current;
            if (weighted) {
                Entry entry = queue.remove();
                current = entry.index();
                if (processed[current] || entry.cost() != cost[current]) { continue; }
            } else {
                current = algorithm == Algorithm.DFS ? frontier[--tail] : frontier[head++];
            }
            processed[current] = true;
            Cell cell = traced ? cell(current, columns) : null;
            List<Cell> added = traced ? new ArrayList<>() : List.of();
            List<DistanceUpdate> updates = traced ? new ArrayList<>() : List.of();
            if (current != goal) {
                int currentRow = current / columns, currentColumn = current % columns;
                for (int i = 0; i < 4; i++) {
                    // Stack pushes are reversed so north is processed before east, south, west.
                    int direction = algorithm == Algorithm.DFS ? 3 - i : i;
                    int row = currentRow + DR[direction], column = currentColumn + DC[direction];
                    if (row < 0 || row >= grid.rows() || column < 0 || column >= columns) { continue; }
                    int next = row * columns + column;
                    if (processed[next] || (!weighted && cost[next] != Integer.MAX_VALUE)) { continue; }
                    Cell neighbor = new Cell(row, column);
                    if (grid.isWall(neighbor)) { continue; }
                    int candidate = cost[current] + grid.terrainCost(neighbor);
                    if (candidate >= cost[next]) { continue; }
                    if (traced) {
                        moves[next] = moves[current] + 1;
                        if (cost[next] == Integer.MAX_VALUE) { added.add(neighbor); }
                        updates.add(new DistanceUpdate(neighbor, cell, moves[next], candidate));
                    }
                    cost[next] = candidate;
                    parent[next] = current;
                    if (weighted) {
                        int h = heuristic(algorithm, grid, neighbor);
                        queue.add(new Entry(next, candidate, candidate + h, h, insertion++));
                    } else {
                        frontier[tail++] = next;
                    }
                }
            }
            if (traced) { steps.add(new SearchStep(explored, cell, added, updates)); }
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
