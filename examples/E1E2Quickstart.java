import edu.nyu.cs6103.maze.model.*;
import edu.nyu.cs6103.maze.search.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Standalone API example. Run from the repo root; see docs/e1-e2-quickstart.md. */
public class E1E2Quickstart {
    public static void main(String[] args) {
        // E1: create on a worker if necessary; transfer ownership of the editor to the EDT.
        var settings = new GenerationSettings(19, 25, 2026L, 0.15, true);
        GridSnapshot generated = new MazeGenerator().generate(settings);
        require(generated.equals(new MazeGenerator().generate(settings)), "Seeded reproduction");
        GridModel editor = new GridModel(generated);
        Cell painted = new Cell(1, 1);
        editor.setTerrainCost(painted, 5);
        editor.setWall(painted, true);
        GridSnapshot edited = editor.snapshot();
        require(generated.generationSettings().isPresent(), "Original snapshot retains metadata");
        require(edited.generationSettings().isEmpty(), "Edits invalidate generation metadata");
        require(edited.isWall(painted) && edited.terrainCost(painted) == 5, "Hidden terrain survives walls");
        System.out.println("Generation/editing: reproducible 19x25 grid; immutable snapshots OK");

        // E2: capture once, then give BOTH searches this same snapshot. These calls are synchronous.
        GridSnapshot input = SampleMaps.weightedDetour();
        AtomicBoolean cancelled = new AtomicBoolean();
        var options = new SearchOptions(true, cancelled::get);
        SearchResult left = Algorithm.BFS.search(input, options);
        SearchResult right = Algorithm.ASTAR.search(input, options);
        require(left.pathLength().orElseThrow() == 4 && left.pathCost().orElseThrow() == 16, "BFS answer");
        require(right.pathLength().orElseThrow() == 6 && right.pathCost().orElseThrow() == 6, "A* answer");
        require(PathValidator.validateResult(input, left).valid(), "BFS route validation");
        require(PathValidator.validateResult(input, right).valid(), "A* route validation");
        System.out.println("Comparison: BFS = 4 moves / cost 16; A* = 6 moves / cost 6");

        // E3: replace this headless loop with ONE Swing Timer; each tick advances both cursors once.
        Replay leftPanel = new Replay(input, left), rightPanel = new Replay(input, right);
        int ticks = 0;
        while (!leftPanel.finished() || !rightPanel.finished()) {
            leftPanel.tick();
            rightPanel.tick();
            ticks++;
        }
        require(ticks == Math.max(left.steps().size(), right.steps().size()), "Shared tick count");
        require(rightPanel.finalPath().equals(right.path()), "Finished panel retains its route");
        require(leftPanel.visited.size() == left.exploredCells(), "Replay explored count");
        System.out.println("Replay: " + ticks + " shared ticks; finished panels stay fixed");

        // E4: batch calls omit traces. Cancellation tokens are per session, never reused/reset.
        for (SampleMaps.Sample sample : SampleMaps.presets()) {
            for (Algorithm algorithm : Algorithm.values()) {
                SearchResult traced = algorithm.search(sample.snapshot());
                SearchResult metrics = algorithm.search(sample.snapshot(), SearchOptions.metricsOnly());
                require(metrics.steps().isEmpty() && metrics.path().equals(traced.path())
                        && metrics.pathCost().equals(traced.pathCost())
                        && metrics.outcome() == traced.outcome()
                        && metrics.exploredCells() == traced.exploredCells(), "Metrics-only equivalence");
                Replay panel = new Replay(sample.snapshot(), traced);
                while (!panel.finished()) { panel.tick(); }
                require(panel.visited.size() == traced.exploredCells(), "Preset replay count");
            }
        }
        cancelled.set(true);
        SearchResult stopped = Algorithm.ASTAR.search(input, options);
        require(stopped.outcome() == SearchOutcome.CANCELLED && stopped.pathCost().isEmpty()
                && stopped.exploredCells() == 0, "Cancellation is not NO_PATH or cost zero");
        System.out.println("Execution: all preset metrics agree; cancellation has no path metrics");

        // E5: these are the values to encode/store, not a database implementation.
        for (GridSnapshot original : List.of(generated, edited)) {
            boolean[][] savedWalls = original.copyWalls();
            int[][] savedCosts = original.copyTerrainCosts();
            GridSnapshot restored = new GridSnapshot(savedWalls, savedCosts, original.start(), original.goal(),
                    original.generationSettings().orElse(null));
            require(original.equals(restored), "Lossless restoration including optional settings");
            GridModel reopenedEditor = new GridModel(restored);
            reopenedEditor.setTerrainCost(reopenedEditor.start(), 3);
            require(original.equals(restored), "Reopened editor cannot mutate saved snapshot");
        }
        System.out.println("Restoration: walls, hidden costs, endpoints, and optional settings preserved");
        System.out.println("All E1/E2 handoff examples passed.");
    }

    /** Example UI state only; confine each cursor to the EDT in the real application. */
    static final class Replay {
        final Set<Cell> frontier = new LinkedHashSet<>(), visited = new LinkedHashSet<>();
        final Map<Cell, Integer> costs = new HashMap<>(), moves = new HashMap<>();
        final Map<Cell, Cell> predecessors = new HashMap<>();
        private final SearchResult result;
        private int cursor;

        Replay(GridSnapshot grid, SearchResult result) {
            require(result.steps().size() == result.exploredCells(), "Replay needs a captured trace");
            this.result = result;
            frontier.add(grid.start());
            costs.put(grid.start(), 0);
            moves.put(grid.start(), 0);
        }

        boolean finished() { return cursor == result.steps().size(); }

        void tick() {
            if (finished()) { return; }
            SearchStep step = result.steps().get(cursor++);
            require(frontier.remove(step.processed()) && visited.add(step.processed()), "Process a live cell once");
            frontier.addAll(step.frontierAdded());
            for (DistanceUpdate update : step.distanceUpdates()) {
                // Replace entries even when this cell is ALREADY in the frontier (weighted relaxation).
                predecessors.put(update.cell(), update.predecessor());
                costs.put(update.cell(), update.pathCost());
                moves.put(update.cell(), update.pathLength());
            }
        }

        List<Cell> finalPath() {
            return finished() && result.outcome() == SearchOutcome.FOUND ? result.path() : List.of();
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) { throw new IllegalStateException(message); }
    }
}
