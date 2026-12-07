package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridModel;
import edu.nyu.cs6103.maze.search.SearchResult;
import java.awt.Color;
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
import java.util.function.Consumer;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/** Paints editor state and a finished search; animated replay is a later E3 task. */
public final class GridPanel extends JPanel {
    private static final Color WALL = new Color(44, 55, 66);
    private static final Color PLAIN = new Color(245, 247, 249);
    private static final Color GRASS = new Color(214, 235, 207);
    private static final Color MUD = new Color(237, 206, 167);
    private static final Color EXPLORED = new Color(216, 234, 250);
    private static final Color PATH = new Color(48, 116, 191);
    private static final Color START = new Color(20, 132, 99);
    private static final Color GOAL = new Color(185, 68, 76);
    private GridModel model;
    private final Set<Cell> explored = new HashSet<>();
    private final Set<Cell> path = new HashSet<>();

    public GridPanel(GridModel model, Consumer<Cell> onPaint) {
        this.model = model;
        setPreferredSize(new Dimension(820, 440));
        setBackground(Color.WHITE);
        setToolTipText("");
        getAccessibleContext().setAccessibleName("Weighted maze editor");
        var mouse = new MouseAdapter() {
            private void paint(MouseEvent event) {
                Cell cell = cellAt(event.getX(), event.getY());
                if (cell != null) onPaint.accept(cell);
            }
            @Override public void mousePressed(MouseEvent event) {
                if (SwingUtilities.isLeftMouseButton(event)) paint(event);
            }
            @Override public void mouseDragged(MouseEvent event) {
                if ((event.getModifiersEx() & InputEvent.BUTTON1_DOWN_MASK) != 0) paint(event);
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
        explored.clear();
        path.clear();
        repaint();
    }

    public void showResult(SearchResult result) {
        explored.clear();
        result.steps().forEach(step -> explored.add(step.processed()));
        path.clear();
        path.addAll(result.path());
        repaint();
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
        return "Row " + cell.row() + ", column " + cell.column() + ": "
                + (model.costAt(cell) == 0 ? "wall" : "entry cost " + model.costAt(cell));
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
                    Color color = switch (cost) {
                        case 0 -> WALL;
                        case 3 -> GRASS;
                        case 5 -> MUD;
                        default -> PLAIN;
                    };
                    if (explored.contains(cell)) color = EXPLORED;
                    if (path.contains(cell)) color = PATH;
                    if (cell.equals(model.start())) color = START;
                    if (cell.equals(model.goal())) color = GOAL;
                    int x = left + column * size;
                    int y = top + row * size;
                    g.setColor(color);
                    g.fillRect(x, y, size, size);
                    g.setColor(new Color(207, 216, 225));
                    g.drawRect(x, y, size, size);

                    String label = cost > 1 ? Integer.toString(cost) : "";
                    if (cell.equals(model.start())) label = "S";
                    if (cell.equals(model.goal())) label = cell.equals(model.start()) ? "S/G" : "G";
                    boolean whiteText = path.contains(cell) || cell.equals(model.start()) || cell.equals(model.goal());
                    g.setColor(whiteText ? Color.WHITE : new Color(64, 71, 78));
                    var metrics = g.getFontMetrics();
                    g.drawString(label, x + (size - metrics.stringWidth(label)) / 2,
                            y + (size - metrics.getHeight()) / 2 + metrics.getAscent());
                }
            }
        } finally {
            g.dispose();
        }
    }
}
