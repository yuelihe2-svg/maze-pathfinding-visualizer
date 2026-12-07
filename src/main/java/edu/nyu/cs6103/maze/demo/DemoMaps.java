package edu.nyu.cs6103.maze.demo;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridModel;

public final class DemoMaps {
    private DemoMaps() { }

    /** BFS takes 12 moves at cost 56; Dijkstra takes a 14-move detour at cost 14. */
    public static GridModel weightedDetour() {
        var model = new GridModel(9, 15);
        model.setStart(new Cell(4, 1));
        model.setGoal(new Cell(4, 13));
        for (int column = 2; column <= 12; column++) {
            model.setCost(new Cell(4, column), 5);
        }
        return model;
    }
}
