package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.execution.BatchPlan;
import edu.nyu.cs6103.maze.execution.ExperimentService;
import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.planning.RoutePlanner;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.SearchOptions;
import java.awt.Container;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class WaypointPanelTest {
    @TempDir Path directory;
    private final List<VisualizerPanel> panels = new ArrayList<>();
    @AfterEach void close() throws Exception { edt(() -> { panels.forEach(VisualizerPanel::close); return null; }); }

    @Test void mouseAndCoordinateEditingReorderMoveRemoveAndLimitPoints() throws Exception {
        var panel = open(); var view = panel.waypointPanel;
        edt(() -> {
            weighted(panel); panel.tabs.setSelectedComponent(view); view.grid.setSize(510, 420);
            clickCell(view.grid, panel, new Cell(0, 1));
            view.row.setValue(0); view.column.setValue(3); click(view.add);
            assertEquals(List.of(new Cell(0, 1), new Cell(0, 3)), view.waypoints());
            click(view.up); assertEquals(new Cell(0, 3), view.points.get(0));
            click(view.down); assertEquals(new Cell(0, 3), view.points.get(1));
            view.column.setValue(4); click(view.replace); assertEquals(new Cell(0, 4), view.points.get(1));
            click(view.remove); assertEquals(1, view.points.size());
            for (int i = 0; i < 7; i++) { view.addPoint(new Cell(0, 1)); }
            assertFalse(view.add.isEnabled()); view.addPoint(new Cell(0, 2));
            assertEquals(8, view.points.size()); assertTrue(view.message.getText().contains("Maximum 8"));
            assertTrue(view.grid.getToolTipText(mouse(view.grid, panel, new Cell(0, 1), MouseEvent.MOUSE_MOVED)).contains("Waypoints 1, 2, 3"));
            click(view.clear); assertTrue(view.waypoints().isEmpty()); return null;
        });
    }

    @Test void bothAlgorithmsShowCompleteAndSelectedSegmentsWithoutBreakingComparison() throws Exception {
        var panel = open(); var view = panel.waypointPanel;
        edt(() -> { weighted(panel); view.addPoint(new Cell(0, 1)); view.addPoint(new Cell(0, 3)); click(view.plan); return null; });
        await(() -> view.result != null);
        edt(() -> {
            assertEquals(6, view.result.pathCost().orElseThrow()); assertEquals(3, view.segmentModel.getRowCount());
            assertTrue(view.message.getText().startsWith("Complete route: 6 moves / cost 6"));
            assertFalse(panel.saveButton.isEnabled()); assertFalse(panel.playButton.isEnabled());
            view.segments.setRowSelectionInterval(1, 1); assertEquals(1, view.segments.getSelectedRow());
            click(view.all); assertEquals(-1, view.segments.getSelectedRow());
            render(panel, "ordered-route.png", 1240, 850);
            view.algorithm.setSelectedItem(Algorithm.DIJKSTRA); assertNull(view.result); click(view.plan); return null;
        });
        await(() -> view.result != null);
        edt(() -> { assertEquals(6, view.result.pathCost().orElseThrow()); click(panel.compareButton); return null; });
        await(() -> panel.comparison != null);
        edt(() -> { assertNull(view.result); assertTrue(panel.playButton.isEnabled()); assertTrue(panel.saveButton.isEnabled()); return null; });
    }

    @Test void unreachableLaterLegHasNoTotalsAndUnattemptedLegsAreLabelled() throws Exception {
        var panel = open(); var view = panel.waypointPanel;
        edt(() -> {
            weighted(panel); panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.WALL);
            for (int r = 0; r < 3; r++) { panel.paintCell(new Cell(r, 3)); }
            view.addPoint(new Cell(0, 1)); view.addPoint(new Cell(0, 4)); click(view.plan); return null;
        });
        await(() -> view.result != null);
        edt(() -> {
            assertTrue(view.result.pathCost().isEmpty()); assertTrue(view.message.getText().contains("leg 2 is unreachable"));
            assertEquals("FOUND", view.segmentModel.getValueAt(0, 3));
            assertEquals("NO_PATH", view.segmentModel.getValueAt(1, 3));
            assertEquals("NOT RUN", view.segmentModel.getValueAt(2, 3));
            assertEquals("—", view.segmentModel.getValueAt(1, 5));
            view.segments.setRowSelectionInterval(2, 2); // No fabricated route for the unattempted leg.
            render(panel, "ordered-route-unreachable.png", 1000, 680); return null;
        });
    }

    @Test void terrainEditsInvalidateAndWallsPrunePointsWhileReplacementsClearThem() throws Exception {
        var panel = open(); var view = panel.waypointPanel;
        edt(() -> { weighted(panel); view.addPoint(new Cell(0, 1)); view.addPoint(new Cell(0, 3)); click(view.plan); return null; });
        await(() -> view.result != null);
        edt(() -> {
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.MUD); panel.paintCell(new Cell(0, 1));
            assertNull(view.result); assertEquals(2, view.points.size());
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.WALL); panel.paintCell(new Cell(0, 1));
            assertEquals(List.of(new Cell(0, 3)), view.waypoints()); assertTrue(view.message.getText().contains("covered by walls"));
            view.addPoint(new Cell(0, 1)); assertEquals(1, view.points.size()); assertTrue(view.message.getText().contains("walls"));
            click(panel.undoButton); assertTrue(view.points.isEmpty());
            view.addPoint(new Cell(0, 1)); click(panel.presetButton); assertTrue(view.points.isEmpty()); return null;
        });
    }

    @Test void emptyAndRepeatedWaypointsSupportZeroCostCoincidentEndpoints() throws Exception {
        var panel = open(); var view = panel.waypointPanel;
        edt(() -> { panel.rows.setValue(1); panel.columns.setValue(1); click(panel.clearButton); click(view.plan); return null; });
        await(() -> view.result != null);
        edt(() -> {
            assertEquals(0, view.result.pathCost().orElseThrow()); assertEquals(1, view.segmentModel.getRowCount());
            view.addPoint(new Cell(0, 0)); view.addPoint(new Cell(0, 0)); click(view.plan); return null;
        });
        await(() -> view.result != null);
        edt(() -> { assertEquals(3, view.segmentModel.getRowCount()); assertEquals(0, view.result.pathLength().orElseThrow()); return null; });
    }

    @Test void cancellationAndEditingSuppressDelayedSuccessAndError() throws Exception {
        for (boolean failLate : List.of(false, true)) {
            var entered = new CountDownLatch(1); var release = new CountDownLatch(1); var returned = new CountDownLatch(1);
            var service = new ExperimentService(SwingUtilities::invokeLater, (request, options) -> {
                entered.countDown(); ignoreInterruptsUntil(release);
                try {
                    if (failLate) { throw new IllegalStateException("old failure"); }
                    return new RoutePlanner().plan(request, SearchOptions.metricsOnly());
                } finally { returned.countDown(); }
            });
            var panel = edt(() -> new VisualizerPanel(directory.resolve("late-" + failLate + ".db"), BatchPlan::generate, service));
            panels.add(panel); var view = panel.waypointPanel;
            await(() -> panel.refreshButton.isEnabled());
            try {
                edt(() -> { click(view.plan); return null; }); assertTrue(entered.await(5, TimeUnit.SECONDS));
                edt(() -> {
                    assertFalse(panel.compareButton.isEnabled()); assertFalse(panel.batchButton.isEnabled());
                    assertTrue(view.cancel.isEnabled());
                    if (failLate) { view.addPoint(new Cell(0, 1)); } else { click(view.cancel); }
                    return null;
                });
                await(() -> view.plan.isEnabled() && view.message.getText().startsWith(failLate ? "Waypoints updated" : "Route cancelled"));
                edt(() -> { view.addPoint(new Cell(0, 0)); return null; });
                release.countDown(); assertTrue(returned.await(5, TimeUnit.SECONDS));
                edt(() -> { assertNull(view.result); assertTrue(view.message.getText().startsWith("Waypoints updated")); return null; });
            } finally { release.countDown(); }
        }
    }

    @Test void plannerErrorsRemainVisibleAndRetrySucceeds() throws Exception {
        var calls = new AtomicInteger();
        var service = new ExperimentService(SwingUtilities::invokeLater, (request, options) -> {
            if (calls.getAndIncrement() == 0) { throw new IllegalStateException("controlled failure"); }
            return new RoutePlanner().plan(request, options);
        });
        var panel = edt(() -> new VisualizerPanel(directory.resolve("error.db"), BatchPlan::generate, service)); panels.add(panel);
        await(() -> panel.refreshButton.isEnabled());
        var view = panel.waypointPanel;
        edt(() -> { click(view.plan); return null; }); await(() -> view.message.getText().contains("controlled failure"));
        edt(() -> { assertNull(view.result); click(view.plan); return null; }); await(() -> view.result != null);
        edt(() -> { assertTrue(view.message.getText().startsWith("Complete route")); return null; });
    }

    @Test void batchPreparationDisablesAllRouteEditingUntilCancelled() throws Exception {
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
        var panel = edt(() -> new VisualizerPanel(directory.resolve("batch.db"), (plan, cancelled) -> {
            entered.countDown(); ignoreInterruptsUntil(release); return plan.generate(() -> false);
        })); panels.add(panel); var view = panel.waypointPanel;
        await(() -> panel.refreshButton.isEnabled());
        try {
            edt(() -> { click(panel.configuredBatchButton); return null; }); assertTrue(entered.await(5, TimeUnit.SECONDS));
            edt(() -> {
                assertFalse(view.plan.isEnabled()); assertFalse(view.add.isEnabled()); assertFalse(view.algorithm.isEnabled());
                view.addPoint(new Cell(0, 0)); assertTrue(view.points.isEmpty()); click(panel.cancelButton);
                assertTrue(view.plan.isEnabled()); assertTrue(view.add.isEnabled()); return null;
            });
        } finally { release.countDown(); }
    }

    @Test void maximumGridRendersAtMinimumWindowSizeAndClosedPanelCannotStartWork() throws Exception {
        var panel = open(); var view = panel.waypointPanel;
        edt(() -> {
            panel.rows.setValue(51); panel.columns.setValue(51); click(panel.clearButton);
            view.addPoint(new Cell(0, 50)); view.addPoint(new Cell(50, 0)); click(view.plan); return null;
        });
        await(() -> view.result != null);
        edt(() -> {
            render(panel, "ordered-route-maximum.png", 1000, 680);
            assertTrue(view.grid.getWidth() > 200); assertTrue(view.grid.getHeight() > 100);
            panel.close(); assertFalse(view.plan.isEnabled()); assertFalse(view.add.isEnabled());
            view.addPoint(new Cell(1, 1)); assertEquals(2, view.points.size()); return null;
        });
    }

    @Test void optimizedOrderComparesCostsWithoutReplacingManualListAndSwitchesPaths() throws Exception {
        var panel = open(); var view = panel.waypointPanel;
        var original = List.of(new Cell(0, 3), new Cell(0, 1));
        edt(() -> {
            weighted(panel); original.forEach(view::addPoint); view.mode.setSelectedIndex(1); click(view.plan); return null;
        });
        await(() -> view.optimization != null);
        edt(() -> {
            assertEquals(original, view.waypoints()); assertEquals(List.of(1, 0), view.optimization.waypointOrder());
            assertEquals(6, view.result.pathCost().orElseThrow());
            assertTrue(view.message.getText().contains("Original cost 10 · optimized cost 6 · saved 4"));
            assertEquals("Optimized: S → #2 → #1 → G", view.visitOrder.getText());
            assertEquals("(0, 1)", view.segmentModel.getValueAt(0, 2));
            click(view.finishButton);
            render(panel, "optimized-route.png", 1220, 800);
            view.segments.setRowSelectionInterval(1, 1); view.displayedRoute.setSelectedIndex(0);
            assertEquals(10, view.result.pathCost().orElseThrow()); assertEquals(-1, view.segments.getSelectedRow());
            assertEquals("Original: S → #1 → #2 → G", view.visitOrder.getText());
            assertEquals("(0, 3)", view.segmentModel.getValueAt(0, 2));
            assertTrue(view.message.getText().contains("Showing original"));
            view.displayedRoute.setSelectedIndex(1); render(panel, "optimized-route-minimum.png", 1000, 680);
            view.mode.setSelectedIndex(0); assertNull(view.result); assertNull(view.optimization);
            assertFalse(view.displayedRoute.isEnabled()); click(view.plan); return null;
        });
        await(() -> view.result != null);
        edt(() -> {
            assertEquals(10, view.result.pathCost().orElseThrow()); assertNull(view.optimization);
            assertEquals(original, view.waypoints()); return null;
        });
    }

    @Test void optimizationHandlesAlreadyOptimalNoPathAndEditInvalidation() throws Exception {
        var panel = open(); var view = panel.waypointPanel;
        edt(() -> { weighted(panel); view.mode.setSelectedIndex(1); click(view.plan); return null; });
        await(() -> view.optimization != null);
        edt(() -> {
            assertTrue(view.message.getText().contains("already optimal"));
            view.addPoint(new Cell(0, 1)); assertNull(view.optimization); assertFalse(view.displayedRoute.isEnabled());
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.WALL);
            for (int r = 0; r < 3; r++) panel.paintCell(new Cell(r, 3));
            click(view.plan); return null;
        });
        await(() -> view.optimization != null);
        edt(() -> {
            assertTrue(view.message.getText().contains("unreachable")); assertTrue(view.optimization.savings().isEmpty());
            assertFalse(view.displayedRoute.isEnabled()); assertTrue(view.result.pathCost().isEmpty()); return null;
        });
    }

    @Test void routePlaybackControlsMatchComparisonAndRenderRecordedSearch() throws Exception {
        var panel = open(); var view = panel.waypointPanel;
        edt(() -> { weighted(panel); view.addPoint(new Cell(0, 3)); view.addPoint(new Cell(0, 1)); click(view.plan); return null; });
        await(() -> view.result != null);
        edt(() -> {
            assertEquals(0, view.playback.position()); assertTrue(view.playButton.isEnabled());
            assertEquals(panel.playButton.getText(), view.playButton.getText());
            assertEquals(panel.stepButton.getText(), view.stepButton.getText());
            view.speed.setValue(100); assertEquals(10, view.playback.delayMillis());
            click(view.playButton); assertEquals("Pause", view.playButton.getText());
            view.playback.tick(); assertEquals(1, view.timeline.getValue());
            click(view.playButton); assertFalse(view.playback.playing());
            click(view.stepButton); assertEquals(2, view.playback.position());
            int boundary = view.result.segments().getFirst().steps().size();
            view.timeline.setValue(boundary + 1); assertEquals(1, view.playback.leg());
            assertTrue(view.timelineLabel.getText().contains("Leg 2/3"));
            assertEquals(1, view.playback.view().processed()); assertFalse(view.playback.playing());
            render(panel, "route-search-replay.png", 1240, 850);
            render(panel, "route-search-replay-minimum.png", 1000, 680);
            var displayedResult = view.result; int replayPosition = view.playback.position();
            click(view.playButton);
            panel.showAllCosts.doClick(0);
            assertTrue(panel.leftGrid.isShowingAllCosts()); assertTrue(panel.rightGrid.isShowingAllCosts());
            assertTrue(view.grid.isShowingAllCosts()); assertTrue(view.playback.playing());
            assertSame(displayedResult, view.result); assertEquals(replayPosition, view.playback.position());
            render(panel, "route-all-costs.png", 1240, 850);
            render(panel, "route-all-costs-minimum.png", 1000, 680);
            panel.showAllCosts.doClick(0); assertFalse(view.grid.isShowingAllCosts());
            assertSame(displayedResult, view.result); click(view.playButton);
            for (var control : List.of(view.playButton, view.stepButton, view.resetButton, view.finishButton, view.speedLabel, view.timelineLabel, panel.showAllCosts)) {
                var bounds = SwingUtilities.convertRectangle(control.getParent(), control.getBounds(), panel);
                assertTrue(bounds.x >= 0 && bounds.x + bounds.width <= panel.getWidth(), control.toString());
                assertTrue(bounds.y >= 0 && bounds.y + bounds.height <= panel.getHeight());
            }
            click(view.finishButton); assertTrue(view.playback.finished()); assertFalse(view.playButton.isEnabled());
            click(view.all);
            assertTrue(view.timelineLabel.getText().startsWith("Result view"));
            click(view.resetButton); assertEquals(0, view.playback.position()); assertTrue(view.playButton.isEnabled());
            click(view.playButton); panel.tabs.setSelectedIndex(0); assertFalse(view.playback.playing());
            panel.tabs.setSelectedComponent(view); click(view.playButton); view.addPoint(new Cell(2, 0));
            assertFalse(view.playback.loaded()); assertFalse(view.playback.playing()); assertFalse(view.timeline.isEnabled());
            return null;
        });
    }

    @Test void switchingOriginalOptimizedAndManualModesCannotKeepOldPlayback() throws Exception {
        var panel = open(); var view = panel.waypointPanel;
        edt(() -> {
            weighted(panel); view.addPoint(new Cell(0, 3)); view.addPoint(new Cell(0, 1));
            view.mode.setSelectedIndex(1); click(view.plan); return null;
        });
        await(() -> view.optimization != null);
        edt(() -> {
            click(view.playButton); view.playback.tick(); view.displayedRoute.setSelectedIndex(0);
            assertFalse(view.playback.playing()); assertEquals(0, view.playback.position());
            assertSame(view.optimization.original().orElseThrow().segments().getFirst(), view.playback.view().result());
            click(view.stepButton); assertEquals(1, view.playback.position());
            view.displayedRoute.setSelectedIndex(1); assertEquals(0, view.playback.position());
            assertSame(view.optimization.optimized().orElseThrow().segments().getFirst(), view.playback.view().result());
            click(view.playButton); view.mode.setSelectedIndex(0);
            assertFalse(view.playback.loaded()); assertFalse(view.playback.playing()); assertNull(view.result);
            click(view.plan); return null;
        });
        await(() -> view.result != null);
        edt(() -> {
            click(view.playButton); panel.close(); assertFalse(view.playback.playing()); assertFalse(view.playback.loaded());
            assertFalse(view.playButton.isEnabled()); return null;
        });
    }

    @Test void unreachableRouteCanReplayFailureButNeverUnattemptedLegs() throws Exception {
        var panel = open(); var view = panel.waypointPanel;
        edt(() -> {
            weighted(panel); panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.WALL);
            for (int r = 0; r < 3; r++) panel.paintCell(new Cell(r, 3));
            view.addPoint(new Cell(0, 1)); view.addPoint(new Cell(0, 4)); click(view.plan); return null;
        });
        await(() -> view.result != null);
        edt(() -> {
            click(view.playButton); view.playback.finish();
            assertEquals(1, view.playback.leg()); assertTrue(view.timelineLabel.getText().contains("NO_PATH"));
            assertFalse(view.playButton.isEnabled()); assertTrue(view.result.pathCost().isEmpty());
            assertEquals("NOT RUN", view.segmentModel.getValueAt(2, 3));
            view.timeline.setValue(1); assertEquals(0, view.playback.leg()); assertTrue(view.playButton.isEnabled());
            return null;
        });
    }

    private VisualizerPanel open() throws Exception {
        var panel = edt(() -> new VisualizerPanel(directory.resolve("history.db"))); panels.add(panel);
        await(() -> panel.refreshButton.isEnabled()); return panel;
    }
    private static void weighted(VisualizerPanel panel) { panel.presetChoice.setSelectedIndex(2); click(panel.presetButton); }
    private static void click(JButton button) { assertTrue(button.isEnabled(), button.getText()); button.doClick(0); }
    private static void clickCell(GridPanel grid, VisualizerPanel panel, Cell cell) {
        grid.dispatchEvent(mouse(grid, panel, cell, MouseEvent.MOUSE_PRESSED));
        grid.dispatchEvent(mouse(grid, panel, cell, MouseEvent.MOUSE_RELEASED));
    }
    private static MouseEvent mouse(GridPanel grid, VisualizerPanel panel, Cell cell, int id) {
        int size = Math.min((grid.getWidth() - 24) / panel.model.columns(), (grid.getHeight() - 24) / panel.model.rows());
        int x = (grid.getWidth() - size * panel.model.columns()) / 2 + cell.column() * size + size / 2;
        int y = (grid.getHeight() - size * panel.model.rows()) / 2 + cell.row() * size + size / 2;
        return new MouseEvent(grid, id, 0, 0, x, y, 1, false, MouseEvent.BUTTON1);
    }
    private static <T> T edt(Callable<T> work) throws Exception {
        var task = new FutureTask<>(work); SwingUtilities.invokeAndWait(task); return task.get(5, TimeUnit.SECONDS);
    }
    private static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) { if (edt(condition::getAsBoolean)) { return; } Thread.sleep(10); }
        fail("UI did not reach expected state");
    }
    private static void ignoreInterruptsUntil(CountDownLatch release) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            try { if (release.await(20, TimeUnit.MILLISECONDS)) { return; } } catch (InterruptedException ignored) { }
        }
        throw new IllegalStateException("Worker not released");
    }
    private static void render(VisualizerPanel panel, String name, int width, int height) throws Exception {
        panel.setSize(width, height); layout(panel);
        assertTrue(panel.waypointPanel.grid.getHeight() > 100, "Map must remain visible below the header and status area");
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB); var g = image.createGraphics();
        try { panel.paint(g); } finally { g.dispose(); }
        ImageIO.write(image, "png", Files.createDirectories(Path.of("target", "test-artifacts")).resolve(name).toFile());
    }
    private static void layout(Container parent) {
        parent.doLayout(); for (var child : parent.getComponents()) { if (child instanceof Container container) { layout(container); } }
    }
}
