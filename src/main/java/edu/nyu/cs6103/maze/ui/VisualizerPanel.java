package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.demo.DemoMaps;
import edu.nyu.cs6103.maze.execution.ComparisonResult;
import edu.nyu.cs6103.maze.execution.ExperimentService;
import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GenerationSettings;
import edu.nyu.cs6103.maze.model.GridModel;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import edu.nyu.cs6103.maze.model.MazeGenerator;
import edu.nyu.cs6103.maze.model.SampleMaps;
import edu.nyu.cs6103.maze.persistence.HistoryEntry;
import edu.nyu.cs6103.maze.persistence.HistoryService;
import edu.nyu.cs6103.maze.persistence.StoredComparison;
import edu.nyu.cs6103.maze.search.Algorithm;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import javax.swing.*;

/** EDT-owned desktop workflow; async callbacks never own mutable editor state. */
public final class VisualizerPanel extends JPanel implements AutoCloseable {
    enum Brush {
        WALL("Wall"), PLAIN("Plain · 1"), GRASS("Grass · 3"), MUD("Mud · 5"), START("Move start"), GOAL("Move goal");
        final String label;
        Brush(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }
    private static final int PAGE_SIZE = 25;
    final JComboBox<Algorithm> leftChoice = new JComboBox<>(Algorithm.values());
    final JComboBox<Algorithm> rightChoice = new JComboBox<>(Algorithm.values());
    final JComboBox<Brush> brushChoice = new JComboBox<>(Brush.values());
    final JComboBox<String> presetChoice = new JComboBox<>(new String[]{"Weighted demo", "Uniform open", "Weighted detour", "Unreachable"});
    final JSpinner rows = new JSpinner(new SpinnerNumberModel(9, 1, 51, 1));
    final JSpinner columns = new JSpinner(new SpinnerNumberModel(15, 1, 51, 1));
    final JTextField seed = new JTextField("2026", 10);
    final JSpinner passages = new JSpinner(new SpinnerNumberModel(0.15, 0.0, 1.0, 0.05));
    final JCheckBox weighted = new JCheckBox("Weighted terrain", true);
    final JButton generateButton = new JButton("Generate"), clearButton = new JButton("Empty grid"), presetButton = new JButton("Load preset");
    final JButton compareButton = new JButton("Compare"), cancelButton = new JButton("Cancel work");
    final JButton playButton = new JButton("Play"), stepButton = new JButton("Step"), resetButton = new JButton("Reset replay"), finishButton = new JButton("Show result");
    final JSlider speed = new JSlider(1, 100, 20);
    final JLabel speedLabel = new JLabel("20 steps/s");
    final JTextField comparisonName = new JTextField("Weighted comparison", 12);
    final JButton saveButton = new JButton("Save comparison"), batchButton = new JButton("Run preset batch");
    final JButton refreshButton = new JButton("Refresh"), loadButton = new JButton("Load selected"), rerunButton = new JButton("Rerun selected");
    final JButton previousButton = new JButton("Previous"), nextButton = new JButton("Next");
    final JLabel status = new JLabel("Edit either map, then compare two algorithms.");
    final JLabel caption = new JLabel("Both views share the same map. Moves charge the entered cell; the start is free.");
    final JLabel leftMetrics = new JLabel("Ready"), rightMetrics = new JLabel("Ready");
    final JLabel historyMessage = new JLabel("Opening history...");
    final JTextArea historyDetails = new JTextArea(4, 60);
    final HistoryTableModel historyModel = new HistoryTableModel();
    final JTable historyTable = new JTable(historyModel);
    final BatchTableModel batchModel = new BatchTableModel();
    final JTable batchTable = new JTable(batchModel);
    final JLabel batchMessage = new JLabel("Run all four algorithms on three fixed maps. Results stay in this session.");
    final JTabbedPane tabs = new JTabbedPane();
    final ExperimentService execution = new ExperimentService();
    final HistoryService history;
    final ComparisonPlayback playback;
    GridModel model = DemoMaps.weightedDetour();
    final GridPanel leftGrid = new GridPanel(model, this::paintCell), rightGrid = new GridPanel(model, this::paintCell);
    ComparisonResult comparison;
    SwingWorker<GridSnapshot, Void> generation;
    private long viewRevision, historyRevision;
    private int historyOffset;
    private boolean closed, computing, loading, saving, batchRunning, historyLoading, historyReady, hasNext, adjustingChoices, savedCurrent;

