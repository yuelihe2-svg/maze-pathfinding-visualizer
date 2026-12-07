package edu.nyu.cs6103.maze.app;

import edu.nyu.cs6103.maze.ui.MazeFrame;
import java.awt.GraphicsEnvironment;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/** Desktop entry point; search and model tests do not need a display. */
public final class Main {
    private Main() { }

    public static void main(String[] args) {
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("The visualizer needs a desktop display. Run ./mvnw verify for headless tests.");
            System.exit(1);
        }
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // The standard cross-platform Swing look and feel is an acceptable fallback.
            }
            new MazeFrame().setVisible(true);
        });
    }
}
