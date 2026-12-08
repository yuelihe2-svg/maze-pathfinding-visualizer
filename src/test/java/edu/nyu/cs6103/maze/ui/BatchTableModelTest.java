package edu.nyu.cs6103.maze.ui;

import static org.junit.jupiter.api.Assertions.*;

import edu.nyu.cs6103.maze.execution.SessionUpdate;
import edu.nyu.cs6103.maze.model.GridModel;
import edu.nyu.cs6103.maze.model.SampleMaps;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import edu.nyu.cs6103.maze.search.SearchResult;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class BatchTableModelTest {
    @Test void tableDistinguishesAZeroCostSuccessFromUnavailableAndUnfinishedMetrics() throws Exception {
        var map = new GridModel(1, 1).snapshot();
        var cancelled = new SearchResult(Algorithm.DFS, SearchOutcome.CANCELLED,
                List.of(), OptionalInt.empty(), 0, List.of(), 0, null);
        var unreachable = SampleMaps.unreachable();
        var update = new SessionUpdate(1, SessionUpdate.Mode.BATCH, Instant.now(), List.of(
                new SessionUpdate.Run("same-endpoint", map, Algorithm.BFS, Optional.of(Algorithm.BFS.search(map))),
                new SessionUpdate.Run("cancelled", map, Algorithm.DFS, Optional.of(cancelled)),
                new SessionUpdate.Run("queued", map, Algorithm.ASTAR, Optional.empty()),
                new SessionUpdate.Run("no-path", unreachable, Algorithm.DIJKSTRA, Optional.of(Algorithm.DIJKSTRA.search(unreachable)))), false);
        SwingUtilities.invokeAndWait(() -> {
            var table = new BatchTableModel();
            table.update(update);
            assertEquals(4, table.getRowCount());
            assertEquals(0, table.getValueAt(0, 3));
            assertEquals(0, table.getValueAt(0, 4));
            for (int row = 1; row < 4; row++) {
                assertEquals("-", table.getValueAt(row, 3));
                assertEquals("-", table.getValueAt(row, 4));
            }
            assertEquals(SearchOutcome.CANCELLED, table.getValueAt(1, 2));
            assertEquals("Pending", table.getValueAt(2, 2));
            assertEquals(SearchOutcome.NO_PATH, table.getValueAt(3, 2));
            assertFalse(table.isCellEditable(0, 0));
        });
    }
}
