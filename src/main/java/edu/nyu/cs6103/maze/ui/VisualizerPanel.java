package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.demo.DemoMaps;
import edu.nyu.cs6103.maze.execution.ComparisonResult;
import edu.nyu.cs6103.maze.execution.BatchPlan;
import edu.nyu.cs6103.maze.execution.BatchReport;
import edu.nyu.cs6103.maze.execution.ExperimentService;
import edu.nyu.cs6103.maze.execution.SessionUpdate;
import edu.nyu.cs6103.maze.planning.RouteRequest;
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
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import javax.swing.*;
import javax.swing.undo.AbstractUndoableEdit;
import javax.swing.undo.UndoManager;

/** EDT-owned desktop workflow; async callbacks never own mutable editor state. */
public final class VisualizerPanel extends JPanel implements AutoCloseable {
    enum Brush {
        WALL("Wall"), ERASER("Eraser · 1"), PLAIN("Plain · 1"), GRASS("Grass · 3"), MUD("Mud · 5"), START("Move start"), GOAL("Move goal");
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
    final JButton randomSeedButton = new JButton("Random seed");
    final JSpinner passages = new JSpinner(new SpinnerNumberModel(0.15, 0.0, 1.0, 0.05));
    final JCheckBox weighted = new JCheckBox("Weighted terrain", true);
    final JCheckBox showAllCosts = new JCheckBox("Show all costs");
    final JButton generateButton = new JButton("Generate"), clearButton = new JButton("Empty grid"), presetButton = new JButton("Load preset");
    final JButton compareButton = new JButton("Compare"), cancelButton = new JButton("Cancel work");
    final JButton undoButton = new JButton("Undo"), redoButton = new JButton("Redo");
    final JButton playButton = new JButton("Play"), stepButton = new JButton("Step"), resetButton = new JButton("Reset replay"), finishButton = new JButton("Show result");
    final JSlider speed = new JSlider(1, 100, 20);
    final JSlider timeline = new JSlider(0, 0, 0);
    final JLabel timelineLabel = new JLabel("Step 0 / 0");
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
    final BatchSummaryTableModel summaryModel = new BatchSummaryTableModel();
    final JTable summaryTable = new JTable(summaryModel);
    final JTextField batchSizes = new JTextField("11,31,51", 15), batchSeeds = new JTextField("2026,2027,2028", 38);
    final JTextField batchPassages = new JTextField("0,0.25", 9);
    final JComboBox<BatchPlan.Terrain> batchTerrain = new JComboBox<>(BatchPlan.Terrain.values());
    final JSpinner randomSeedCount = new JSpinner(new SpinnerNumberModel(3, 1, 50, 1));
    final JButton randomBatchSeedsButton = new JButton("Randomize seeds"), configuredBatchButton = new JButton("Run configured batch");
    final JButton exportBatchButton = new JButton("Export CSV");
    final JLabel batchMessage = new JLabel("Configure generated maps or run the three fixed presets. Maximum 200 maps / 800 searches.");
    final JTabbedPane batchViews = new JTabbedPane();
    final JTabbedPane tabs = new JTabbedPane();
    final ExperimentService execution;
    final WaypointPanel waypointPanel;
    final HistoryService history;
    final ComparisonPlayback playback;
    private final UndoManager editHistory = new UndoManager();
    private GridSnapshot strokeBefore;
    GridModel model = DemoMaps.weightedDetour();
    final GridPanel leftGrid = new GridPanel(model, this::paintCell, this::beginEditStroke, this::finishEditStroke),
            rightGrid = new GridPanel(model, this::paintCell, this::beginEditStroke, this::finishEditStroke);
    ComparisonResult comparison;
    SwingWorker<GridSnapshot, Void> generation;
    SwingWorker<List<SampleMaps.Sample>, Void> batchPreparation;
    SessionUpdate latestBatch;
    private final ExecutorService fileWriter = Executors.newSingleThreadExecutor(task -> new Thread(task, "maze-export"));
    private final BiFunction<BatchPlan, BooleanSupplier, List<SampleMaps.Sample>> batchGenerator;
    private final java.util.function.Function<GenerationSettings, GridSnapshot> mazeGenerator;
    private long viewRevision, historyRevision;
    private int historyOffset;
    private boolean closed, computing, loading, saving, batchRunning, historyLoading, historyReady, hasNext, adjustingChoices, savedCurrent, exporting;
    private boolean updatingTimeline;
    private boolean routeComputing;

