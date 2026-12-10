package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.execution.BatchReport;
import edu.nyu.cs6103.maze.execution.SessionUpdate;
import java.util.List;
import javax.swing.table.AbstractTableModel;

public final class BatchSummaryTableModel extends AbstractTableModel {
    private static final String[] COLUMNS = {"Condition / size", "Terrain", "Passages", "Algorithm", "Found / valid", "Found %",
            "Mean moves", "Mean cost", "Mean explored", "Mean ms", "Cancel / error / pending"};
    private List<BatchReport.Summary> rows = List.of();
    public void update(SessionUpdate update) { rows = BatchReport.summarize(update); fireTableDataChanged(); }
    @Override public int getRowCount() { return rows.size(); }
    @Override public int getColumnCount() { return COLUMNS.length; }
    @Override public String getColumnName(int column) { return COLUMNS[column]; }
    @Override public Class<?> getColumnClass(int column) { return column == 2 || column >= 5 && column <= 9 ? Double.class : String.class; }
    @Override public Object getValueAt(int row, int column) {
        var value = rows.get(row); var key = value.condition();
        return switch (column) {
            case 0 -> key.scenario() + " " + key.rows() + "×" + key.columns();
            case 1 -> key.terrain(); case 2 -> key.passages(); case 3 -> key.algorithm().toString();
            case 4 -> value.found() + " / " + (value.found() + value.noPath()); case 5 -> value.successPercent();
            case 6 -> value.meanMoves(); case 7 -> value.meanCost(); case 8 -> value.meanExplored(); case 9 -> value.meanMillis();
            case 10 -> value.cancelled() + " / " + value.errors() + " / " + value.pending();
            default -> throw new IndexOutOfBoundsException("Unknown summary column");
        };
    }
}
