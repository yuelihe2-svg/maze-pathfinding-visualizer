package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.demo.DemoMaps;
import edu.nyu.cs6103.maze.execution.ExperimentService;
import edu.nyu.cs6103.maze.execution.SessionUpdate;
import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridModel;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import edu.nyu.cs6103.maze.search.SearchResult;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;

/** Single-panel editor using E4 sessions; synchronized dual playback remains E3 work. */
public final class MazeFrame extends JFrame {
    private enum Brush {
        WALL("Wall"), PLAIN("Plain (1)"), GRASS("Grass (3)"), MUD("Mud (5)"), START("Move start"), GOAL("Move goal");
        private final String label;
        Brush(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    private final List<Algorithm> algorithms = List.of(Algorithm.values());
    private final JComboBox<String> algorithmChoice = new JComboBox<>(algorithms.stream().map(Algorithm::name).toArray(String[]::new));
    private final JComboBox<Brush> brushChoice = new JComboBox<>(Brush.values());
    private final JButton runButton = new JButton("Run search");
    private final JButton cancelButton = new JButton("Cancel");
    private final JButton batchButton = new JButton("Preset batch");
    private final JButton demoButton = new JButton("Reset demo");
    private final JButton clearButton = new JButton("Clear grid");
    private final JLabel status = new JLabel("Demo ready. Run BFS, then Dijkstra, to compare moves and cost.");
    private GridModel model = DemoMaps.weightedDetour();
    private final GridPanel gridPanel = new GridPanel(model, this::paintCell);
    private final ExperimentService execution = new ExperimentService();

    public MazeFrame() {
        super("Maze Pathfinding Visualizer - Starter");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        var root = new JPanel(new BorderLayout(0, 10));
        root.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));

