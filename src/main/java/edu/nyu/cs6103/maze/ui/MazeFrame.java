package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.demo.DemoMaps;
import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridModel;
import edu.nyu.cs6103.maze.search.BfsSearch;
import edu.nyu.cs6103.maze.search.DijkstraSearch;
import edu.nyu.cs6103.maze.search.SearchAlgorithm;
import edu.nyu.cs6103.maze.search.SearchResult;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingWorker;

/** Small working UI; E3 playback and E4 execution services can build on these contracts. */
public final class MazeFrame extends JFrame {
    private enum Brush {
        WALL("Wall"), PLAIN("Plain (1)"), GRASS("Grass (3)"), MUD("Mud (5)"), START("Move start"), GOAL("Move goal");
        private final String label;
        Brush(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    private final List<SearchAlgorithm> algorithms = List.of(new BfsSearch(), new DijkstraSearch());
    private final JComboBox<String> algorithmChoice = new JComboBox<>(algorithms.stream().map(SearchAlgorithm::name).toArray(String[]::new));
    private final JComboBox<Brush> brushChoice = new JComboBox<>(Brush.values());
    private final JButton runButton = new JButton("Run search");
    private final JButton cancelButton = new JButton("Cancel");
    private final JLabel status = new JLabel("Demo ready. Run BFS, then Dijkstra, to compare moves and cost.");
    private GridModel model = DemoMaps.weightedDetour();
    private final GridPanel gridPanel = new GridPanel(model, this::paintCell);
    private SwingWorker<SearchResult, Void> worker;
    private long sessionId;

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
        var demoButton = new JButton("Reset demo");
        var clearButton = new JButton("Clear grid");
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
        cancelButton.addActionListener(event -> clearSearch("Search cancelled."));
        algorithmChoice.addActionListener(event -> clearSearch("Algorithm changed. Press Run search."));
        demoButton.addActionListener(event -> replaceMap(DemoMaps.weightedDetour(), "Weighted demo restored."));
        clearButton.addActionListener(event -> replaceMap(new GridModel(9, 15), "Empty grid ready."));
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { clearSearch("Closed."); }
        });
        setBusy(false);
        pack();
        setMinimumSize(new Dimension(880, 620));
        setSize(980, 700);
        setLocationByPlatform(true);
    }

    private void paintCell(Cell cell) {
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
        cancelButton.setEnabled(busy);
        algorithmChoice.setEnabled(!busy);
    }

    /** Increment before cancellation: a late done() callback cannot repaint a newer map. */
    private void clearSearch(String message) {
        sessionId++;
        if (worker != null) worker.cancel(true);
        worker = null;
        gridPanel.clearResult();
        setBusy(false);
        status.setText(message);
    }

    private void runSearch() {
        clearSearch("Computing...");
        long activeSession = sessionId;
        var snapshot = model.snapshot();
        SearchAlgorithm algorithm = algorithms.get(algorithmChoice.getSelectedIndex());
        setBusy(true);
        worker = new SwingWorker<>() {
            @Override protected SearchResult doInBackground() {
                return algorithm.search(snapshot, true, this::isCancelled);
            }

            @Override protected void done() {
                if (activeSession != sessionId) return;
                worker = null;
                setBusy(false);
                try {
                    SearchResult result = get();
                    gridPanel.showResult(result);
                    if (result.outcome() == SearchResult.Outcome.FOUND) {
                        status.setText(algorithm.name() + " | " + result.pathLength().orElseThrow()
                                + " moves | cost " + result.pathCost().orElseThrow()
                                + " | " + result.exploredCells() + " explored cells");
                    } else {
                        status.setText(algorithm.name() + " | " + result.outcome()
                                + " | " + result.exploredCells() + " explored cells");
                    }
                } catch (CancellationException exception) {
                    status.setText("Search cancelled.");
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    status.setText("Search interrupted.");
                } catch (ExecutionException exception) {
                    status.setText("Search failed: " + exception.getCause().getMessage());
                }
            }
        };
        worker.execute();
    }
}
