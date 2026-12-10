import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import edu.nyu.cs6103.maze.planning.RoutePlanner;
import edu.nyu.cs6103.maze.planning.RouteRequest;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.SearchOptions;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import java.util.List;

/** Run: java -cp target/maze-visualizer.jar examples/OrderedWaypoints.java */
public class OrderedWaypoints {
    public static void main(String[] args) {
        var map = new GridSnapshot(new int[][]{
                {1, 1, 1, 1, 1}, {1, 5, 5, 5, 1}, {1, 1, 1, 1, 1}}, new Cell(1, 0), new Cell(1, 4));
        var planner = new RoutePlanner();
        for (Algorithm algorithm : List.of(Algorithm.DIJKSTRA, Algorithm.ASTAR)) {
            var request = new RouteRequest(map, List.of(new Cell(0, 1), new Cell(0, 3)), algorithm);
            var route = planner.plan(request);
            require(route.outcome() == SearchOutcome.FOUND && route.pathLength().orElseThrow() == 6
                    && route.pathCost().orElseThrow() == 6, "Expected 6 moves / cost 6");
            System.out.printf("%s: %d segments, %d moves / cost %d%n", algorithm, route.segments().size(),
                    route.pathLength().orElseThrow(), route.pathCost().orElseThrow());
            for (int i = 0; i < route.segments().size(); i++) {
                System.out.printf("  %d: %s -> %s, cost %d%n", i + 1, request.segmentStart(i), request.segmentGoal(i),
                        route.segments().get(i).pathCost().orElseThrow());
            }
            var cancelled = planner.plan(request, new SearchOptions(false, () -> true));
            require(cancelled.outcome() == SearchOutcome.CANCELLED && cancelled.pathCost().isEmpty()
                    && cancelled.path().isEmpty(), "Cancellation must not expose a successful route");
        }
        var disconnected = new GridSnapshot(new int[][]{{1, 1, 0, 1}}, new Cell(0, 0), new Cell(0, 3));
        var failed = planner.plan(new RouteRequest(disconnected, List.of(new Cell(0, 1)), Algorithm.ASTAR));
        require(failed.outcome() == SearchOutcome.NO_PATH && failed.failedSegmentIndex().orElseThrow() == 1,
                "Expected the second segment to be unreachable");
        System.out.println("Unreachable segment: " + (failed.failedSegmentIndex().orElseThrow() + 1));
        System.out.println("All ordered-waypoint examples passed.");
    }

    private static void require(boolean condition, String message) {
        if (!condition) { throw new IllegalStateException(message); }
    }
}