    public VisualizerPanel(Path database) {
        this(database, BatchPlan::generate);
    }

    VisualizerPanel(Path database, BiFunction<BatchPlan, BooleanSupplier, List<SampleMaps.Sample>> batchGenerator) {
        this(database, batchGenerator, new ExperimentService());
    }

    VisualizerPanel(Path database, BiFunction<BatchPlan, BooleanSupplier, List<SampleMaps.Sample>> batchGenerator,
                    ExperimentService execution) {
        this(database, batchGenerator, execution, settings -> new MazeGenerator().generate(settings));
    }

    VisualizerPanel(Path database, BiFunction<BatchPlan, BooleanSupplier, List<SampleMaps.Sample>> batchGenerator,
                    ExperimentService execution, java.util.function.Function<GenerationSettings, GridSnapshot> mazeGenerator) {
        super(new BorderLayout(0, 10));
        this.execution = java.util.Objects.requireNonNull(execution);
        this.mazeGenerator = java.util.Objects.requireNonNull(mazeGenerator);
        this.batchGenerator = java.util.Objects.requireNonNull(batchGenerator, "batchGenerator");
        waypointPanel = new WaypointPanel(model, () -> invalidateView("Waypoints changed. Plan the new route."),
                this::planRoute, this::cancelWork);
        history = new HistoryService(database);
        playback = new ComparisonPlayback(this::renderPlayback);
        editHistory.setLimit(100);
        ((JSpinner.DefaultEditor) rows.getEditor()).getTextField().setColumns(3);
        ((JSpinner.DefaultEditor) columns.getEditor()).getTextField().setColumns(3);
        passages.setEditor(new JSpinner.NumberEditor(passages, "0.00"));
        ((JSpinner.DefaultEditor) passages.getEditor()).getTextField().setColumns(4);
        ((JSpinner.DefaultEditor) randomSeedCount.getEditor()).getTextField().setColumns(3);
        batchTerrain.setSelectedItem(BatchPlan.Terrain.BOTH);
        rightChoice.setSelectedItem(Algorithm.ASTAR);
        setBorder(BorderFactory.createEmptyBorder(14, 18, 12, 18));
        setBackground(new Color(245, 247, 250));
        var header = new JPanel(); header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        var title = new JLabel("Maze Pathfinding Visualizer"); title.setFont(title.getFont().deriveFont(Font.BOLD, 23f));
        header.add(row(title));
        header.add(row(new JLabel("Rows"), rows, new JLabel("Columns"), columns, new JLabel("Seed"), seed, randomSeedButton,
                new JLabel("Extra passages"), passages, weighted));
        header.add(row(generateButton, clearButton, new JLabel("Preset"), presetChoice, presetButton,
                showAllCosts, new JLabel("Numbers = entry cost; 1 hidden by default.")));
        showAllCosts.setToolTipText("Display entry costs in both Comparison and Route planning. Tiny cells: hover for costs.");
        showAllCosts.addActionListener(event -> {
            for (var grid : List.of(leftGrid, rightGrid, waypointPanel.grid)) grid.setShowAllCosts(showAllCosts.isSelected());
        });
        var mapControls = row(new JLabel("Brush"), brushChoice, undoButton, redoButton, new JLabel("S = start   G = goal"));
        var comparisonControls = row(new JLabel("Left"), leftChoice, new JLabel("Right"), rightChoice, compareButton, cancelButton,
                new JLabel("Name"), comparisonName, saveButton);
        header.add(mapControls); header.add(comparisonControls);
        add(header, BorderLayout.NORTH);

        var views = new JPanel(new GridLayout(1, 2, 14, 0));
        views.add(searchSide("Left algorithm", leftGrid, leftMetrics)); views.add(searchSide("Right algorithm", rightGrid, rightMetrics));
        var comparisonPanel = new JPanel(new BorderLayout(0, 8));
        comparisonPanel.setBorder(BorderFactory.createEmptyBorder(10, 8, 8, 8));
        comparisonPanel.add(caption, BorderLayout.NORTH); comparisonPanel.add(views, BorderLayout.CENTER);
        speed.setPreferredSize(new java.awt.Dimension(150, 28));
        var playbackFooter = new JPanel(new BorderLayout());
        playbackFooter.add(row(playButton, stepButton, resetButton, finishButton, new JLabel("Speed"), speed, speedLabel), BorderLayout.NORTH);
        timeline.setPreferredSize(new java.awt.Dimension(360, 28));
        playbackFooter.add(row(new JLabel("Replay"), timeline, timelineLabel), BorderLayout.CENTER);
        playbackFooter.add(GridPanel.replayLegend(false), BorderLayout.SOUTH);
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
        var batchHeader = new JPanel(); batchHeader.setLayout(new BoxLayout(batchHeader, BoxLayout.Y_AXIS));
        batchHeader.add(row(new JLabel("Sizes (e.g. 11,31x21)"), batchSizes, new JLabel("Extra passages"), batchPassages,
                new JLabel("Terrain"), batchTerrain));
        batchHeader.add(row(new JLabel("Seeds"), batchSeeds, new JLabel("Random count"), randomSeedCount, randomBatchSeedsButton));
        batchHeader.add(row(configuredBatchButton, batchButton, exportBatchButton));
        batchHeader.add(row(batchMessage)); batchPanel.add(batchHeader, BorderLayout.NORTH);
        batchTable.setRowHeight(27); batchTable.getTableHeader().setReorderingAllowed(false); batchTable.getColumnModel().getColumn(0).setPreferredWidth(160);
        batchTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        for (int index = 1; index < batchTable.getColumnCount(); index++) { batchTable.getColumnModel().getColumn(index).setPreferredWidth(index == 9 ? 155 : 90); }
        batchTable.getColumnModel().getColumn(7).setPreferredWidth(55); batchTable.getColumnModel().getColumn(8).setPreferredWidth(55);
        summaryTable.setRowHeight(27); summaryTable.setAutoCreateRowSorter(true); summaryTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        for (int index = 0; index < summaryTable.getColumnCount(); index++) { summaryTable.getColumnModel().getColumn(index).setPreferredWidth(index == 0 || index == 10 ? 175 : 95); }
        summaryTable.setDefaultRenderer(Double.class, new javax.swing.table.DefaultTableCellRenderer() {
            @Override protected void setValue(Object value) {
                setHorizontalAlignment(SwingConstants.RIGHT); setText(value == null ? "—" : String.format(Locale.ROOT, "%.3f", value));
            }
        });
        batchViews.addTab("Run details", tableScroll(batchTable)); batchViews.addTab("Summary by condition", tableScroll(summaryTable));
        batchPanel.add(batchViews, BorderLayout.CENTER);
        batchPanel.add(new JLabel("<html>Found % = found / (found + no path). Cancelled, errors and pending are excluded; cost/moves average successful paths only.<br>Generated mazes are connected. Timings are descriptive, not a speed ranking. Export the selected table before closing.</html>"), BorderLayout.SOUTH);
        tabs.addTab("Batch experiments", batchPanel); add(tabs, BorderLayout.CENTER);
        tabs.addTab("Route planning", waypointPanel);
        tabs.addChangeListener(event -> {
            boolean routeTab = tabs.getSelectedComponent() == waypointPanel;
            if (!routeTab) waypointPanel.playback.pause();
            if (tabs.getSelectedIndex() != 0) playback.pause();
            mapControls.setVisible(!routeTab); comparisonControls.setVisible(!routeTab); header.revalidate();
        });
        status.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0)); add(status, BorderLayout.SOUTH);

