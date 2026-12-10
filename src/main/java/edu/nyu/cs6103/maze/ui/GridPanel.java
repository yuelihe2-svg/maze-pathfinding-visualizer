package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridModel;
import edu.nyu.cs6103.maze.search.SearchResult;
import java.awt.Color;
import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.InputEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.HashSet;
import java.util.Set;
import java.util.Map;
import java.util.List;
import java.util.stream.IntStream;
import edu.nyu.cs6103.maze.search.DistanceUpdate;
import java.util.function.Consumer;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/** One editable map view with its own replay overlays; both panels share the EDT editor model. */
public final class GridPanel extends JPanel {
    private static final Color WALL = new Color(44, 55, 66);
    private static final Color PLAIN = new Color(245, 247, 249);
    private static final Color COMPLETED_LEG = new Color(142, 149, 157);
    private static final Color EXPLORED = new Color(216, 234, 250);
    private static final Color PATH = new Color(48, 116, 191);
    private static final Color FRONTIER = new Color(250, 222, 141);
    private static final Color START = new Color(20, 132, 99);
    private static final Color GOAL = new Color(185, 68, 76);
    private GridModel model;
    private final Set<Cell> explored = new HashSet<>();
    private final Set<Cell> path = new HashSet<>();
    private Set<Cell> frontier = Set.of();
    private Map<Cell, DistanceUpdate> distances = Map.of();
    private Cell current;
    private List<Cell> waypoints = List.of();
    private List<List<Cell>> routePaths = List.of();
    private int selectedSegment = -1;
    private boolean dragPainting = true, showAllCosts, routeReplay;

    public GridPanel(GridModel model, Consumer<Cell> onPaint) {
        this(model, onPaint, () -> { }, () -> { });
    }