    public VisualizerPanel(Path database) {
        super(new BorderLayout(0, 10));
        history = new HistoryService(database);
        playback = new ComparisonPlayback(this::renderPlayback);
        ((JSpinner.DefaultEditor) rows.getEditor()).getTextField().setColumns(3);
        ((JSpinner.DefaultEditor) columns.getEditor()).getTextField().setColumns(3);
        passages.setEditor(new JSpinner.NumberEditor(passages, "0.00"));
        ((JSpinner.DefaultEditor) passages.getEditor()).getTextField().setColumns(4);
        rightChoice.setSelectedItem(Algorithm.ASTAR);
        setBorder(BorderFactory.createEmptyBorder(14, 18, 12, 18));
        setBackground(new Color(245, 247, 250));
        var header = new JPanel(); header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        var title = new JLabel("Maze Pathfinding Visualizer"); title.setFont(title.getFont().deriveFont(Font.BOLD, 23f));
        header.add(row(title));
        header.add(row(new JLabel("Rows"), rows, new JLabel("Columns"), columns, new JLabel("Seed"), seed,
                new JLabel("Extra passages"), passages, weighted, generateButton, clearButton));
        header.add(row(new JLabel("Preset"), presetChoice, presetButton, new JLabel("Brush"), brushChoice,
                new JLabel("S = start   G = goal   Terrain: plain 1 / grass 3 / mud 5")));
        header.add(row(new JLabel("Left"), leftChoice, new JLabel("Right"), rightChoice, compareButton, cancelButton,
                new JLabel("Name"), comparisonName, saveButton));
        add(header, BorderLayout.NORTH);

        var views = new JPanel(new GridLayout(1, 2, 14, 0));
        views.add(searchSide("Left algorithm", leftGrid, leftMetrics)); views.add(searchSide("Right algorithm", rightGrid, rightMetrics));
        var comparisonPanel = new JPanel(new BorderLayout(0, 8));
        comparisonPanel.setBorder(BorderFactory.createEmptyBorder(10, 8, 8, 8));
        comparisonPanel.add(caption, BorderLayout.NORTH); comparisonPanel.add(views, BorderLayout.CENTER);
        speed.setPreferredSize(new java.awt.Dimension(150, 28));
        var playbackFooter = new JPanel(new BorderLayout());
        playbackFooter.add(row(playButton, stepButton, resetButton, finishButton, new JLabel("Speed"), speed, speedLabel), BorderLayout.NORTH);
        playbackFooter.add(row(swatch("Frontier", new Color(250, 222, 141)), swatch("Explored", new Color(216, 234, 250)),
                swatch("Final path", new Color(48, 116, 191)), new JLabel("Outlined cell = current step. Hover for cell and route costs.")), BorderLayout.SOUTH);
        comparisonPanel.add(playbackFooter, BorderLayout.SOUTH); tabs.addTab("Comparison", comparisonPanel);

        var historyPanel = new JPanel(new BorderLayout(0, 8)); historyPanel.setBorder(BorderFactory.createEmptyBorder(10, 8, 8, 8));
        historyPanel.add(row(refreshButton, loadButton, rerunButton, previousButton, nextButton, historyMessage), BorderLayout.NORTH);
        historyTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION); historyTable.setAutoCreateRowSorter(true); historyTable.setRowHeight(27);
        historyTable.getColumnModel().getColumn(0).setPreferredWidth(45);
        historyTable.getColumnModel().getColumn(4).setPreferredWidth(250); historyTable.getColumnModel().getColumn(5).setPreferredWidth(250);
        historyPanel.add(tableScroll(historyTable), BorderLayout.CENTER);
        historyDetails.setEditable(false); historyDetails.setLineWrap(true); historyDetails.setWrapStyleWord(true);
        historyDetails.setText("Select a saved comparison to inspect its metrics and recorded algorithm versions.");
        var historyFooter = new JPanel(new BorderLayout(0, 4)); historyFooter.add(new JScrollPane(historyDetails), BorderLayout.CENTER);
        var location = new JLabel("Database: " + database.toAbsolutePath().normalize()); location.setToolTipText(location.getText());
        historyFooter.add(location, BorderLayout.SOUTH); historyPanel.add(historyFooter, BorderLayout.SOUTH); tabs.addTab("Saved comparisons", historyPanel);

