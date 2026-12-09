package edu.nyu.cs6103.maze.ui;

import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import javax.swing.JFrame;

/** Native window; the same workflow panel is exercised by headless component tests. */
public final class MazeFrame extends JFrame {
    public MazeFrame() { this(Path.of("data", "maze-history.db")); }

    public MazeFrame(Path database) {
        super("Maze Pathfinding Visualizer");
        var visualizer = new VisualizerPanel(database);
        setContentPane(visualizer); setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { visualizer.close(); }
            @Override public void windowClosed(WindowEvent event) { visualizer.close(); }
        });
        var bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setMinimumSize(new Dimension(1000, 680));
        setSize(Math.min(1240, bounds.width), Math.min(860, bounds.height));
        setLocationRelativeTo(null);
    }
}