    public GridPanel(GridModel model, Consumer<Cell> onPaint, Runnable onStrokeStarted, Runnable onStrokeFinished) {
        this.model = model;
        setPreferredSize(new Dimension(510, 420));
        setBackground(Color.WHITE);
        setFocusable(true);
        setToolTipText("");
        getAccessibleContext().setAccessibleName("Weighted maze editor");
        var mouse = new MouseAdapter() {
            private boolean drawing;
            private void paint(MouseEvent event) {
                Cell cell = cellAt(event.getX(), event.getY());
                if (cell != null) onPaint.accept(cell);
            }
            @Override public void mousePressed(MouseEvent event) {
                if (SwingUtilities.isLeftMouseButton(event)) {
                    requestFocusInWindow();
                    drawing = true; onStrokeStarted.run(); paint(event);
                }
            }
            @Override public void mouseDragged(MouseEvent event) {
                if (drawing && dragPainting && (event.getModifiersEx() & InputEvent.BUTTON1_DOWN_MASK) != 0) paint(event);
            }
            @Override public void mouseReleased(MouseEvent event) {
                if (drawing && SwingUtilities.isLeftMouseButton(event)) {
                    drawing = false; onStrokeFinished.run();
                }
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    public void setModel(GridModel model) {
        this.model = model;
        clearResult();
    }

    public void clearResult() {
        routePaths = List.of(); selectedSegment = -1; routeReplay = false;
        explored.clear();
        path.clear();
        frontier = Set.of(); distances = Map.of(); current = null;
        repaint();
    }

    public void setDragPainting(boolean enabled) { dragPainting = enabled; }
    public void setShowAllCosts(boolean enabled) { showAllCosts = enabled; repaint(); }
    public boolean isShowingAllCosts() { return showAllCosts; }
    public void setWaypoints(List<Cell> points) { waypoints = List.copyOf(points); repaint(); }
    public void showRoute(List<List<Cell>> segments, int selected) {
        clearResult();
        routePaths = segments.stream().map(List::copyOf).toList(); selectedSegment = selected;
        repaint();
    }

    public void showResult(SearchResult result) {
        clearResult();
        result.steps().forEach(step -> explored.add(step.processed()));
        path.clear();
        path.addAll(result.path());
        repaint();
    }

    public void showReplay(ComparisonPlayback.View view) {
        routePaths = List.of(); selectedSegment = -1; routeReplay = false;
        explored.clear(); explored.addAll(view.visited());
        path.clear(); path.addAll(view.path());
        frontier = view.frontier(); distances = view.distances(); current = view.current();
        repaint();
    }

    public void showRouteReplay(ComparisonPlayback.View view, List<List<Cell>> completedSegments) {
        showReplay(view);
        routeReplay = true;
        routePaths = completedSegments.stream().map(List::copyOf).toList();
        repaint();
    }

    static JPanel replayLegend(boolean route) {
        var legend = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 3));
        legend.setAlignmentX(LEFT_ALIGNMENT);
        String[] labels = {"Frontier", "Explored", "Final path"};
        Color[] colors = {FRONTIER, EXPLORED, PATH};
        for (int i = 0; i < labels.length; i++) {
            var label = new javax.swing.JLabel(labels[i]); label.setOpaque(true); label.setBackground(colors[i]);
            label.setForeground(i == 2 ? Color.WHITE : Color.BLACK);
            label.setBorder(javax.swing.BorderFactory.createEmptyBorder(2, 4, 2, 4)); legend.add(label);
        }
        legend.add(new javax.swing.JLabel(route ? "Outline = current cell. Gray lines = completed legs. Hover for costs."
                : "Outlined cell = current step. Hover for cell and route costs."));
        return legend;
    }

    private int cellSize() {
        return Math.max(1, Math.min((getWidth() - 24) / model.columns(), (getHeight() - 24) / model.rows()));
    }

    private Cell cellAt(int x, int y) {
        int size = cellSize();
        int localX = x - (getWidth() - size * model.columns()) / 2;
        int localY = y - (getHeight() - size * model.rows()) / 2;
        if (localX < 0 || localY < 0 || localX >= size * model.columns() || localY >= size * model.rows()) {
            return null;
        }
        return new Cell(localY / size, localX / size);
    }

    @Override public String getToolTipText(MouseEvent event) {
        Cell cell = cellAt(event.getX(), event.getY());
        if (cell == null) return null;
        DistanceUpdate update = distances.get(cell);
        return "Row " + cell.row() + ", column " + cell.column() + ": "
                + (model.costAt(cell) == 0 ? "wall" : "entry cost " + model.costAt(cell))
                + (update == null ? "" : " | discovered route: " + update.pathLength() + " moves, cost " + update.pathCost())
                + numberedMatches(" | Waypoints ", waypoints, cell)
                + (routePaths.stream().noneMatch(p -> p.contains(cell)) ? "" : " | Segments "
                    + IntStream.range(0, routePaths.size()).filter(i -> routePaths.get(i).contains(cell))
                        .mapToObj(i -> Integer.toString(i + 1)).collect(java.util.stream.Collectors.joining(", ")));
    }

    private static String numberedMatches(String prefix, List<Cell> cells, Cell cell) {
        String indices = IntStream.range(0, cells.size()).filter(i -> cells.get(i).equals(cell))
                .mapToObj(i -> Integer.toString(i + 1)).collect(java.util.stream.Collectors.joining(", "));
        return indices.isEmpty() ? "" : prefix + indices;
    }

    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        var g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int size = cellSize();
            int left = (getWidth() - size * model.columns()) / 2;
            int top = (getHeight() - size * model.rows()) / 2;
            g.setFont(getFont().deriveFont(Font.BOLD, Math.max(9f, Math.min(17f, size * 0.40f))));
            for (int row = 0; row < model.rows(); row++) {
                for (int column = 0; column < model.columns(); column++) {
                    Cell cell = new Cell(row, column);
                    int cost = model.costAt(cell);
                    Color color = cost == 0 ? WALL : PLAIN;
                    if (explored.contains(cell)) color = EXPLORED;
                    if (frontier.contains(cell)) color = FRONTIER;
                    if (path.contains(cell)) color = PATH;
                    if (cell.equals(model.start())) color = START;
                    if (cell.equals(model.goal())) color = GOAL;
                    int x = left + column * size;
                    int y = top + row * size;
                    g.setColor(color);
                    g.fillRect(x, y, size, size);
                    g.setColor(new Color(207, 216, 225));
                    g.drawRect(x, y, size, size);
                    if (cell.equals(current) && size >= 5) {
                        g.setColor(new Color(25, 63, 101));
                        g.drawRect(x + 1, y + 1, size - 2, size - 2);
                    }

                    String label = "";
                    if (cell.equals(model.start())) label = "S";
                    if (cell.equals(model.goal())) label = cell.equals(model.start()) ? "S/G" : "G";
                    boolean whiteText = path.contains(cell) || cell.equals(model.start()) || cell.equals(model.goal());
                    g.setColor(whiteText ? Color.WHITE : new Color(64, 71, 78));
                    var metrics = g.getFontMetrics();
                    if (size >= 16) {
                        g.drawString(label, x + (size - metrics.stringWidth(label)) / 2,
                                y + (size - metrics.getHeight()) / 2 + metrics.getAscent());
                    }
                }
            }
            for (int segment = 0; segment < routePaths.size(); segment++) {
                if (selectedSegment >= 0 && segment != selectedSegment) { continue; }
                List<Cell> cells = routePaths.get(segment);
                g.setColor(routeReplay ? COMPLETED_LEG : PATH);
                g.setStroke(new BasicStroke(Math.max(2f, size * (routeReplay ? 0.07f : 0.12f)), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                for (int i = 1; i < cells.size(); i++) {
                    Cell a = cells.get(i - 1), b = cells.get(i);
                    g.drawLine(left + a.column() * size + size / 2, top + a.row() * size + size / 2,
                            left + b.column() * size + size / 2, top + b.row() * size + size / 2);
                }
            }
            if (!routePaths.isEmpty() && size >= 16) {
                for (Cell endpoint : model.start().equals(model.goal()) ? List.of(model.start()) : List.of(model.start(), model.goal())) {
                    String label = endpoint.equals(model.start()) ? endpoint.equals(model.goal()) ? "S/G" : "S" : "G";
                    g.setColor(Color.WHITE); var metrics = g.getFontMetrics();
                    g.drawString(label, left + endpoint.column() * size + (size - metrics.stringWidth(label)) / 2,
                            top + endpoint.row() * size + (size - metrics.getHeight()) / 2 + metrics.getAscent());
                }
            }
            // Numbered markers supplement colors; repeated positions retain every index in the tooltip/list.
            for (int i = 0; i < waypoints.size(); i++) {
                Cell cell = waypoints.get(i);
                if (waypoints.subList(0, i).contains(cell)) { continue; }
                int x = left + cell.column() * size, y = top + cell.row() * size;
                int diameter = Math.max(3, Math.min(size - 2, 28));
                g.setColor(new Color(36, 43, 58));
                g.fillOval(x + (size - diameter) / 2, y + (size - diameter) / 2, diameter, diameter);
                if (size >= 16) {
                    String label = (cell.equals(model.start()) ? "S" : cell.equals(model.goal()) ? "G" : "")
                            + (i + 1) + (waypoints.subList(i + 1, waypoints.size()).contains(cell) ? "+" : "");
                    g.setFont(getFont().deriveFont(Font.BOLD, Math.max(9f, Math.min(14f, size * 0.36f))));
                    g.setColor(Color.WHITE); var metrics = g.getFontMetrics();
                    g.drawString(label, x + (size - metrics.stringWidth(label)) / 2,
                            y + (size - metrics.getHeight()) / 2 + metrics.getAscent());
                }
            }
            // Center costs as in the original comparison view; S/G and waypoint identities take priority.
            // Tiny cells and identity markers retain exact costs in hover details.
            if (size >= 16) {
                g.setFont(getFont().deriveFont(Font.BOLD, Math.max(9f, Math.min(17f, size * 0.40f))));
                var metrics = g.getFontMetrics();
                for (int row = 0; row < model.rows(); row++) {
                    for (int column = 0; column < model.columns(); column++) {
                        Cell cell = new Cell(row, column); int cost = model.costAt(cell);
                        boolean identity = cell.equals(model.start()) || cell.equals(model.goal()) || waypoints.contains(cell);
                        if (cost == 0 || !showAllCosts && cost == 1 || identity) continue;
                        String label = Integer.toString(cost);
                        int x = left + column * size + (size - metrics.stringWidth(label)) / 2;
                        int y = top + row * size + (size - metrics.getHeight()) / 2 + metrics.getAscent();
                        if (routePaths.stream().anyMatch(segment -> segment.contains(cell))) {
                            g.setColor(path.contains(cell) ? PATH : frontier.contains(cell) ? FRONTIER : explored.contains(cell) ? EXPLORED : PLAIN);
                            g.fillRect(x - 2, y - metrics.getAscent(), metrics.stringWidth(label) + 4, metrics.getHeight());
                        }
                        g.setColor(path.contains(cell) ? Color.WHITE : new Color(64, 71, 78));
                        g.drawString(label, x, y);
                    }
                }
            }
        } finally {
            g.dispose();
        }
    }
}
