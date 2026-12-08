package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.demo.DemoMaps;
import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridModel;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.PathValidator;
import java.awt.image.BufferedImage;
import java.awt.event.MouseEvent;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GridPanelIntegrationTest {
    @Test
    void starterPanelConsumesAllFourSearchResultsAndRemainsEditable() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            GridModel model = DemoMaps.weightedDetour();
            Cell edited = new Cell(0, 0);
            GridPanel panel = new GridPanel(model, cell -> model.setCost(cell, 3));
            panel.setSize(820, 440);
            BufferedImage canvas = new BufferedImage(820, 440, BufferedImage.TYPE_INT_ARGB);
            for (Algorithm algorithm : Algorithm.values()) {
                var result = algorithm.search(model.snapshot());
                assertTrue(PathValidator.validateResult(model.snapshot(), result).valid());
                panel.showResult(result);
                var graphics = canvas.createGraphics();
                try { panel.paint(graphics); } finally { graphics.dispose(); }
            }
            panel.clearResult();
            // Center of (0,0) for this panel's 9x15 map; verify the existing brush adapter.
            panel.dispatchEvent(new MouseEvent(panel, MouseEvent.MOUSE_PRESSED, 0, 0,
                    100, 36, 1, false, MouseEvent.BUTTON1));
            assertEquals(3, model.costAt(edited));
            assertNotNull(panel.getToolTipText(new MouseEvent(panel, MouseEvent.MOUSE_MOVED,
                    0, 0, 100, 36, 0, false)));
            panel.setModel(new GridModel(51, 51));
            var graphics = canvas.createGraphics();
            try { panel.paint(graphics); } finally { graphics.dispose(); }
        });
    }
}