        var batchPanel = new JPanel(new BorderLayout(0, 8)); batchPanel.setBorder(BorderFactory.createEmptyBorder(10, 8, 8, 8));
        batchPanel.add(row(batchButton, batchMessage), BorderLayout.NORTH);
        batchTable.setRowHeight(27); batchTable.getTableHeader().setReorderingAllowed(false); batchTable.getColumnModel().getColumn(0).setPreferredWidth(220);
        batchPanel.add(tableScroll(batchTable), BorderLayout.CENTER);
        batchPanel.add(new JLabel("Timing excludes playback and storage. Cancel work retains finished rows."), BorderLayout.SOUTH);
        tabs.addTab("Preset batch", batchPanel); add(tabs, BorderLayout.CENTER);
        status.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0)); add(status, BorderLayout.SOUTH);

        leftGrid.getAccessibleContext().setAccessibleName("Left algorithm maze"); rightGrid.getAccessibleContext().setAccessibleName("Right algorithm maze");
        seed.setToolTipText("A signed 64-bit integer; identical settings reproduce the same maze.");
        passages.setToolTipText("Probability from 0 to 1 of opening additional passages.");
        brushChoice.setToolTipText("Click or drag on either grid. Editing clears both previous results.");
        speed.getAccessibleContext().setAccessibleName("Shared playback speed");
        compareButton.addActionListener(event -> compare()); cancelButton.addActionListener(event -> cancelWork());
        generateButton.addActionListener(event -> generate()); clearButton.addActionListener(event -> emptyGrid()); presetButton.addActionListener(event -> loadPreset());
        leftChoice.addActionListener(event -> selectionChanged()); rightChoice.addActionListener(event -> selectionChanged());
        playButton.addActionListener(event -> {
            if (playback.playing()) { playback.pause(); status.setText("Playback paused. Step advances each unfinished algorithm once."); }
            else { playback.play(); status.setText("Playing both algorithms..."); }
        });
        stepButton.addActionListener(event -> { playback.step(); status.setText(playback.finished() ? "Comparison complete." : "Advanced one step per unfinished algorithm."); });
        finishButton.addActionListener(event -> { playback.finish(); status.setText("Comparison complete. Paths, explored cells and costs are shown below each map."); });
        resetButton.addActionListener(event -> { viewRevision++; execution.invalidate(); playback.reset(); status.setText("Replay reset. Play or step through both algorithms."); });
        speed.addChangeListener(event -> { playback.setStepsPerSecond(speed.getValue()); speedLabel.setText(speed.getValue() + " steps/s"); });
        saveButton.addActionListener(event -> save()); batchButton.addActionListener(event -> runBatch()); refreshButton.addActionListener(event -> refreshHistory());
        previousButton.addActionListener(event -> { historyOffset = Math.max(0, historyOffset - PAGE_SIZE); refreshHistory(); });
        nextButton.addActionListener(event -> { historyOffset += PAGE_SIZE; refreshHistory(); });
        loadButton.addActionListener(event -> loadSelected(false)); rerunButton.addActionListener(event -> loadSelected(true));
        historyTable.getSelectionModel().addListSelectionListener(event -> showHistoryDetails());
        refreshControls(); refreshHistory(); // Lazy schema initialization also happens on the history worker.
    }

    private static JPanel row(java.awt.Component... components) {
        var panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4)); panel.setAlignmentX(LEFT_ALIGNMENT);
        for (var component : components) { panel.add(component); } return panel;
    }
    private static JPanel searchSide(String name, GridPanel grid, JLabel metrics) {
        var panel = new JPanel(new BorderLayout(0, 6)); panel.setBorder(BorderFactory.createTitledBorder(name));
        panel.add(grid, BorderLayout.CENTER); panel.add(metrics, BorderLayout.SOUTH); return panel;
    }
    private static JScrollPane tableScroll(JTable table) {
        var scroll = new JScrollPane(table); scroll.setColumnHeaderView(table.getTableHeader()); return scroll;
    }
    private static JLabel swatch(String text, Color color) {
        var label = new JLabel(" " + text + " "); label.setOpaque(true); label.setBackground(color);
        if (color.getBlue() > 150 && color.getRed() < 100) { label.setForeground(Color.WHITE); } return label;
    }
    private void selectionChanged() {
        if (!adjustingChoices) { invalidateView(leftChoice.getSelectedItem() == rightChoice.getSelectedItem()
                ? "Choose two different algorithms." : "Algorithm changed. Compare to compute new traces."); }
    }
    void paintCell(Cell cell) {
        if (batchRunning) { status.setText("Cancel the preset batch before editing."); return; }
        try {
            Brush brush = (Brush) brushChoice.getSelectedItem();
            boolean changed = switch (brush) {
                case WALL -> model.setCost(cell, 0); case PLAIN -> model.setCost(cell, 1); case GRASS -> model.setCost(cell, 3); case MUD -> model.setCost(cell, 5);
                case START -> model.setStart(cell); case GOAL -> model.setGoal(cell);
            };
            if (changed) { invalidateView("Map edited. Compare to compute new traces."); }
        } catch (IllegalArgumentException failure) { status.setText(failure.getMessage()); }
    }
    private void invalidateView(String message) {
        viewRevision++; execution.invalidate();
        if (generation != null) { generation.cancel(true); generation = null; }
        computing = false; loading = false; comparison = null; savedCurrent = false;
        playback.clear(); leftGrid.clearResult(); rightGrid.clearResult();
        caption.setText(model.rows() + " × " + model.columns() + " · Both views share the same map. Edit either grid.");
        status.setText(message); refreshControls();
    }
    private void replaceModel(GridSnapshot snapshot) {
        model = new GridModel(snapshot); leftGrid.setModel(model); rightGrid.setModel(model);
        rows.setValue(model.rows()); columns.setValue(model.columns());
        caption.setText(model.rows() + " × " + model.columns() + " · Both views share the same map. Edit either grid.");
        snapshot.generationSettings().ifPresent(settings -> {
            seed.setText(Long.toString(settings.seed())); passages.setValue(settings.extraPassageProbability()); weighted.setSelected(settings.weightedTerrain());
        });
    }
    private void emptyGrid() {
        try {
            rows.commitEdit(); columns.commitEdit();
            var empty = new GridModel((int) rows.getValue(), (int) columns.getValue()).snapshot();
            invalidateView("Empty grid ready. Paint terrain or walls on either side."); replaceModel(empty); tabs.setSelectedIndex(0);
        } catch (Exception failure) { status.setText("Invalid grid size: " + message(failure)); }
    }
    private void loadPreset() {
        int index = presetChoice.getSelectedIndex();
        GridSnapshot snapshot = index == 0 ? DemoMaps.weightedDetour().snapshot() : SampleMaps.presets().get(index - 1).snapshot();
        invalidateView("Preset loaded. Compare two algorithms."); replaceModel(snapshot); tabs.setSelectedIndex(0);
    }
    private void generate() {
        try {
            rows.commitEdit(); columns.commitEdit(); passages.commitEdit();
            var settings = new GenerationSettings((int) rows.getValue(), (int) columns.getValue(), Long.parseLong(seed.getText().strip()),
                    ((Number) passages.getValue()).doubleValue(), weighted.isSelected());
            invalidateView("Generating maze..."); long revision = viewRevision;
            generation = new SwingWorker<>() {
                @Override protected GridSnapshot doInBackground() { return new MazeGenerator().generate(settings); }
                @Override protected void done() {
                    if (closed || revision != viewRevision || generation != this) { return; }
                    generation = null;
                    try {
                        replaceModel(get()); tabs.setSelectedIndex(0);
                        caption.setText(settings.rows() + " × " + settings.columns() + " · Seed " + settings.seed() + " · Same map on both sides");
                        status.setText("Generated maze ready. Compare to compute both algorithms.");
                    } catch (Exception failure) { status.setText("Generation failed: " + message(failure)); }
                    refreshControls();
                }
            };
            generation.execute(); refreshControls();
        } catch (Exception failure) { status.setText("Check dimensions, seed and passage probability: " + message(failure)); }
    }
    void compare() {
        if (batchRunning || leftChoice.getSelectedItem() == rightChoice.getSelectedItem()) { return; }
        invalidateView("Computing both algorithms..."); tabs.setSelectedIndex(0); computing = true;
        GridSnapshot snapshot = model.snapshot();
        try {
            execution.startComparison(snapshot, (Algorithm) leftChoice.getSelectedItem(), (Algorithm) rightChoice.getSelectedItem(), update -> {
                if (closed || !update.finished()) { return; }
                computing = false; comparison = update.comparison(); playback.load(comparison, false);
                status.setText("Both results are ready. Play, step, or show the final paths; save to keep this comparison."); refreshControls();
            });
        } catch (RuntimeException failure) { computing = false; status.setText(message(failure)); }
        refreshControls();
    }
    private void cancelWork() {
        if (batchRunning) { execution.cancel(); } else { invalidateView("Work cancelled. No old result will replace this map."); }
    }
    private void runBatch() {
        invalidateView("Running preset batch..."); batchRunning = true; tabs.setSelectedIndex(2);
        try {
            execution.startPresetBatch(update -> {
                if (closed) { return; }
                batchModel.update(update); batchRunning = !update.finished();
                String text = (update.cancelled() ? "Cancelled" : update.finished() ? "Complete" : "Running")
                        + " · " + update.completedCount() + "/" + update.runs().size() + " completed rows";
                batchMessage.setText(text); status.setText("Preset batch: " + text); refreshControls();
            });
        } catch (RuntimeException failure) { batchRunning = false; status.setText(message(failure)); }
        refreshControls();
    }
    private void renderPlayback() {
        if (playback.loaded()) {
            leftGrid.showReplay(playback.left()); rightGrid.showReplay(playback.right());
            leftMetrics.setText(metrics(playback.left())); rightMetrics.setText(metrics(playback.right()));
            leftMetrics.setToolTipText(playback.left().result().errorMessage()); rightMetrics.setToolTipText(playback.right().result().errorMessage());
        } else { leftMetrics.setText("Ready"); rightMetrics.setText("Ready"); leftMetrics.setToolTipText(null); rightMetrics.setToolTipText(null); }
        if (playback.finished() && status.getText().equals("Playing both algorithms...")) { status.setText("Comparison complete."); }
        refreshControls();
    }
    private static String metrics(ComparisonPlayback.View view) {
        var result = view.result();
        String state = view.finished() ? result.outcome().toString() : view.processed() == 0 ? "Ready" : "Replaying";
        String path = view.finished() && result.pathCost().isPresent() ? result.pathLength().orElseThrow() + " moves / cost " + result.pathCost().orElseThrow() : "moves — / cost —";
        return "<html><b>" + result.algorithm() + "</b> · " + state + " · " + path + "<br>Explored " + view.processed() + " · frontier " + view.frontier().size()
                + " · search " + String.format(Locale.ROOT, "%.3f ms", result.elapsedNanos() / 1_000_000.0) + "</html>";
    }
    private void save() {
        if (comparison == null || playback.historical() || saving || savedCurrent) { return; }
        String name = comparisonName.getText().strip();
        if (name.isEmpty() || name.length() > 120) { status.setText("Use a comparison name with 1–120 characters."); return; }
        long revision = viewRevision; ComparisonResult captured = comparison;
        saving = true; refreshControls(); status.setText("Saving comparison...");
        history.save(name, captured).whenCompleteAsync((saved, failure) -> {
            if (closed) { return; } saving = false;
            if (revision == viewRevision) {
                if (failure != null) { status.setText("Could not save: " + message(failure)); }
                else { savedCurrent = true; caption.setText("Saved #" + saved.id() + " · Map version " + saved.mapVersionId() + " · " + saved.name()); status.setText("Comparison saved. Open Saved comparisons to load or rerun it."); }
            }
            if (failure == null) { historyOffset = 0; refreshHistory(); } refreshControls();
        }, SwingUtilities::invokeLater);
    }
    void refreshHistory() {
        long request = ++historyRevision; historyLoading = true; historyMessage.setText("Loading history..."); refreshControls();
        history.history(PAGE_SIZE + 1, historyOffset).whenCompleteAsync((entries, failure) -> {
            if (closed || request != historyRevision) { return; } historyLoading = false;
            if (failure != null) { historyMessage.setText("History unavailable. Check database path, then Refresh."); historyDetails.setText(message(failure)); }
            else {
                historyReady = true; hasNext = entries.size() > PAGE_SIZE; historyModel.update(entries.subList(0, Math.min(entries.size(), PAGE_SIZE)));
                historyMessage.setText(entries.isEmpty() ? "No saved comparisons on this page." : "Page " + (historyOffset / PAGE_SIZE + 1) + " · " + historyModel.getRowCount() + " comparisons");
                if (historyModel.getRowCount() > 0) { historyTable.setRowSelectionInterval(0, 0); }
                else { historyDetails.setText("Compare two algorithms, give the comparison a name, then Save comparison."); }
            }
            refreshControls();
        }, SwingUtilities::invokeLater);
    }
    private HistoryEntry selectedHistory() {
        int row = historyTable.getSelectedRow();
        return row < 0 || row >= historyTable.getRowCount() ? null : historyModel.entry(historyTable.convertRowIndexToModel(row));
    }
    private void showHistoryDetails() {
        HistoryEntry entry = selectedHistory();
        if (entry != null) {
            historyDetails.setText("#" + entry.id() + "  " + entry.name() + "  | Map version " + entry.mapVersionId()
                    + "\nStarted: " + entry.startedAt() + "   Saved: " + entry.savedAt() + "\n" + details(entry.left()) + "\n" + details(entry.right()));
        }
        refreshControls();
    }
    private static String details(HistoryEntry.RunSummary run) {
        return run.algorithm() + " v" + run.implementationVersion() + "  " + run.outcome()
                + " | moves " + (run.moves().isPresent() ? run.moves().getAsInt() : "—") + " | cost " + (run.cost().isPresent() ? run.cost().getAsInt() : "—")
                + " | explored " + run.exploredCells() + " | " + String.format(Locale.ROOT, "%.3f ms", run.elapsedNanos() / 1_000_000.0);
    }
    private void loadSelected(boolean rerun) {
        HistoryEntry selected = selectedHistory(); if (selected == null || batchRunning) { return; }
        invalidateView("Loading comparison #" + selected.id() + "..."); loading = true; long revision = viewRevision; refreshControls();
        history.load(selected.id()).whenCompleteAsync((saved, failure) -> {
            if (closed || revision != viewRevision) { return; } loading = false;
            if (failure != null) { status.setText("Could not load: " + message(failure)); }
            else if (saved.isEmpty()) { status.setText("That saved comparison is no longer available. Refresh history."); }
            else { restore(saved.orElseThrow()); if (rerun) { compare(); } } refreshControls();
        }, SwingUtilities::invokeLater);
    }
    private void restore(StoredComparison saved) {
        comparison = saved.comparison(); replaceModel(comparison.snapshot()); adjustingChoices = true;
        try { leftChoice.setSelectedItem(comparison.left().algorithm()); rightChoice.setSelectedItem(comparison.right().algorithm()); }
        finally { adjustingChoices = false; }
        comparisonName.setText("Rerun of #" + saved.id()); savedCurrent = true; playback.load(comparison, true); tabs.setSelectedIndex(0);
        caption.setText("History #" + saved.id() + " · Map version " + saved.mapVersionId() + " · " + saved.name()
                + " · Algorithm versions " + saved.leftAlgorithmVersion() + " / " + saved.rightAlgorithmVersion());
        status.setText("Saved paths and metrics restored. Rerun to obtain new playback and a new history entry.");
    }
    private void refreshControls() {
        boolean busy = computing || generation != null || loading || batchRunning;
        compareButton.setEnabled(!closed && !busy && leftChoice.getSelectedItem() != rightChoice.getSelectedItem()); compareButton.setText(playback.historical() ? "Rerun comparison" : "Compare");
        cancelButton.setEnabled(!closed && busy); batchButton.setEnabled(!closed && !busy);
        for (var control : new JComponent[]{brushChoice, presetButton, presetChoice, clearButton, leftChoice, rightChoice}) { control.setEnabled(!closed && !batchRunning); }
        for (var control : new JComponent[]{generateButton, rows, columns, seed, passages, weighted}) { control.setEnabled(!closed && !batchRunning && generation == null); }
        playButton.setText(playback.playing() ? "Pause" : "Play");
        playButton.setEnabled(!closed && !busy && playback.canAdvance()); stepButton.setEnabled(!closed && !busy && playback.canAdvance()); finishButton.setEnabled(!closed && !busy && playback.canAdvance());
        resetButton.setEnabled(!closed && !busy && playback.loaded() && !playback.historical()); saveButton.setText(saving ? "Saving..." : "Save comparison");
        saveButton.setEnabled(!closed && !busy && !saving && historyReady && comparison != null && !savedCurrent && !playback.historical());
        saveButton.setToolTipText(historyReady ? "Save both results and the exact map. Reruns create new history." : "History is unavailable. Open Saved comparisons and Refresh to retry.");
        refreshButton.setEnabled(!closed && !historyLoading); previousButton.setEnabled(!closed && !historyLoading && historyOffset > 0); nextButton.setEnabled(!closed && !historyLoading && hasNext);
        boolean selected = historyTable.getSelectedRow() >= 0;
        loadButton.setEnabled(!closed && selected && !batchRunning && !historyLoading); rerunButton.setEnabled(!closed && selected && !batchRunning && !historyLoading);
    }
    private static String message(Throwable failure) {
        while ((failure instanceof CompletionException || failure instanceof ExecutionException) && failure.getCause() != null) { failure = failure.getCause(); }
        return failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
    }
    @Override public void close() {
        if (closed) { return; } closed = true; viewRevision++; historyRevision++;
        if (generation != null) { generation.cancel(true); }
        playback.close(); execution.close(); history.close(); refreshControls();
    }
}
