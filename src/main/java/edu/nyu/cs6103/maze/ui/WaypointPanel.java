package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.execution.RouteUpdate;
import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridModel;
import edu.nyu.cs6103.maze.planning.RouteRequest;
import edu.nyu.cs6103.maze.planning.RouteResult;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

/** Ordered targets and final segment inspection; shared map editing stays in VisualizerPanel. */
final class WaypointPanel extends JPanel {
    final DefaultListModel<Cell> points = new DefaultListModel<>();
    final JList<Cell> pointList = new JList<>(points);
    final JSpinner row = new JSpinner(new SpinnerNumberModel(0, 0, 50, 1));
    final JSpinner column = new JSpinner(new SpinnerNumberModel(0, 0, 50, 1));
    final JButton add = new JButton("Add"), replace = new JButton("Move selected"), remove = new JButton("Remove");
    final JButton up = new JButton("Move up"), down = new JButton("Move down"), clear = new JButton("Clear points");
    final JComboBox<Algorithm> algorithm = new JComboBox<>(new Algorithm[]{Algorithm.ASTAR, Algorithm.DIJKSTRA});
    final JButton plan = new JButton("Plan route"), cancel = new JButton("Cancel route"), all = new JButton("Show all segments");
    final JLabel endpoints = new JLabel(), count = new JLabel();
    final JTextArea message = new JTextArea("Add waypoints, then plan. With no waypoints, plan directly from S to G.", 3, 30);
    final DefaultTableModel segmentModel = new DefaultTableModel(new String[]{"Leg", "From", "To", "Outcome", "Moves", "Cost"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    final JTable segments = new JTable(segmentModel);
    final GridPanel grid;
    RouteResult result;
    private GridModel model;
    private final Runnable invalidated;
    private boolean editable = true, busy;

    WaypointPanel(GridModel model, Runnable invalidated, Consumer<RouteRequest> start, Runnable stop) {
        super(new BorderLayout(12, 8));
        this.model = model; this.invalidated = invalidated;
        grid = new GridPanel(model, this::addPoint); grid.setDragPainting(false);
        grid.getAccessibleContext().setAccessibleName("Ordered waypoint route map");
        setBorder(BorderFactory.createEmptyBorder(10, 8, 8, 8));
        add(new JLabel("<html>Click an open cell to add a numbered waypoint (maximum 8). Route follows list order.<br>Use coordinates to add or move points with the keyboard. Select a result row to inspect one leg.</html>"), BorderLayout.NORTH);

        var controls = new JPanel(); controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        controls.add(line(endpoints)); controls.add(line(count));
        var algorithmLabel = new JLabel("Algorithm"); algorithmLabel.setLabelFor(algorithm);
        controls.add(line(algorithmLabel, algorithm)); controls.add(line(plan, cancel));
        pointList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        pointList.setVisibleRowCount(8);
        pointList.setCellRenderer(new DefaultListCellRenderer() {
            @Override public java.awt.Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focused) {
                return super.getListCellRendererComponent(list, (index + 1) + "   " + coordinate((Cell) value), index, selected, focused);
            }
        });
        var pointScroll = new JScrollPane(pointList); pointScroll.setPreferredSize(new Dimension(280, 140));
        pointScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 180)); controls.add(pointScroll);
        controls.add(line(up, down)); controls.add(line(remove, clear));
        var rowLabel = new JLabel("Row"); rowLabel.setLabelFor(row);
        var colLabel = new JLabel("Column"); colLabel.setLabelFor(column);
        for (JSpinner spinner : List.of(row, column)) { ((JSpinner.DefaultEditor) spinner.getEditor()).getTextField().setColumns(3); }
        controls.add(line(rowLabel, row, colLabel, column));
        controls.add(line(add, replace)); controls.add(line(new JLabel("Coordinates start at 0.")));
        controls.add(line(new JLabel("Results stay in this session.")));
        var sidebar = new JScrollPane(controls); sidebar.setPreferredSize(new Dimension(310, 400));
        sidebar.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        add(sidebar, BorderLayout.WEST);

