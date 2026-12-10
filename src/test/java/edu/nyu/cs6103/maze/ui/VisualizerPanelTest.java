package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.execution.ComparisonResult;
import edu.nyu.cs6103.maze.execution.BatchPlan;
import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import edu.nyu.cs6103.maze.model.SampleMaps;
import edu.nyu.cs6103.maze.persistence.ComparisonRepository;
import edu.nyu.cs6103.maze.search.Algorithm;
import java.awt.Container;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(20)
class VisualizerPanelTest {
    @TempDir Path directory;
    final List<VisualizerPanel> panels = new ArrayList<>();
    @AfterEach void closePanels() throws Exception { edt(() -> { panels.forEach(VisualizerPanel::close); return null; }); }

    @Test void completeComparisonPlaybackSaveReopenLoadAndRerunWorkflow() throws Exception {
        Path database = directory.resolve("workflow.db");
        var panel = open(database); compareWeighted(panel);
        edt(() -> {
            assertFalse(panel.playback.playing()); click(panel.stepButton);
            assertEquals(1, panel.playback.left().processed()); assertEquals(1, panel.playback.right().processed());
            click(panel.playButton); assertTrue(panel.playback.playing()); click(panel.playButton); assertFalse(panel.playback.playing());
            panel.speed.setValue(100); assertEquals(10, panel.playback.delayMillis());
            click(panel.resetButton); assertEquals(0, panel.playback.left().processed());
            click(panel.finishButton); assertTrue(panel.playback.finished());
            assertTrue(panel.leftMetrics.getText().contains("cost 16")); assertTrue(panel.rightMetrics.getText().contains("cost 6"));
            render(panel, "comparison.png"); panel.comparisonName.setText("Weighted acceptance"); click(panel.saveButton); return null;
        });
        await(() -> panel.historyModel.getRowCount() == 1 && !panel.saveButton.isEnabled());
        var original = new ComparisonRepository(database).load(1).orElseThrow();
        edt(() -> { panel.tabs.setSelectedIndex(1); render(panel, "history.png"); panel.close(); return null; });
        var reopened = open(database); await(() -> reopened.historyModel.getRowCount() == 1);
        edt(() -> { click(reopened.loadButton); return null; });
        await(() -> reopened.playback.historical());
        edt(() -> {
            assertEquals(original.comparison().snapshot(), reopened.model.snapshot());
            assertEquals(original.comparison(), reopened.comparison); assertFalse(reopened.playButton.isEnabled());
            assertFalse(reopened.timeline.isEnabled()); assertEquals("Rerun to enable replay", reopened.timelineLabel.getText());
            assertFalse(reopened.saveButton.isEnabled()); assertEquals("Rerun", reopened.compareButton.getText());
            click(reopened.rerunButton); return null;
        });
        await(() -> reopened.comparison != null && !reopened.playback.historical() && reopened.saveButton.isEnabled());
        edt(() -> { click(reopened.saveButton); return null; }); await(() -> reopened.historyModel.getRowCount() == 2);
        var repository = new ComparisonRepository(database);
        assertEquals(original, repository.load(1).orElseThrow()); assertEquals(original.mapVersionId(), repository.load(2).orElseThrow().mapVersionId());
        edt(() -> { click(reopened.batchButton); return null; }); await(() -> reopened.batchModel.getRowCount() == 12 && reopened.batchButton.isEnabled());
        edt(() -> { render(reopened, "batch.png"); return null; });
        assertEquals(2, repository.history(10, 0).size());
    }

