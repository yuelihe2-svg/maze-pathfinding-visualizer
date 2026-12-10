package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.planning.RouteResult;
import java.util.List;
import javax.swing.Timer;

/** EDT-owned sequential replay of recorded searches, not animation along a guessed path. */
final class RoutePlayback implements AutoCloseable {
    private final Runnable changed;
    private final Timer clock;
    private RouteResult route;
    private ComparisonPlayback.Cursor cursor;
    private int position, leg;

    RoutePlayback(Runnable changed) {
        this.changed = changed;
        clock = new Timer(50, event -> tick()); clock.setCoalesce(true);
    }

    void load(RouteResult route) {
        clear();
        if (route.segments().isEmpty() || route.segments().stream().anyMatch(s -> s.steps().size() != s.exploredCells())) {
            throw new IllegalArgumentException("Route replay requires captured search traces");
        }
        this.route = route; reset();
    }

    void reset() {
        clock.stop(); position = 0; leg = 0;
        cursor = loaded() ? new ComparisonPlayback.Cursor(route.segments().getFirst(), route.request().segmentStart(0)) : null;
        changed.run();
    }

    void play() { if (canAdvance()) { clock.start(); changed.run(); } }
    void pause() { clock.stop(); changed.run(); }
    void step() { clock.stop(); if (canAdvance()) advance(); changed.run(); }
    void tick() {
        if (!clock.isRunning()) return;
        if (canAdvance()) advance();
        if (!canAdvance()) clock.stop();
        changed.run();
    }
    private void advance() {
        while (cursor.finished() && leg < route.segments().size() - 1) {
            leg++;
            cursor = new ComparisonPlayback.Cursor(route.segments().get(leg), route.request().segmentStart(leg));
        }
        cursor.step(); position++;
    }

    /** Position is the number of processed cells across all attempted segments. Seeking pauses. */
    void seek(int step) {
        if (!loaded()) return;
        if (step < 0 || step > totalSteps()) throw new IllegalArgumentException("Replay step is outside the route trace");
        clock.stop();
        if (step < position) {
            position = 0; leg = 0;
            cursor = new ComparisonPlayback.Cursor(route.segments().getFirst(), route.request().segmentStart(0));
        }
        while (position < step) advance();
        changed.run();
    }
    void finish() { if (loaded()) seek(totalSteps()); }
    void setStepsPerSecond(int speed) {
        if (speed < 1 || speed > 100) throw new IllegalArgumentException("Speed must be 1-100 steps/s");
        clock.setDelay(1000 / speed); clock.setInitialDelay(1000 / speed);
    }
    int delayMillis() { return clock.getDelay(); }
    int position() { return position; }
    int leg() { return leg; }
    int totalSteps() { return loaded() ? route.segments().stream().mapToInt(s -> s.steps().size()).sum() : 0; }
    boolean loaded() { return route != null; }
    boolean playing() { return clock.isRunning(); }
    boolean finished() { return loaded() && position == totalSteps(); }
    boolean canAdvance() { return loaded() && !finished(); }
    ComparisonPlayback.View view() { return cursor.view(false); }
    List<List<Cell>> completedPaths() { return route.segments().subList(0, leg).stream().map(s -> s.path()).toList(); }
    void clear() { clock.stop(); route = null; cursor = null; position = 0; leg = 0; changed.run(); }
    @Override public void close() { clear(); }
}
