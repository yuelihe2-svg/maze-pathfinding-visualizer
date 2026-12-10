package edu.nyu.cs6103.maze.app;

import edu.nyu.cs6103.maze.demo.ExperimentDemo;
import edu.nyu.cs6103.maze.model.SampleMaps;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.PathValidator;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import edu.nyu.cs6103.maze.search.SearchResult;
import edu.nyu.cs6103.maze.ui.MazeFrame;
import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/** Desktop entry point with headless algorithm and experiment demonstrations. */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && "--demo".equals(args[0])) {
            runDemo();
            return;
        }
        if (args.length == 2 && "--experiments-demo".equals(args[0])) {
            ExperimentDemo.run(Path.of(args[1]));
            return;
        }
        Path database = Path.of("data", "maze-history.db");
        if (args.length == 2 && "--database".equals(args[0])) { database = Path.of(args[1]); }
        else if (args.length != 0) {
            System.err.println("Usage: java -jar target/maze-visualizer.jar [--database PATH | --demo | --experiments-demo DATABASE]");
            System.exit(2);
        }
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("The visualizer needs a desktop display. Use --demo for the headless example.");
            System.exit(1);
        }
        Path selectedDatabase = database;
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // The standard cross-platform look and feel is an acceptable fallback.
            }
            new MazeFrame(selectedDatabase).setVisible(true);
        });
    }

    private static void runDemo() {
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