        var header = new JPanel();
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        var title = new JLabel("Maze Pathfinding Visualizer");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 24f));
        var description = new JLabel("A weighted-grid starter: fewer moves can cost more.");
        description.setForeground(new Color(84, 95, 106));
        header.add(title);
        header.add(Box.createVerticalStrut(6));
        header.add(description);
        header.add(Box.createVerticalStrut(12));

        var controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        controls.add(new JLabel("Algorithm"));
        controls.add(algorithmChoice);
        controls.add(runButton);
        controls.add(cancelButton);
        controls.add(batchButton);
        controls.add(demoButton);
        controls.add(clearButton);
        controls.setAlignmentX(LEFT_ALIGNMENT);
        header.add(controls);
        header.add(Box.createVerticalStrut(9));
        var brushes = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        brushes.add(new JLabel("Brush"));
        brushes.add(brushChoice);
        brushes.add(new JLabel("Click or drag to paint. S = start, G = goal."));
        brushes.setAlignmentX(LEFT_ALIGNMENT);
        header.add(brushes);
        root.add(header, BorderLayout.NORTH);
        root.add(gridPanel, BorderLayout.CENTER);

        var footer = new JPanel();
        footer.setLayout(new BoxLayout(footer, BoxLayout.Y_AXIS));
        status.setFont(status.getFont().deriveFont(Font.BOLD, 13f));
        footer.add(status);
        footer.add(Box.createVerticalStrut(6));
        footer.add(new JLabel("Blue = final route | Light blue = explored | Numbers = entry cost | Changes clear old results"));
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);

        runButton.addActionListener(event -> runSearch());
        cancelButton.addActionListener(event -> execution.cancel());
        batchButton.addActionListener(event -> runBatch());
        algorithmChoice.addActionListener(event -> clearSearch("Algorithm changed. Press Run search."));
        demoButton.addActionListener(event -> replaceMap(DemoMaps.weightedDetour(), "Weighted demo restored."));
        clearButton.addActionListener(event -> replaceMap(new GridModel(9, 15), "Empty grid ready."));
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { execution.close(); }
            @Override public void windowClosed(WindowEvent event) { execution.close(); }
        });
        setBusy(false);
        pack();
        setMinimumSize(new Dimension(880, 620));
        setSize(980, 700);
        setLocationByPlatform(true);
    }

    private void paintCell(Cell cell) {
        if (batchRunning()) { status.setText("Cancel the preset batch before editing the map."); return; }
        Brush brush = (Brush) brushChoice.getSelectedItem();
        if (brush == null) return;
        try {
            boolean changed = switch (brush) {
                case WALL -> model.setCost(cell, 0);
                case PLAIN -> model.setCost(cell, 1);
                case GRASS -> model.setCost(cell, 3);
                case MUD -> model.setCost(cell, 5);
                case START -> model.setStart(cell);
                case GOAL -> model.setGoal(cell);
            };
            if (changed) clearSearch("Map changed. Press Run search.");
        } catch (IllegalArgumentException exception) {
            status.setText(exception.getMessage());
        }
    }

    private void replaceMap(GridModel replacement, String message) {
        clearSearch(message);
        model = replacement;
        gridPanel.setModel(model);
    }

    private void setBusy(boolean busy) {
        runButton.setEnabled(!busy);
        batchButton.setEnabled(!busy);
        cancelButton.setEnabled(busy);
        algorithmChoice.setEnabled(!busy);
        boolean batch = batchRunning();
        brushChoice.setEnabled(!batch);
        demoButton.setEnabled(!batch);
        clearButton.setEnabled(!batch);
    }

    private boolean batchRunning() {
        return execution.current().filter(update -> update.mode() == SessionUpdate.Mode.BATCH && !update.finished()).isPresent();
    }

    /** Invalidate even finished work whose callback has not yet reached the EDT. */
    private void clearSearch(String message) {
        execution.invalidate();
        gridPanel.clearResult();
        setBusy(false);
        status.setText(message);
    }

    private void runSearch() {
        clearSearch("Computing...");
        Algorithm algorithm = algorithms.get(algorithmChoice.getSelectedIndex());
        try {
            execution.startSearch(model.snapshot(), algorithm, update -> {
                if (!update.finished()) { return; }
                setBusy(false);
                SearchResult result = update.runs().getFirst().result().orElseThrow();
                gridPanel.showResult(result);
                if (result.outcome() == SearchOutcome.FOUND) {
                    status.setText(algorithm.name() + " | " + result.pathLength().orElseThrow()
                            + " moves | cost " + result.pathCost().orElseThrow()
                            + " | " + result.exploredCells() + " explored cells");
                } else {
                    status.setText(algorithm.name() + " | " + result.outcome()
                            + (result.errorMessage() == null ? "" : ": " + result.errorMessage()));
                }
            });
            setBusy(true);
        } catch (IllegalStateException failure) { setBusy(false); status.setText(failure.getMessage()); }
    }

    private void runBatch() {
        clearSearch("Running preset batch...");
        var tableModel = new BatchTableModel();
        var table = new JTable(tableModel);
        table.getColumnModel().getColumn(0).setPreferredWidth(230);
        table.getTableHeader().setReorderingAllowed(false);
        var dialog = new JDialog(this, "Preset batch results", false);
        var message = new JLabel("Running all four algorithms on each preset map...");
        var panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        panel.add(message, BorderLayout.NORTH);
        panel.add(new JScrollPane(table), BorderLayout.CENTER);
        panel.add(new JLabel("Session-only results. Timing excludes playback and database work."), BorderLayout.SOUTH);
        dialog.setContentPane(panel);
        dialog.setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        try {
            long id = execution.startPresetBatch(update -> {
                tableModel.update(update);
                setBusy(!update.finished());
                String text = (update.cancelled() ? "Batch cancelled" : update.finished() ? "Batch complete" : "Batch running")
                        + " | " + update.completedCount() + "/" + update.runs().size() + " completed rows";
                message.setText(text); status.setText(text);
            });
            dialog.addWindowListener(new WindowAdapter() {
                @Override public void windowClosing(WindowEvent event) {
                    if (execution.current().filter(update -> update.sessionId() == id).isPresent()) { execution.cancel(); }
                }
            });
            setBusy(true);
            dialog.setSize(820, 390);
            dialog.setLocationRelativeTo(this);
            dialog.setVisible(true);
        } catch (IllegalStateException failure) {
            dialog.dispose(); setBusy(false); status.setText(failure.getMessage());
        }
    }
}
