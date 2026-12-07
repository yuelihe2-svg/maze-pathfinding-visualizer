package edu.nyu.cs6103.maze.model;

import java.util.List;

/** Small immutable inputs for GUI development and the preset batch. */
public final class SampleMaps {
    private SampleMaps() { }

    public record Sample(String id, String description, GridSnapshot snapshot) { }

    public static List<Sample> presets() {
        return List.of(
                new Sample("uniform-open-v1", "Uniform 3 by 3 grid; shortest route has 4 moves/cost 4",
                        new GridModel(3, 3).snapshot()),
                new Sample("weighted-detour-v1", "4 moves cost 16; a 6-move detour costs 6",
                        weightedDetour()),
                new Sample("unreachable-v1", "An entire wall row separates the endpoints", unreachable()));
    }

    public static GridSnapshot weightedDetour() {
        GridModel model = new GridModel(3, 5);
        model.setEndpoints(new Cell(1, 0), new Cell(1, 4));
        for (int c = 1; c < 4; c++) { model.setTerrainCost(new Cell(1, c), 5); }
        return model.snapshot();
    }

    public static GridSnapshot unreachable() {
        GridModel model = new GridModel(3, 3);
        for (int c = 0; c < 3; c++) { model.setWall(new Cell(1, c), true); }
        return model.snapshot();
    }
}