        var view = new JPanel(new BorderLayout(0, 6)); view.add(grid, BorderLayout.CENTER);
        var details = new JPanel(new BorderLayout(0, 4));
        details.add(line(all, new JLabel("Overlapping legs: select a row to isolate.")), BorderLayout.NORTH);
        segments.setRowHeight(25); segments.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        var tableScroll = new JScrollPane(segments); tableScroll.setColumnHeaderView(segments.getTableHeader());
        tableScroll.setPreferredSize(new Dimension(450, 120)); details.add(tableScroll, BorderLayout.CENTER);
        view.add(details, BorderLayout.SOUTH); add(view, BorderLayout.CENTER);
        message.setEditable(false); message.setLineWrap(true); message.setWrapStyleWord(true);
        message.setBackground(UIManager.getColor("Panel.background"));
        message.getAccessibleContext().setAccessibleName("Route outcome and input errors");
        var messageScroll = new JScrollPane(message); messageScroll.setBorder(BorderFactory.createEmptyBorder());
        messageScroll.setPreferredSize(new Dimension(600, 60)); add(messageScroll, BorderLayout.SOUTH);
        pointList.getAccessibleContext().setAccessibleName("Waypoints in visit order");
        segments.getAccessibleContext().setAccessibleName("Route segment outcomes and costs");
        pointList.addListSelectionListener(event -> {
            Cell selected = pointList.getSelectedValue();
            if (selected != null) { row.setValue(selected.row()); column.setValue(selected.column()); }
            refreshControls();
        });
        add.addActionListener(event -> fromCoordinates(false)); replace.addActionListener(event -> fromCoordinates(true));
        up.addActionListener(event -> move(-1)); down.addActionListener(event -> move(1));
        remove.addActionListener(event -> {
            if (!editable || pointList.isSelectionEmpty()) { return; }
            int index = pointList.getSelectedIndex(); invalidated.run(); points.remove(index);
            pointList.setSelectedIndex(Math.min(index, points.size() - 1)); pointsChanged();
        });
        clear.addActionListener(event -> { if (editable && !points.isEmpty()) { invalidated.run(); points.clear(); pointsChanged(); } });
        algorithm.addActionListener(event -> { if (editable) { invalidated.run(); } });
        plan.addActionListener(event -> {
            if (busy || !editable) { return; }
            try { start.accept(new RouteRequest(this.model.snapshot(), waypoints(), (Algorithm) algorithm.getSelectedItem())); }
            catch (RuntimeException failure) { message.setText("Cannot plan: " + failure.getMessage()); }
        });
        cancel.addActionListener(event -> stop.run());
        all.addActionListener(event -> { segments.clearSelection(); showSegments(); });
        segments.getSelectionModel().addListSelectionListener(event -> showSegments());
        pointList.getInputMap().put(KeyStroke.getKeyStroke("DELETE"), "remove-point");
        pointList.getActionMap().put("remove-point", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) { if (remove.isEnabled()) { remove.doClick(0); } }
        });
        mapChanged(model, false);
    }

    List<Cell> waypoints() { return java.util.Collections.list(points.elements()); }

    void addPoint(Cell cell) {
        if (!editable) { return; }
        if (!model.snapshot().isOpen(cell)) { message.setText("Choose an open cell; walls cannot be waypoints."); return; }
        if (points.size() == RouteRequest.MAX_WAYPOINTS) { message.setText("Maximum 8 waypoints. Remove a point before adding another."); return; }
        invalidated.run(); points.addElement(cell); pointList.setSelectedIndex(points.size() - 1); pointsChanged();
    }

    private void fromCoordinates(boolean moving) {
        if (!editable || moving && pointList.isSelectionEmpty()) { return; }
        try {
            row.commitEdit(); column.commitEdit(); Cell cell = new Cell((int) row.getValue(), (int) column.getValue());
            if (!model.snapshot().isOpen(cell)) { message.setText("Choose coordinates of an open cell."); return; }
            if (!moving) { addPoint(cell); }
            else {
                int index = pointList.getSelectedIndex(); invalidated.run(); points.set(index, cell);
                pointList.setSelectedIndex(index); pointsChanged();
            }
        } catch (Exception failure) { message.setText("Enter a valid row and column within the map."); }
    }

    private void move(int offset) {
        int index = pointList.getSelectedIndex(), next = index + offset;
        if (!editable || index < 0 || next < 0 || next >= points.size()) { return; }
        Cell selected = points.get(index); invalidated.run();
        points.set(index, points.get(next)); points.set(next, selected); pointList.setSelectedIndex(next); pointsChanged();
    }

    private void pointsChanged() {
        grid.setWaypoints(waypoints()); count.setText("Visit order · " + points.size() + " / 8 waypoints");
        message.setText("Waypoints updated. Plan route to compute the new ordered path."); refreshControls();
    }

    void mapChanged(GridModel model, boolean replacement) {
        this.model = model; grid.setModel(model);
        var snapshot = model.snapshot();
        int removed = 0;
        for (int i = points.size() - 1; i >= 0; i--) {
            if (replacement || !snapshot.isOpen(points.get(i))) { points.remove(i); removed++; }
        }
        var rowModel = (SpinnerNumberModel) row.getModel(); var colModel = (SpinnerNumberModel) column.getModel();
        rowModel.setMaximum(model.rows() - 1); colModel.setMaximum(model.columns() - 1);
        row.setValue(Math.min((int) row.getValue(), model.rows() - 1)); column.setValue(Math.min((int) column.getValue(), model.columns() - 1));
        endpoints.setText("S " + coordinate(model.start()) + " → G " + coordinate(model.goal()));
        clearResult(); grid.setWaypoints(waypoints()); count.setText("Visit order · " + points.size() + " / 8 waypoints");
        if (removed > 0) { message.setText(replacement ? "Map replaced; waypoints cleared. Add points for this map." : "Removed waypoints covered by walls. Plan again."); }
        refreshControls();
    }

    void clearResult() {
        result = null; segmentModel.setRowCount(0); grid.clearResult();
        message.setText("Plan route to compute results for the current map and waypoint order."); refreshControls();
    }

    void accept(RouteUpdate update) {
        switch (update.state()) {
            case RUNNING -> message.setText("Planning " + update.request().segmentCount() + " ordered legs...");
            case CANCELLED -> { clearResult(); message.setText("Route cancelled. No complete route or total cost is available. Plan again to retry."); }
            case ERROR -> { clearResult(); message.setText("Planning failed: " + update.errorMessage() + ". Plan again to retry."); }
            case FINISHED -> {
                result = update.result().orElseThrow(); segmentModel.setRowCount(0);
                for (int i = 0; i < result.request().segmentCount(); i++) {
                    var leg = i < result.segments().size() ? result.segments().get(i) : null;
                    segmentModel.addRow(new Object[]{i + 1, coordinate(result.request().segmentStart(i)), coordinate(result.request().segmentGoal(i)),
                            leg == null ? "NOT RUN" : leg.outcome().toString(),
                            leg == null || leg.pathLength().isEmpty() ? "—" : leg.pathLength().getAsInt(),
                            leg == null || leg.pathCost().isEmpty() ? "—" : leg.pathCost().getAsInt()});
                }
                message.setText(result.outcome() == SearchOutcome.FOUND
                        ? "Complete route: " + result.pathLength().orElseThrow() + " moves / cost " + result.pathCost().orElseThrow()
                            + " · " + result.segments().size() + " legs · explored " + result.totalExploredCells() + " (sum across legs)."
                        : "No complete route: leg " + (result.failedSegmentIndex().orElseThrow() + 1)
                            + " is unreachable. Earlier legs are diagnostic only; total moves/cost unavailable.");
                showSegments(); refreshControls();
            }
        }
    }

    private void showSegments() {
        if (result == null) { return; }
        grid.showRoute(result.segments().stream().map(s -> s.path()).toList(), segments.getSelectedRow());
    }

    void setAvailability(boolean busy, boolean editable, boolean routeRunning) {
        this.busy = busy; this.editable = editable; cancel.setEnabled(routeRunning); refreshControls();
    }

    private void refreshControls() {
        int index = pointList.getSelectedIndex();
        add.setEnabled(editable && points.size() < 8); replace.setEnabled(editable && index >= 0);
        remove.setEnabled(editable && index >= 0); clear.setEnabled(editable && !points.isEmpty());
        up.setEnabled(editable && index > 0); down.setEnabled(editable && index >= 0 && index < points.size() - 1);
        row.setEnabled(editable); column.setEnabled(editable); algorithm.setEnabled(editable); pointList.setEnabled(editable);
        plan.setEnabled(editable && !busy); all.setEnabled(result != null); segments.setEnabled(result != null);
    }

    private static String coordinate(Cell cell) { return "(" + cell.row() + ", " + cell.column() + ")"; }
    private static JPanel line(java.awt.Component... controls) {
        var panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3)); panel.setAlignmentX(LEFT_ALIGNMENT);
        for (var control : controls) { panel.add(control); } return panel;
    }
}
