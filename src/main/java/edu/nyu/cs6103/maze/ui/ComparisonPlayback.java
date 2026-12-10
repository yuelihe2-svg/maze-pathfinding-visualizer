package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.execution.ComparisonResult;
import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.search.DistanceUpdate;
import edu.nyu.cs6103.maze.search.SearchResult;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.swing.Timer;

/** EDT-owned cursors driven by one clock. Each tick processes at most one cell per unfinished side. */
public final class ComparisonPlayback implements AutoCloseable {
    public record View(SearchResult result, int processed, Set<Cell> visited, Set<Cell> frontier,
                       Set<Cell> path, Map<Cell, DistanceUpdate> distances, Cell current, boolean finished) { }

    /** Shared trace cursor: route playback uses exactly the same search-state semantics. */
    static final class Cursor {
        final SearchResult result;
        final Set<Cell> visited = new HashSet<>(), frontier = new HashSet<>();
        final Map<Cell, DistanceUpdate> distances = new HashMap<>();
        int position;
        Cell current;
        Cursor(SearchResult result, Cell start) {
            this.result = result;
            if (!result.steps().isEmpty()) { frontier.add(start); }
        }
        boolean finished() { return position == result.steps().size(); }
        void step() {
            if (finished()) { return; }
            var step = result.steps().get(position++);
            current = step.processed();
            frontier.remove(current); visited.add(current); frontier.addAll(step.frontierAdded());
            step.distanceUpdates().forEach(update -> distances.put(update.cell(), update));
        }
        View view(boolean historical) {
            if (historical) { return new View(result, result.exploredCells(), Set.of(), Set.of(), Set.copyOf(result.path()), Map.of(), null, true); }
            return new View(result, position, Set.copyOf(visited),
                    Set.copyOf(frontier), finished() ? Set.copyOf(result.path()) : Set.of(),
                    Map.copyOf(distances), current, finished());
        }
    }

    private final Runnable changed;
    private final Timer clock;
    private ComparisonResult comparison;
    private Cursor left, right;
    private boolean historical;
    private int position;

    public ComparisonPlayback(Runnable changed) {
        this.changed = changed;
        clock = new Timer(50, event -> tick());
        clock.setCoalesce(true);
    }

    public void load(ComparisonResult comparison, boolean historical) {
        clock.stop(); this.comparison = comparison; this.historical = historical;
        if (!historical && (comparison.left().steps().size() != comparison.left().exploredCells()
                || comparison.right().steps().size() != comparison.right().exploredCells())) {
            clear(); throw new IllegalArgumentException("Replay requires captured traces for both results");
        }
        reset();
    }

    public void reset() {
        clock.stop();
        position = 0;
        if (comparison != null) {
            left = new Cursor(comparison.left(), comparison.snapshot().start());
            right = new Cursor(comparison.right(), comparison.snapshot().start());
        }
        changed.run();
    }

    public void play() { if (canAdvance()) { clock.start(); changed.run(); } }
    public void pause() { clock.stop(); changed.run(); }
    public void step() { clock.stop(); advance(); }
    void tick() { if (clock.isRunning()) { advance(); } }

    private void advance() {
        if (!canAdvance()) { return; }
        left.step(); right.step();
        position++;
        if (finished()) { clock.stop(); }
        changed.run();
    }

    public void finish() {
        if (loaded() && !historical) { seek(totalSteps()); return; }
        clock.stop();
        changed.run();
    }

    /** Seek the shared clock, rebuilding overlays when moving backwards. Always pauses. */
    public void seek(int step) {
        if (!loaded() || historical) { return; }
        if (step < 0 || step > totalSteps()) { throw new IllegalArgumentException("Replay step is outside the trace"); }
        clock.stop();
        if (step < position) {
            left = new Cursor(comparison.left(), comparison.snapshot().start());
            right = new Cursor(comparison.right(), comparison.snapshot().start());
            position = 0;
        }
        while (position < step) { left.step(); right.step(); position++; }
        changed.run();
    }

    public int position() { return position; }
    public int totalSteps() {
        return !loaded() || historical ? 0 : Math.max(comparison.left().steps().size(), comparison.right().steps().size());
    }

    public void setStepsPerSecond(int speed) {
        if (speed < 1 || speed > 100) { throw new IllegalArgumentException("Speed must be 1-100 steps/s"); }
        clock.setDelay(1000 / speed); clock.setInitialDelay(1000 / speed);
    }
    public int delayMillis() { return clock.getDelay(); }
    public boolean loaded() { return comparison != null; }
    public boolean historical() { return historical; }
    public boolean playing() { return clock.isRunning(); }
    public boolean finished() { return loaded() && (historical || left.finished() && right.finished()); }
    public boolean canAdvance() { return loaded() && !historical && !finished(); }
    public View left() { return left.view(historical); }
    public View right() { return right.view(historical); }

    public void clear() {
        clock.stop(); comparison = null; left = null; right = null; historical = false; position = 0; changed.run();
    }
    @Override public void close() { clock.stop(); }
}
