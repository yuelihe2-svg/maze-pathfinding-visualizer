package edu.nyu.cs6103.maze.planning;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import edu.nyu.cs6103.maze.search.Algorithm;
import java.util.List;
import java.util.Objects;

/** Immutable fixed-order targets. Incidental visits to later targets are allowed. */
public record RouteRequest(GridSnapshot map, List<Cell> waypoints, Algorithm algorithm) {
    public static final int MAX_WAYPOINTS = 8;

    public RouteRequest {
        Objects.requireNonNull(map, "map");
        Objects.requireNonNull(algorithm, "algorithm");
        waypoints = List.copyOf(waypoints);
        if (algorithm != Algorithm.DIJKSTRA && algorithm != Algorithm.ASTAR) {
            throw new IllegalArgumentException("Route planning requires Dijkstra or A* for minimum cost");
        }
        if (waypoints.size() > MAX_WAYPOINTS) {
            throw new IllegalArgumentException("At most " + MAX_WAYPOINTS + " waypoints are supported");
        }
        for (Cell waypoint : waypoints) {
            if (!map.isOpen(waypoint)) {
                throw new IllegalArgumentException("Waypoint must be an open cell: " + waypoint);
            }
        }
    }

    public int segmentCount() { return waypoints.size() + 1; }

    public Cell segmentStart(int index) {
        Objects.checkIndex(index, segmentCount());
        return index == 0 ? map.start() : waypoints.get(index - 1);
    }

    public Cell segmentGoal(int index) {
        Objects.checkIndex(index, segmentCount());
        return index == waypoints.size() ? map.goal() : waypoints.get(index);
    }

    /** Same terrain, different endpoints; original snapshot is never edited. */
    public GridSnapshot segmentSnapshot(int index) {
        Cell start = segmentStart(index), goal = segmentGoal(index);
        if (start.equals(map.start()) && goal.equals(map.goal())) { return map; }
        return new GridSnapshot(map.copyWalls(), map.copyTerrainCosts(), start, goal,
                map.generationSettings().orElse(null));
    }
}