    @Test void editsAndCancelInvalidateEvenResultsWaitingForEdt() throws Exception {
        var panel = open(directory.resolve("stale-search.db"));
        edt(() -> {
            panel.compare(); panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.GRASS); panel.paintCell(new Cell(0, 0));
            assertNull(panel.comparison); assertFalse(panel.playback.loaded());
            panel.compare(); click(panel.cancelButton); return null;
        });
        edt(() -> {
            assertNull(panel.comparison); assertFalse(panel.playback.loaded()); assertTrue(panel.status.getText().contains("cancelled"));
            assertEquals(3, panel.model.costAt(new Cell(0, 0))); assertTrue(panel.compareButton.isEnabled()); return null;
        });
    }

    @Test void draggingEitherGridIsOneUndoAndRedoRestoresTheWholeStroke() throws Exception {
        var panel = open(directory.resolve("undo-stroke.db"));
        edt(() -> {
            panel.setSize(1240, 800); layout(panel);
            var original = panel.model.snapshot(); assertFalse(panel.undoButton.isEnabled()); assertFalse(panel.redoButton.isEnabled());
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.GRASS);
            stroke(panel, panel.rightGrid, new Cell(0, 0), new Cell(0, 1), new Cell(0, 2));
            var painted = panel.model.snapshot();
            for (int column = 0; column < 3; column++) { assertEquals(3, painted.costAt(new Cell(0, column))); }
            click(panel.undoButton); assertEquals(original, panel.model.snapshot()); assertFalse(panel.undoButton.isEnabled());
            click(panel.redoButton); assertEquals(painted, panel.model.snapshot());
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.ERASER);
            stroke(panel, panel.leftGrid, new Cell(0, 0), new Cell(0, 1), new Cell(0, 2));
            assertEquals(original, panel.model.snapshot());
            click(panel.undoButton); assertEquals(painted, panel.model.snapshot());
            click(panel.undoButton); assertEquals(original, panel.model.snapshot()); return null;
        });
    }

    @Test void eraserUndoPreservesHiddenTerrainAndEndpointEdits() throws Exception {
        var panel = open(directory.resolve("eraser.db"));
        edt(() -> {
            Cell cell = new Cell(0, 0); var original = panel.model.snapshot();
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.MUD); panel.paintCell(cell);
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.WALL); panel.paintCell(cell);
            var wall = panel.model.snapshot(); assertEquals(5, wall.terrainCost(cell));
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.ERASER); panel.paintCell(cell);
            assertEquals(1, panel.model.costAt(cell)); assertEquals(1, panel.model.snapshot().terrainCost(cell));
            click(panel.undoButton); assertEquals(wall, panel.model.snapshot());
            click(panel.undoButton); assertEquals(5, panel.model.costAt(cell));
            click(panel.redoButton); assertEquals(wall, panel.model.snapshot());
            click(panel.redoButton); assertEquals(1, panel.model.costAt(cell));
            Cell start = panel.model.start(), goal = panel.model.goal();
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.MUD); panel.paintCell(start);
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.ERASER); panel.paintCell(start);
            assertEquals(start, panel.model.start()); assertEquals(goal, panel.model.goal()); assertEquals(1, panel.model.costAt(start));
            click(panel.undoButton); assertEquals(5, panel.model.costAt(start));
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.START); panel.paintCell(new Cell(1, 0));
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.GOAL); panel.paintCell(new Cell(1, 1));
            var moved = panel.model.snapshot(); click(panel.undoButton); assertEquals(goal, panel.model.goal());
            click(panel.undoButton); assertEquals(start, panel.model.start());
            click(panel.redoButton); click(panel.redoButton); assertEquals(moved, panel.model.snapshot());
            assertNotEquals(original, moved); return null;
        });
    }

    @Test void noOpAndRejectedEditsKeepRedoButNewEditsDiscardIt() throws Exception {
        var panel = open(directory.resolve("redo-branch.db"));
        edt(() -> {
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.GRASS); panel.paintCell(new Cell(0, 0));
            click(panel.undoButton);
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.ERASER); panel.paintCell(new Cell(0, 0));
            assertTrue(panel.redoButton.isEnabled()); assertFalse(panel.undoButton.isEnabled());
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.WALL); panel.paintCell(panel.model.start());
            assertTrue(panel.redoButton.isEnabled()); assertFalse(panel.undoButton.isEnabled());
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.MUD); panel.paintCell(new Cell(0, 1));
            assertFalse(panel.redoButton.isEnabled()); assertTrue(panel.undoButton.isEnabled());
            var key = javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_Z, java.awt.event.InputEvent.CTRL_DOWN_MASK);
            var action = panel.getInputMap(javax.swing.JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(key);
            panel.getActionMap().get(action).actionPerformed(new java.awt.event.ActionEvent(panel, 0, "undo"));
            assertEquals(1, panel.model.costAt(new Cell(0, 1))); assertTrue(panel.redoButton.isEnabled()); return null;
        });
    }

    @Test void mapReplacementCanBeUndoneAndGenerationMetadataIsRestored() throws Exception {
        var panel = open(directory.resolve("undo-generation.db"));
        var original = edt(() -> {
            var snapshot = panel.model.snapshot(); panel.rows.setValue(11); panel.columns.setValue(13);
            panel.seed.setText("42"); click(panel.generateButton); return snapshot;
        });
        await(() -> panel.generation == null && panel.model.snapshot().generationSettings().isPresent());
        edt(() -> {
            var generated = panel.model.snapshot(); click(panel.undoButton); assertEquals(original, panel.model.snapshot());
            assertEquals(original.rows(), panel.rows.getValue()); assertEquals(original.columns(), panel.columns.getValue());
            click(panel.redoButton); assertEquals(generated, panel.model.snapshot()); assertEquals("42", panel.seed.getText());
            click(panel.clearButton); assertTrue(panel.model.snapshot().generationSettings().isEmpty());
            click(panel.undoButton); assertEquals(generated, panel.model.snapshot());
            panel.presetChoice.setSelectedIndex(3); click(panel.presetButton); assertEquals(SampleMaps.unreachable(), panel.model.snapshot());
            click(panel.undoButton); assertEquals(generated, panel.model.snapshot()); return null;
        });
    }

    @Test void undoCancelsGenerationAndRejectsItsLateResult() throws Exception {
        var panel = open(directory.resolve("undo-cancel.db")); var done = new CountDownLatch(1);
        var original = edt(() -> {
            var snapshot = panel.model.snapshot(); panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.GRASS); panel.paintCell(new Cell(0, 0));
            panel.rows.setValue(51); panel.columns.setValue(51); click(panel.generateButton);
            panel.generation.addPropertyChangeListener(event -> {
                if (event.getNewValue() == javax.swing.SwingWorker.StateValue.DONE) { done.countDown(); }
            });
            click(panel.undoButton); assertNull(panel.generation); assertEquals(snapshot, panel.model.snapshot()); return snapshot;
        });
        assertTrue(done.await(5, TimeUnit.SECONDS));
        edt(() -> { assertEquals(original, panel.model.snapshot()); assertTrue(panel.redoButton.isEnabled()); return null; });
    }

    @Test void timelineSeeksPausesResumesAndClearsAfterEditingOrUndo() throws Exception {
        var panel = open(directory.resolve("timeline.db")); compareWeighted(panel);
        edt(() -> {
            int total = Math.max(panel.comparison.left().steps().size(), panel.comparison.right().steps().size());
            assertTrue(panel.timeline.isEnabled()); assertEquals(total, panel.timeline.getMaximum());
            click(panel.stepButton); assertEquals(1, panel.timeline.getValue());
            click(panel.playButton); panel.timeline.setValueIsAdjusting(true); panel.timeline.setValue(total);
            panel.timeline.setValueIsAdjusting(false);
            assertFalse(panel.playback.playing()); assertTrue(panel.playback.finished());
            assertTrue(panel.leftMetrics.getText().contains("cost 16")); assertTrue(panel.rightMetrics.getText().contains("cost 6"));
            panel.timeline.setValue(1); assertEquals(1, panel.playback.left().processed()); assertEquals(1, panel.playback.right().processed());
            assertTrue(panel.playButton.isEnabled()); assertFalse(panel.playback.finished());
            assertEquals("Step 1 / " + total, panel.timelineLabel.getText());
            click(panel.stepButton); assertEquals(2, panel.timeline.getValue());
            click(panel.finishButton); assertEquals(total, panel.timeline.getValue());
            click(panel.resetButton); assertEquals(0, panel.timeline.getValue());
            click(panel.playButton); click(panel.undoButton);
            assertNull(panel.comparison); assertFalse(panel.playback.loaded()); assertFalse(panel.playback.playing());
            assertFalse(panel.timeline.isEnabled()); assertEquals(0, panel.timeline.getMaximum()); assertEquals(0, panel.timeline.getValue());
            click(panel.redoButton); assertFalse(panel.timeline.isEnabled()); return null;
        });
    }

    @Test void lateHistoryLoadCannotReplaceAnEditedMap() throws Exception {
        Path database = directory.resolve("stale-load.db"); seedHistory(database, 1);
        var panel = open(database); await(() -> panel.historyModel.getRowCount() == 1);
        GridSnapshot edited = edt(() -> {
            click(panel.loadButton); panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.GRASS); panel.paintCell(new Cell(0, 0));
            return panel.model.snapshot();
        });
        panel.history.history(1, 0).get(5, TimeUnit.SECONDS); // The earlier read and its EDT delivery are already queued.
        edt(() -> { assertEquals(edited, panel.model.snapshot()); assertNull(panel.comparison); assertFalse(panel.playback.historical()); return null; });
    }

    @Test void saveCapturesItsOwnMapAndCannotOverwriteNewViewStatus() throws Exception {
        Path database = directory.resolve("save-edit.db"); var panel = open(database); compareWeighted(panel);
        GridSnapshot saved = edt(() -> {
            var snapshot = panel.model.snapshot(); click(panel.saveButton);
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.GRASS); panel.paintCell(new Cell(0, 0)); return snapshot;
        });
        await(() -> panel.historyModel.getRowCount() == 1);
        assertEquals(saved, new ComparisonRepository(database).load(1).orElseThrow().comparison().snapshot());
        edt(() -> { assertTrue(panel.status.getText().startsWith("Map edited")); assertNull(panel.comparison); return null; });
    }

    @Test void seededGenerationAndGridLimitsAreAvailableThroughControls() throws Exception {
        var panel = open(directory.resolve("generator.db"));
        edt(() -> { panel.rows.setValue(51); panel.columns.setValue(51); panel.seed.setText("-42"); click(panel.generateButton); return null; });
        await(() -> panel.generateButton.isEnabled() && panel.model.snapshot().generationSettings().isPresent());
        GridSnapshot first = edt(() -> { render(panel, "maximum-grid.png"); return panel.model.snapshot(); });
        assertEquals(51, first.rows()); assertEquals(-42, first.generationSettings().orElseThrow().seed());
        edt(() -> { click(panel.generateButton); return null; }); await(() -> panel.generateButton.isEnabled());
        edt(() -> {
            assertEquals(first, panel.model.snapshot()); panel.seed.setText("invalid"); click(panel.generateButton);
            assertEquals(first, panel.model.snapshot()); assertTrue(panel.status.getText().startsWith("Check dimensions"));
            panel.rows.setValue(1); panel.columns.setValue(1); click(panel.clearButton); panel.compare(); return null;
        });
        await(() -> panel.comparison != null);
        edt(() -> { click(panel.finishButton); assertEquals(0, panel.comparison.left().pathCost().orElseThrow()); assertEquals(panel.model.start(), panel.model.goal()); return null; });
    }

    @Test void duplicateAlgorithmsNoPathAndBatchConflictsHaveVisibleStates() throws Exception {
        var panel = open(directory.resolve("controls.db"));
        edt(() -> {
            panel.rightChoice.setSelectedItem(Algorithm.BFS); assertFalse(panel.compareButton.isEnabled());
            panel.rightChoice.setSelectedItem(Algorithm.ASTAR); panel.presetChoice.setSelectedIndex(3); click(panel.presetButton); panel.compare(); return null;
        });
        await(() -> panel.comparison != null);
        edt(() -> {
            click(panel.finishButton); assertTrue(panel.leftMetrics.getText().contains("NO_PATH")); assertTrue(panel.leftMetrics.getText().contains("cost —"));
            GridSnapshot before = panel.model.snapshot(); click(panel.batchButton);
            assertFalse(panel.compareButton.isEnabled()); assertFalse(panel.brushChoice.isEnabled()); assertFalse(panel.loadButton.isEnabled());
            assertFalse(panel.undoButton.isEnabled()); assertFalse(panel.redoButton.isEnabled()); assertFalse(panel.timeline.isEnabled());
            panel.paintCell(new Cell(0, 0)); assertEquals(before, panel.model.snapshot()); click(panel.cancelButton); return null;
        });
        await(() -> panel.batchModel.getRowCount() == 12 && panel.batchButton.isEnabled());
        edt(() -> {
            for (int row = 0; row < 12; row++) { assertNotEquals("Pending", panel.batchModel.getValueAt(row, 2)); }
            assertTrue(panel.brushChoice.isEnabled()); assertEquals(0, panel.historyModel.getRowCount()); return null;
        });
    }

    @Test void historyPaginatesAndUsesSortedSelection() throws Exception {
        Path database = directory.resolve("pages.db"); seedHistory(database, 27);
        var panel = open(database); await(() -> panel.historyModel.getRowCount() == 25);
        edt(() -> {
            assertTrue(panel.nextButton.isEnabled()); assertFalse(panel.previousButton.isEnabled());
            panel.historyTable.getRowSorter().toggleSortOrder(0);
            assertEquals(3L, panel.historyTable.getValueAt(0, 0), "IDs sort numerically, including two-digit IDs");
            click(panel.nextButton); return null;
        });
        await(() -> panel.historyModel.getRowCount() == 2 && panel.previousButton.isEnabled());
        edt(() -> {
            assertFalse(panel.nextButton.isEnabled());
            panel.historyTable.setRowSelectionInterval(0, 0); click(panel.loadButton); return null;
        });
        await(() -> panel.playback.historical());
        edt(() -> { assertTrue(panel.caption.getText().startsWith("History #1 ")); return null; });
    }

    @Test void databaseFailureDoesNotBlockComparisonAndRefreshCanRecover() throws Exception {
        Path database = Files.createDirectory(directory.resolve("not-a-file"));
        var panel = open(database); compareWeighted(panel);
        edt(() -> { assertFalse(panel.saveButton.isEnabled()); assertTrue(panel.historyMessage.getText().startsWith("History unavailable")); return null; });
        Files.delete(database);
        edt(() -> { click(panel.refreshButton); return null; }); await(() -> panel.saveButton.isEnabled());
        edt(() -> { click(panel.saveButton); return null; }); await(() -> panel.historyModel.getRowCount() == 1);
    }

    @Test void failedSaveKeepsComparisonForRetryAndLeavesNoPartialRecords() throws Exception {
        Path database = directory.resolve("retry.db"); var panel = open(database); compareWeighted(panel);
        sql(database, "CREATE TRIGGER fail_save BEFORE INSERT ON runs WHEN NEW.side = 1 BEGIN SELECT RAISE(ABORT, 'controlled GUI failure'); END");
        edt(() -> { click(panel.saveButton); return null; }); await(() -> panel.status.getText().startsWith("Could not save"));
        edt(() -> { assertNotNull(panel.comparison); assertTrue(panel.saveButton.isEnabled()); assertTrue(panel.playback.loaded()); return null; });
        assertTrue(new ComparisonRepository(database).history(10, 0).isEmpty());
        sql(database, "DROP TRIGGER fail_save");
        edt(() -> { click(panel.saveButton); return null; }); await(() -> panel.historyModel.getRowCount() == 1);
    }

    @Test void cancelledGenerationCannotReplaceTheNextPreset() throws Exception {
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1); var finished = new CountDownLatch(1);
        var panel = edt(() -> new VisualizerPanel(directory.resolve("cancel-generation.db"), BatchPlan::generate,
                new edu.nyu.cs6103.maze.execution.ExperimentService(), settings -> {
                    entered.countDown(); long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                    try {
                        while (System.nanoTime() < deadline) {
                            try {
                                if (release.await(20, TimeUnit.MILLISECONDS)) { return new edu.nyu.cs6103.maze.model.MazeGenerator().generate(settings); }
                            } catch (InterruptedException ignored) { /* Deliberately finish late despite cancellation. */ }
                        }
                        throw new IllegalStateException("Generation not released");
                    } finally { finished.countDown(); }
                }));
        panels.add(panel); await(() -> panel.refreshButton.isEnabled());
        try {
            var worker = edt(() -> { panel.rows.setValue(51); panel.columns.setValue(51); click(panel.generateButton); return panel.generation; });
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            edt(() -> { panel.presetChoice.setSelectedIndex(3); click(panel.presetButton); assertTrue(worker.isCancelled()); return null; });
            release.countDown(); assertTrue(finished.await(5, TimeUnit.SECONDS));
            edt(() -> { assertEquals(SampleMaps.unreachable(), panel.model.snapshot()); assertTrue(panel.generateButton.isEnabled()); return null; });
        } finally { release.countDown(); }
    }

    @Test void closingWindowDrainsAnAcceptedSaveWithoutLateUiUpdates() throws Exception {
        Path database = directory.resolve("close-save.db"); var panel = open(database); compareWeighted(panel);
        var drained = edt(() -> {
            click(panel.saveButton); var marker = panel.history.history(10, 0); panel.close(); return marker;
        });
        assertEquals(1, drained.get(5, TimeUnit.SECONDS).size());
        edt(() -> { assertFalse(panel.compareButton.isEnabled()); assertFalse(panel.saveButton.isEnabled()); assertFalse(panel.playback.playing()); return null; });
        assertEquals(SampleMaps.weightedDetour(), new ComparisonRepository(database).load(1).orElseThrow().comparison().snapshot());
    }

    @Test void controlsFitMinimumWindowAndBothGridInputsUseTheSameEditor() throws Exception {
        var panel = open(directory.resolve("layout.db"));
        edt(() -> {
            panel.setSize(1000, 680); layout(panel);
            for (var control : List.of(panel.rows, panel.columns, panel.seed, panel.randomSeedButton, panel.passages, panel.weighted,
                    panel.generateButton, panel.clearButton, panel.presetChoice, panel.presetButton, panel.brushChoice, panel.undoButton, panel.redoButton,
                    panel.leftChoice, panel.rightChoice, panel.compareButton, panel.cancelButton, panel.comparisonName,
                    panel.saveButton, panel.playButton, panel.stepButton, panel.resetButton, panel.finishButton, panel.speed, panel.timeline, panel.timelineLabel)) {
                assertTrue(control.getX() >= 0 && control.getY() >= 0);
                assertTrue(control.getX() + control.getWidth() <= control.getParent().getWidth(), control.toString());
                assertTrue(control.getY() + control.getHeight() <= control.getParent().getHeight(), control.toString());
            }
            panel.presetChoice.setSelectedIndex(2); click(panel.presetButton); layout(panel);
            panel.brushChoice.setSelectedItem(VisualizerPanel.Brush.GRASS);
            int size = Math.min((panel.rightGrid.getWidth() - 24) / 5, (panel.rightGrid.getHeight() - 24) / 3);
            int x = (panel.rightGrid.getWidth() - size * 5) / 2 + size / 2;
            int y = (panel.rightGrid.getHeight() - size * 3) / 2 + size / 2;
            panel.rightGrid.dispatchEvent(new java.awt.event.MouseEvent(panel.rightGrid, java.awt.event.MouseEvent.MOUSE_PRESSED,
                    0, 0, x, y, 1, false, java.awt.event.MouseEvent.BUTTON1));
            assertEquals(3, panel.model.costAt(new Cell(0, 0))); assertNull(panel.comparison);
            panel.tabs.setSelectedIndex(2); layout(panel);
            for (var control : List.of(panel.batchSizes, panel.batchSeeds, panel.batchPassages, panel.batchTerrain, panel.randomSeedCount,
                    panel.randomBatchSeedsButton, panel.configuredBatchButton, panel.batchButton, panel.exportBatchButton)) {
                assertTrue(control.getX() + control.getWidth() <= control.getParent().getWidth(), control.toString());
                assertTrue(control.getY() + control.getHeight() <= control.getParent().getHeight(), control.toString());
            }
            return null;
        });
    }

    @Test void randomSeedsGenerateReproducibleMapsAndConfiguredBatchExportsExactInputs() throws Exception {
        var panel = open(directory.resolve("configured.db"));
        long chosen = edt(() -> { click(panel.randomSeedButton); long value = Long.parseLong(panel.seed.getText()); click(panel.generateButton); return value; });
        await(() -> panel.generation == null);
        var map = edt(() -> panel.model.snapshot()); assertEquals(chosen, map.generationSettings().orElseThrow().seed());
        edt(() -> { click(panel.generateButton); return null; }); await(() -> panel.generation == null);
        assertEquals(map, edt(() -> panel.model.snapshot()));
        var seeds = edt(() -> {
            panel.batchSizes.setText("5,9x7"); panel.randomSeedCount.setValue(2); click(panel.randomBatchSeedsButton);
            panel.batchPassages.setText("0,0.25"); panel.batchTerrain.setSelectedItem(BatchPlan.Terrain.BOTH);
            var values = java.util.Arrays.stream(panel.batchSeeds.getText().split(",")).map(Long::parseLong).toList();
            assertEquals(2, new java.util.HashSet<>(values).size()); click(panel.configuredBatchButton);
            assertFalse(panel.randomSeedButton.isEnabled()); assertFalse(panel.randomBatchSeedsButton.isEnabled()); return values;
        });
        await(() -> panel.latestBatch != null && panel.latestBatch.finished() && panel.configuredBatchButton.isEnabled());
        var batch = edt(() -> panel.latestBatch); assertEquals(64, batch.runs().size());
        for (var run : batch.runs()) {
            var settings = run.snapshot().generationSettings().orElseThrow(); assertTrue(seeds.contains(settings.seed()));
            assertEquals(run.snapshot(), new edu.nyu.cs6103.maze.model.MazeGenerator().generate(settings));
        }
        edt(() -> {
            assertEquals(32, panel.summaryModel.getRowCount()); render(panel, "configured-batch.png");
            panel.batchViews.setSelectedIndex(1); render(panel, "batch-summary.png"); return null;
        });
        Path raw = directory.resolve("runs.csv"), summary = directory.resolve("summary.csv");
        edt(() -> { panel.exportBatch(raw, false); return null; }); await(() -> Files.exists(raw) && panel.exportBatchButton.isEnabled());
        assertEquals(65, Files.readAllLines(raw).size()); assertTrue(seeds.stream().allMatch(value -> {
            try { return Files.readString(raw).contains("\"" + value + "\""); } catch (Exception failure) { throw new AssertionError(failure); }
        }));
        edt(() -> { panel.exportBatch(summary, true); click(panel.batchButton); return null; });
        await(() -> Files.exists(summary) && panel.latestBatch.runs().size() == 12 && panel.exportBatchButton.isEnabled());
        assertEquals(33, Files.readAllLines(summary).size(), "Export captures the previous batch even when a new one starts");
        assertEquals(batch.runs().getFirst().snapshot().generationSettings().orElseThrow().seed(), seeds.getFirst());
    }

    @Test void invalidBatchAndCancelledPreparationPreservePreviousResults() throws Exception {
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1), done = new CountDownLatch(1);
        var panel = edt(() -> new VisualizerPanel(directory.resolve("prepare.db"), (plan, cancelled) -> {
            entered.countDown(); boolean waiting = true;
            while (waiting) {
                try { if (!release.await(5, TimeUnit.SECONDS)) { throw new IllegalStateException("Generator was not released"); } waiting = false; }
                catch (InterruptedException ignored) { /* Return a deliberately late success after cancellation. */ }
            }
            return plan.generate(() -> false);
        }));
        panels.add(panel); await(() -> panel.refreshButton.isEnabled());
        try {
            edt(() -> { click(panel.batchButton); return null; }); await(() -> panel.latestBatch != null && panel.latestBatch.finished());
            var previous = edt(() -> panel.latestBatch);
            edt(() -> {
                panel.batchSeeds.setText("1,1"); click(panel.configuredBatchButton);
                assertTrue(panel.status.getText().startsWith("Invalid batch:")); assertSame(previous, panel.latestBatch);
                panel.batchSeeds.setText("1,2,3"); click(panel.configuredBatchButton);
                panel.batchPreparation.addPropertyChangeListener(event -> {
                    if (event.getNewValue() == javax.swing.SwingWorker.StateValue.DONE) { done.countDown(); }
                }); return null;
            });
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            edt(() -> { click(panel.cancelButton); assertNull(panel.batchPreparation); assertTrue(panel.configuredBatchButton.isEnabled()); return null; });
            release.countDown(); assertTrue(done.await(5, TimeUnit.SECONDS));
            edt(() -> { assertSame(previous, panel.latestBatch); assertEquals(12, panel.batchModel.getRowCount()); assertTrue(panel.batchMessage.getText().startsWith("Preparation cancelled.")); return null; });
        } finally { release.countDown(); }
    }

    @Test void failedExportCanBeRetriedAndAcceptedExportFinishesOnClose() throws Exception {
        var panel = open(directory.resolve("export.db"));
        edt(() -> { click(panel.batchButton); return null; }); await(() -> panel.latestBatch != null && panel.latestBatch.finished());
        Path invalid = Files.createDirectory(directory.resolve("folder.csv")); Files.writeString(invalid.resolve("keep"), "keep");
        edt(() -> { panel.exportBatch(invalid, false); return null; });
        await(() -> panel.exportBatchButton.isEnabled() && panel.status.getText().startsWith("Could not export CSV:"));
        Path output = directory.resolve("after-close.csv");
        edt(() -> { panel.exportBatch(output, false); panel.close(); return null; }); await(() -> Files.exists(output));
        assertEquals(13, Files.readAllLines(output).size());
    }

    private VisualizerPanel open(Path database) throws Exception {
        var panel = edt(() -> new VisualizerPanel(database)); panels.add(panel); await(() -> panel.refreshButton.isEnabled()); return panel;
    }
    private static void compareWeighted(VisualizerPanel panel) throws Exception {
        edt(() -> { panel.presetChoice.setSelectedIndex(2); click(panel.presetButton); panel.compare(); return null; });
        await(() -> panel.comparison != null);
    }
    private static void click(JButton button) { assertTrue(button.isEnabled(), button.getText()); button.doClick(0); }
    private static void stroke(VisualizerPanel panel, GridPanel grid, Cell... cells) {
        int size = Math.min((grid.getWidth() - 24) / panel.model.columns(), (grid.getHeight() - 24) / panel.model.rows());
        int left = (grid.getWidth() - size * panel.model.columns()) / 2, top = (grid.getHeight() - size * panel.model.rows()) / 2;
        for (int index = 0; index < cells.length; index++) {
            var cell = cells[index]; int id = index == 0 ? java.awt.event.MouseEvent.MOUSE_PRESSED : java.awt.event.MouseEvent.MOUSE_DRAGGED;
            grid.dispatchEvent(new java.awt.event.MouseEvent(grid, id, 0, java.awt.event.InputEvent.BUTTON1_DOWN_MASK,
                    left + cell.column() * size + size / 2, top + cell.row() * size + size / 2, 1, false,
                    index == 0 ? java.awt.event.MouseEvent.BUTTON1 : java.awt.event.MouseEvent.NOBUTTON));
        }
        // A release outside the grid must still commit the whole captured stroke.
        grid.dispatchEvent(new java.awt.event.MouseEvent(grid, java.awt.event.MouseEvent.MOUSE_RELEASED, 0, 0,
                -1, -1, 1, false, java.awt.event.MouseEvent.BUTTON1));
    }
    private static <T> T edt(Callable<T> work) throws Exception {
        var task = new FutureTask<>(work); SwingUtilities.invokeAndWait(task); return task.get(5, TimeUnit.SECONDS);
    }
    private static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            if (edt(condition::getAsBoolean)) { return; } Thread.sleep(10);
        }
        fail("UI did not reach the expected state");
    }
    private static void seedHistory(Path database, int count) throws Exception {
        var map = SampleMaps.weightedDetour();
        var comparison = new ComparisonResult(1, Instant.now(), map, Algorithm.BFS.search(map), Algorithm.ASTAR.search(map));
        var repository = new ComparisonRepository(database);
        for (int index = 0; index < count; index++) { repository.save("Comparison " + (index + 1), comparison); }
    }
    private static void sql(Path database, String query) throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database); var statement = connection.createStatement()) { statement.execute(query); }
    }
    private static void render(VisualizerPanel panel, String name) throws Exception {
        panel.setSize(1240, 800); layout(panel);
        var image = new BufferedImage(1240, 800, BufferedImage.TYPE_INT_RGB); var graphics = image.createGraphics();
        try { panel.paint(graphics); } finally { graphics.dispose(); }
        Path output = Files.createDirectories(Path.of("target", "test-artifacts")); ImageIO.write(image, "png", output.resolve(name).toFile());
    }
    private static void layout(Container component) { component.doLayout(); for (var child : component.getComponents()) { if (child instanceof Container container) { layout(container); } } }
}