        leftGrid.getAccessibleContext().setAccessibleName("Left algorithm maze"); rightGrid.getAccessibleContext().setAccessibleName("Right algorithm maze");
        seed.setToolTipText("A signed 64-bit integer; identical settings reproduce the same maze.");
        randomSeedButton.setToolTipText("Choose a new seed, then Generate. The displayed value can be reused later.");
        batchSeeds.setToolTipText("Comma-separated signed 64-bit seeds. The same seeds are used for every size and terrain condition.");
        batchSizes.setToolTipText("Comma-separated sizes: 11 means 11×11; 31x21 means 31 rows × 21 columns. Dimensions 1–51.");
        batchPassages.setToolTipText("Comma-separated probabilities from 0 to 1; each is a separate experimental condition.");
        exportBatchButton.setToolTipText("Export the currently selected results table, including cancelled/error outcomes. Runs CSV includes seeds.");
        passages.setToolTipText("Probability from 0 to 1 of opening additional passages.");
        brushChoice.setToolTipText("Click or drag on either grid. Eraser restores plain terrain (cost 1). Editing clears both previous results.");
        undoButton.setToolTipText("Undo the last brush stroke or map change (Ctrl/Cmd+Z). Keeps up to 100 changes.");
        redoButton.setToolTipText("Redo the last undone map change (Ctrl/Cmd+Shift+Z).");
        timeline.getAccessibleContext().setAccessibleName("Replay position");
        timeline.setToolTipText("Drag to seek both algorithms. Seeking pauses playback; Play resumes here.");
        speed.getAccessibleContext().setAccessibleName("Shared playback speed");
        undoButton.addActionListener(event -> undoEdit()); redoButton.addActionListener(event -> redoEdit());
        int shortcut = GraphicsEnvironment.isHeadless() ? InputEvent.CTRL_DOWN_MASK : Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        bindEditShortcut("undo-map", KeyStroke.getKeyStroke(KeyEvent.VK_Z, shortcut), undoButton);
        bindEditShortcut("redo-map", KeyStroke.getKeyStroke(KeyEvent.VK_Z, shortcut | InputEvent.SHIFT_DOWN_MASK), redoButton);
        if (shortcut == InputEvent.CTRL_DOWN_MASK) { bindEditShortcut("redo-map-y", KeyStroke.getKeyStroke(KeyEvent.VK_Y, shortcut), redoButton); }
        timeline.addChangeListener(event -> {
            if (updatingTimeline || !timeline.isEnabled()) { return; }
            playback.seek(timeline.getValue());
            status.setText("Replay paused at step " + playback.position() + "/" + playback.totalSteps() + ". Play to resume.");
        });
        compareButton.addActionListener(event -> compare()); cancelButton.addActionListener(event -> cancelWork());
        generateButton.addActionListener(event -> generate()); clearButton.addActionListener(event -> emptyGrid()); presetButton.addActionListener(event -> loadPreset());
        randomSeedButton.addActionListener(event -> {
            String value; do { value = Long.toString(BatchPlan.randomSeeds(1).getFirst()); } while (value.equals(seed.getText().strip()));
            seed.setText(value); status.setText("Random seed " + value + " selected. Generate to apply it.");
        });
        randomBatchSeedsButton.addActionListener(event -> {
            try {
                randomSeedCount.commitEdit(); batchSeeds.setText(BatchPlan.randomSeeds((int) randomSeedCount.getValue()).stream().map(String::valueOf).collect(Collectors.joining(",")));
                status.setText("Random seeds selected. Run configured batch to compare the same maps across algorithms.");
            } catch (Exception failure) { status.setText("Check random seed count: " + message(failure)); }
        });
        configuredBatchButton.addActionListener(event -> prepareBatch()); exportBatchButton.addActionListener(event -> chooseBatchExport());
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
    private void selectionChanged() {
        if (!adjustingChoices) {
            finishEditStroke(); invalidateView(leftChoice.getSelectedItem() == rightChoice.getSelectedItem()
                    ? "Choose two different algorithms." : "Algorithm changed. Compare to compute new traces.");
        }
    }
    private void bindEditShortcut(String name, KeyStroke key, JButton button) {
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(key, name);
        getActionMap().put(name, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                if (java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner() instanceof javax.swing.text.JTextComponent) { return; }
                if (button.isEnabled()) { button.doClick(0); }
            }
        });
    }
    private void beginEditStroke() {
        finishEditStroke();
        if (!closed && !batchRunning) { strokeBefore = model.snapshot(); }
    }
    private void finishEditStroke() {
        if (strokeBefore == null) { return; }
        GridSnapshot before = strokeBefore; strokeBefore = null;
        recordMapChange(before, model.snapshot());
    }
    private void recordMapChange(GridSnapshot before, GridSnapshot after) {
        if (before.equals(after)) { return; }
        editHistory.addEdit(new AbstractUndoableEdit() {
            @Override public void undo() { super.undo(); restoreEdit(before, "Undid map edit."); }
            @Override public void redo() { super.redo(); restoreEdit(after, "Redid map edit."); }
        });
        refreshControls();
    }
    private void restoreEdit(GridSnapshot snapshot, String message) {
        invalidateView(message + " Compare to compute new traces."); applySnapshot(snapshot); tabs.setSelectedIndex(0);
    }
    private void undoEdit() {
        if (closed || batchRunning) { return; }
        finishEditStroke(); if (editHistory.canUndo()) { editHistory.undo(); } refreshControls();
    }
    private void redoEdit() {
        if (closed || batchRunning) { return; }
        finishEditStroke(); if (editHistory.canRedo()) { editHistory.redo(); } refreshControls();
    }
    void paintCell(Cell cell) {
        if (closed) { return; }
        if (batchRunning) { status.setText("Cancel the batch before editing."); return; }
        try {
            GridSnapshot before = strokeBefore == null ? model.snapshot() : null;
            Brush brush = (Brush) brushChoice.getSelectedItem();
            boolean changed = switch (brush) {
                case WALL -> model.setCost(cell, 0); case PLAIN, ERASER -> model.setCost(cell, 1); case GRASS -> model.setCost(cell, 3); case MUD -> model.setCost(cell, 5);
                case START -> model.setStart(cell); case GOAL -> model.setGoal(cell);
            };
            if (changed) {
                invalidateView("Map edited. Compare to compute new traces.");
                waypointPanel.mapChanged(model, false);
                if (before != null) { recordMapChange(before, model.snapshot()); }
            }
        } catch (IllegalArgumentException failure) { status.setText(failure.getMessage()); }
    }
    private void invalidateView(String message) {
        viewRevision++; execution.invalidate();
        if (generation != null) { generation.cancel(true); generation = null; }
        computing = false; loading = false; comparison = null; savedCurrent = false;
        routeComputing = false; waypointPanel.clearResult();
        playback.clear(); leftGrid.clearResult(); rightGrid.clearResult();
        caption.setText(model.rows() + " × " + model.columns() + " · Both views share the same map. Edit either grid.");
        status.setText(message); refreshControls();
    }
    private void replaceModel(GridSnapshot snapshot) {
        finishEditStroke(); GridSnapshot before = model.snapshot();
        applySnapshot(snapshot); recordMapChange(before, snapshot);
    }
    private void applySnapshot(GridSnapshot snapshot) {
        model = new GridModel(snapshot); leftGrid.setModel(model); rightGrid.setModel(model);
        waypointPanel.mapChanged(model, true);
        rows.setValue(model.rows()); columns.setValue(model.columns());
        caption.setText(model.rows() + " × " + model.columns() + " · Both views share the same map. Edit either grid.");
        snapshot.generationSettings().ifPresent(settings -> {
            seed.setText(Long.toString(settings.seed())); passages.setValue(settings.extraPassageProbability()); weighted.setSelected(settings.weightedTerrain());
        });
    }
    private void emptyGrid() {
        try {
            finishEditStroke();
            rows.commitEdit(); columns.commitEdit();
            var empty = new GridModel((int) rows.getValue(), (int) columns.getValue()).snapshot();
            invalidateView("Empty grid ready. Paint terrain or walls on either side."); replaceModel(empty); tabs.setSelectedIndex(0);
        } catch (Exception failure) { status.setText("Invalid grid size: " + message(failure)); }
    }
    private void loadPreset() {
        finishEditStroke();
        int index = presetChoice.getSelectedIndex();
        GridSnapshot snapshot = index == 0 ? DemoMaps.weightedDetour().snapshot() : SampleMaps.presets().get(index - 1).snapshot();
        invalidateView("Preset loaded. Compare two algorithms."); replaceModel(snapshot); tabs.setSelectedIndex(0);
    }
    private void generate() {
        try {
            finishEditStroke();
            rows.commitEdit(); columns.commitEdit(); passages.commitEdit();
            var settings = new GenerationSettings((int) rows.getValue(), (int) columns.getValue(), Long.parseLong(seed.getText().strip()),
                    ((Number) passages.getValue()).doubleValue(), weighted.isSelected());
            invalidateView("Generating maze..."); long revision = viewRevision;
            generation = new SwingWorker<>() {
                @Override protected GridSnapshot doInBackground() { return mazeGenerator.apply(settings); }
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
        finishEditStroke();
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
        if (routeComputing) {
            execution.cancel();
        } else if (batchPreparation != null) {
            batchPreparation.cancel(true); batchPreparation = null; batchRunning = false;
            batchMessage.setText("Preparation cancelled. Previous results, if any, are retained."); status.setText(batchMessage.getText()); refreshControls();
        } else if (batchRunning) { execution.cancel(); } else { invalidateView("Work cancelled. No old result will replace this map."); }
    }
    private void planRoute(RouteRequest request) {
        if (closed || batchRunning) { return; }
        finishEditStroke(); invalidateView("Planning ordered route...");
        routeComputing = true; tabs.setSelectedComponent(waypointPanel);
        try {
            execution.startRoute(request, waypointPanel.optimizeOrder(), true, update -> {
                if (closed) { return; }
                routeComputing = !update.finished(); waypointPanel.accept(update);
                status.setText(waypointPanel.message.getText()); refreshControls();
            });
        } catch (RuntimeException failure) {
            routeComputing = false; waypointPanel.message.setText("Planning failed: " + message(failure));
            status.setText(waypointPanel.message.getText());
        }
        refreshControls();
    }
    private void runBatch() {
        finishEditStroke();
        invalidateView("Running preset batch..."); batchRunning = true; tabs.setSelectedIndex(2);
        try {
            execution.startPresetBatch(this::updateBatch);
        } catch (RuntimeException failure) { batchRunning = false; status.setText(message(failure)); }
        refreshControls();
    }
    private void prepareBatch() {
        try {
            finishEditStroke();
            var plan = BatchPlan.parse(batchSizes.getText(), batchSeeds.getText(), batchPassages.getText(), (BatchPlan.Terrain) batchTerrain.getSelectedItem());
            invalidateView("Preparing " + plan.mapCount() + " reproducible maps..."); batchRunning = true; tabs.setSelectedIndex(2);
            batchMessage.setText(status.getText()); long revision = viewRevision;
            batchPreparation = new SwingWorker<>() {
                @Override protected List<SampleMaps.Sample> doInBackground() { return batchGenerator.apply(plan, this::isCancelled); }
                @Override protected void done() {
                    if (closed || revision != viewRevision || batchPreparation != this) { return; }
                    batchPreparation = null;
                    try { execution.startBatch(get(), VisualizerPanel.this::updateBatch); }
                    catch (Exception failure) { batchRunning = false; batchMessage.setText("Preparation failed: " + message(failure)); status.setText(batchMessage.getText()); }
                    refreshControls();
                }
            };
            batchPreparation.execute(); refreshControls();
        } catch (RuntimeException failure) { status.setText("Invalid batch: " + message(failure)); }
    }
    private void updateBatch(SessionUpdate update) {
        if (closed) { return; }
        latestBatch = update; batchModel.update(update); summaryModel.update(update); batchRunning = !update.finished();
        String text = (update.cancelled() ? "Cancelled" : update.finished() ? "Complete" : "Running")
                + " · " + update.completedCount() + "/" + update.runs().size() + " completed rows · " + update.runs().size() / 4 + " maps";
        batchMessage.setText(text); status.setText("Batch: " + text); refreshControls();
    }
    private void chooseBatchExport() {
        var chooser = new JFileChooser(); boolean summary = batchViews.getSelectedIndex() == 1;
        chooser.setSelectedFile(new java.io.File(summary ? "maze-batch-summary.csv" : "maze-batch-runs.csv"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) { return; }
        Path file = chooser.getSelectedFile().toPath();
        if (Files.exists(file) && JOptionPane.showConfirmDialog(this, "Replace " + file.getFileName() + "?", "Replace CSV",
                JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) { return; }
        exportBatch(file, summary);
    }
    void exportBatch(Path file, boolean summary) {
        if (closed || exporting || batchRunning || latestBatch == null || !latestBatch.finished()) { return; }
        SessionUpdate captured = latestBatch; long revision = viewRevision;
        exporting = true; status.setText("Exporting batch CSV..."); refreshControls();
        fileWriter.execute(() -> {
            String outcome;
            try { BatchReport.writeCsv(file, captured, summary); outcome = "Exported " + file.toAbsolutePath(); }
            catch (Exception failure) { outcome = "Could not export CSV: " + message(failure); }
            String notification = outcome;
            SwingUtilities.invokeLater(() -> {
                if (closed) { return; } exporting = false;
                if (revision == viewRevision) { status.setText(notification); } refreshControls();
            });
        });
    }
    private void renderPlayback() {
        if (playback.loaded()) {
            leftGrid.showReplay(playback.left()); rightGrid.showReplay(playback.right());
            leftMetrics.setText(metrics(playback.left())); rightMetrics.setText(metrics(playback.right()));
            leftMetrics.setToolTipText(playback.left().result().errorMessage()); rightMetrics.setToolTipText(playback.right().result().errorMessage());
        } else { leftMetrics.setText("Ready"); rightMetrics.setText("Ready"); leftMetrics.setToolTipText(null); rightMetrics.setToolTipText(null); }
        updatingTimeline = true;
        try {
            timeline.setMaximum(playback.totalSteps()); timeline.setValue(playback.position());
            timelineLabel.setText(playback.historical() ? "Rerun to enable replay" : "Step " + playback.position() + " / " + playback.totalSteps());
        } finally { updatingTimeline = false; }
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
        finishEditStroke();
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
        boolean busy = computing || routeComputing || generation != null || loading || batchRunning;
        waypointPanel.setAvailability(busy, !closed && !batchRunning, !closed && routeComputing);
        compareButton.setEnabled(!closed && !busy && leftChoice.getSelectedItem() != rightChoice.getSelectedItem()); compareButton.setText(playback.historical() ? "Rerun" : "Compare");
        cancelButton.setEnabled(!closed && busy); batchButton.setEnabled(!closed && !busy);
        configuredBatchButton.setEnabled(!closed && !busy);
        exportBatchButton.setEnabled(!closed && !batchRunning && !exporting && latestBatch != null && latestBatch.finished());
        for (var control : new JComponent[]{batchSizes, batchSeeds, batchPassages, batchTerrain, randomSeedCount, randomBatchSeedsButton}) { control.setEnabled(!closed && !batchRunning); }
        for (var control : new JComponent[]{brushChoice, presetButton, presetChoice, clearButton, leftChoice, rightChoice}) { control.setEnabled(!closed && !batchRunning); }
        undoButton.setEnabled(!closed && !batchRunning && editHistory.canUndo()); redoButton.setEnabled(!closed && !batchRunning && editHistory.canRedo());
        for (var control : new JComponent[]{generateButton, rows, columns, seed, randomSeedButton, passages, weighted}) { control.setEnabled(!closed && !batchRunning && generation == null); }
        playButton.setText(playback.playing() ? "Pause" : "Play");
        playButton.setEnabled(!closed && !busy && playback.canAdvance()); stepButton.setEnabled(!closed && !busy && playback.canAdvance()); finishButton.setEnabled(!closed && !busy && playback.canAdvance());
        resetButton.setEnabled(!closed && !busy && playback.loaded() && !playback.historical()); saveButton.setText(saving ? "Saving..." : "Save comparison");
        timeline.setEnabled(!closed && !busy && playback.loaded() && !playback.historical() && playback.totalSteps() > 0);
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
        routeComputing = false;
        if (generation != null) { generation.cancel(true); }
        if (batchPreparation != null) { batchPreparation.cancel(true); }
        playback.close(); waypointPanel.playback.close(); execution.close(); history.close(); fileWriter.shutdown(); refreshControls();
    }
}
