package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.execution.SessionUpdate;
import java.util.List;
import java.util.Locale;
import javax.swing.table.AbstractTableModel;

/** Session-only batch metrics; unavailable moves/cost are never displayed as zero. */
public final class BatchTableModel extends AbstractTableModel {
    private static final String[] COLUMNS = {"Map", "Algorithm", "Outcome", "Moves", "Cost", "Explored", "Search (ms)",
            "Rows", "Columns", "Seed", "Terrain", "Passages"};
    private List<SessionUpdate.Run> rows = List.of();

    public void update(SessionUpdate update) {
        rows = update.runs();
        fireTableDataChanged();
    }

    @Override public int getRowCount() { return rows.size(); }
    @Override public int getColumnCount() { return COLUMNS.length; }
    @Override public String getColumnName(int column) { return COLUMNS[column]; }

    @Override public Object getValueAt(int rowIndex, int columnIndex) {
        var row = rows.get(rowIndex);
        if (columnIndex == 0) { return row.mapId(); }
        if (columnIndex == 1) { return row.algorithm(); }
        if (columnIndex >= 7) {
            var settings = row.snapshot().generationSettings();
            return switch (columnIndex) {
                case 7 -> row.snapshot().rows(); case 8 -> row.snapshot().columns();
                case 9 -> settings.map(value -> Long.toString(value.seed())).orElse("-");
                case 10 -> settings.map(value -> value.weightedTerrain() ? "Weighted" : "Uniform").orElse("Preset");
                case 11 -> settings.map(value -> Double.toString(value.extraPassageProbability())).orElse("-");
                default -> throw new IndexOutOfBoundsException("Unknown batch column");
            };
        }
        if (row.result().isEmpty()) { return columnIndex == 2 ? "Pending" : "-"; }
        var result = row.result().orElseThrow();
        return switch (columnIndex) {
            case 2 -> result.outcome();
            case 3 -> result.pathLength().isPresent() ? result.pathLength().getAsInt() : "-";
            case 4 -> result.pathCost().isPresent() ? result.pathCost().getAsInt() : "-";
            case 5 -> result.exploredCells();
            case 6 -> String.format(Locale.ROOT, "%.3f", result.elapsedNanos() / 1_000_000.0);
            default -> throw new IndexOutOfBoundsException("Unknown batch column");
        };
    }
}
