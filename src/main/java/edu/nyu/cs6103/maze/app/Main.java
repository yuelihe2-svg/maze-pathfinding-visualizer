package edu.nyu.cs6103.maze.app;

import edu.nyu.cs6103.maze.model.SampleMaps;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.PathValidator;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import edu.nyu.cs6103.maze.search.SearchResult;

/** Headless E1/E2 demonstration until the desktop application is integrated. */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        if (args.length != 1 || !"--demo".equals(args[0])) {
            System.out.println("Maze Pathfinding Visualizer - E1/E2 model and search core");
            System.out.println("Run: java -jar target/maze-visualizer.jar --demo");
            System.out.println("Desktop UI, background execution and persistence await team integration.");
            return;
        }
        for (SampleMaps.Sample sample : SampleMaps.presets()) {
            System.out.println("\n" + sample.id() + ": " + sample.description());
            for (Algorithm algorithm : Algorithm.values()) {
                SearchResult result = algorithm.search(sample.snapshot());
                if (result.outcome() == SearchOutcome.FOUND
                        && !PathValidator.validateResult(sample.snapshot(), result).valid()) {
                    throw new IllegalStateException("Independent path validation failed: " + algorithm);
                }
                System.out.printf("%-8s %-8s moves=%-3s cost=%-3s explored=%-4d steps=%d%n",
                        algorithm, result.outcome(),
                        result.pathLength().isPresent() ? result.pathLength().getAsInt() : "-",
                        result.pathCost().isPresent() ? result.pathCost().getAsInt() : "-",
                        result.exploredCells(), result.steps().size());
            }
        }
    }
}
