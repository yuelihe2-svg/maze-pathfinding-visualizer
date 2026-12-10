package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.persistence.HistoryEntry;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javax.swing.table.AbstractTableModel;

/** Compact history rows; the selected-record details show every stored metric and version. */
public final class HistoryTableModel extends AbstractTableModel {
    private static final String[] COLUMNS = {"ID", "Name", "Saved", "Map version", "Left result", "Right result"};
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
    private List<HistoryEntry> entries = List.of();
    public void update(List<HistoryEntry> entries) { this.entries = List.copyOf(entries); fireTableDataChanged(); }
    public HistoryEntry entry(int row) { return entries.get(row); }
    @Override public int getRowCount() { return entries.size(); }
    @Override public int getColumnCount() { return COLUMNS.length; }
    @Override public String getColumnName(int column) { return COLUMNS[column]; }
    @Override public Class<?> getColumnClass(int column) { return column == 0 || column == 3 ? Long.class : String.class; }
    @Override public Object getValueAt(int row, int column) {
        HistoryEntry entry = entries.get(row);
        return switch (column) {
            case 0 -> entry.id(); case 1 -> entry.name(); case 2 -> TIME.format(entry.savedAt());
            case 3 -> entry.mapVersionId(); case 4 -> summary(entry.left()); case 5 -> summary(entry.right());
            default -> throw new IndexOutOfBoundsException("Unknown history column");
        };
    }
    private static String summary(HistoryEntry.RunSummary run) {
        return run.algorithm() + " · " + run.outcome() + (run.cost().isPresent()
                ? " · " + run.moves().orElseThrow() + " moves / cost " + run.cost().orElseThrow() : " · —");
    }
}
