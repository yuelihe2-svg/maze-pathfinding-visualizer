import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.SampleMaps;
import edu.nyu.cs6103.maze.planning.RouteOptimizer;
import edu.nyu.cs6103.maze.planning.RouteRequest;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.SearchOptions;
import java.util.List;

/** Run: java -cp target/maze-visualizer.jar examples/OptimizedWaypoints.java */
class OptimizedWaypoints {
    public static void main(String[] args) {
        var request = new RouteRequest(SampleMaps.weightedDetour(),
                List.of(new Cell(0, 3), new Cell(0, 1)), Algorithm.ASTAR);
        var result = new RouteOptimizer().optimize(request, SearchOptions.metricsOnly());
        int original = result.original().orElseThrow().pathCost().orElseThrow();
        int optimized = result.optimized().orElseThrow().pathCost().orElseThrow();
        if (original != 10 || optimized != 6 || !result.waypointOrder().equals(List.of(1, 0))) {
            throw new AssertionError("Expected original cost 10, optimal cost 6 and order #2, #1");
        }
        System.out.printf("Original cost %d; optimized cost %d; saved %d%n", original, optimized, result.savings().orElseThrow());
        System.out.println("Original: S -> #1 -> #2 -> G; optimized: S -> #2 -> #1 -> G");
        System.out.println("Unchanged input: " + request.waypoints());
    }
}
