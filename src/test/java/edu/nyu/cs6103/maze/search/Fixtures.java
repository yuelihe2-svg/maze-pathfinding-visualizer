package edu.nyu.cs6103.maze.search;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GridModel;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.stream.Stream;

final class Fixtures {
    record Fixture(String id, GridSnapshot grid, int minimumMoves, int minimumCost) {
        @Override public String toString() { return id; }
    }

    static Stream<Fixture> all() {
        return List.of("f1-open", "f1-obstacles", "f2-weighted", "f3-unreachable", "f4-same-endpoint",
                "f5-improvement", "f6-boundary", "f6-maximum").stream().map(Fixtures::load);
    }

    static Fixture load(String name) {
        Properties properties = new Properties();
        try (InputStream in = Fixtures.class.getResourceAsStream("/fixtures/v1/" + name + ".properties")) {
            properties.load(Objects.requireNonNull(in, name));
        } catch (IOException e) { throw new IllegalStateException(e); }
        Cell start = cell(properties.getProperty("start")), goal = cell(properties.getProperty("goal"));
        GridSnapshot grid;
        if (properties.containsKey("grid")) {
            String[] rows = properties.getProperty("grid").split(";");
            boolean[][] walls = new boolean[rows.length][rows[0].length()];
            int[][] costs = new int[rows.length][rows[0].length()];
            for (int r = 0; r < rows.length; r++) {
                for (int c = 0; c < rows[r].length(); c++) {
                    char ch = rows[r].charAt(c);
                    walls[r][c] = ch == '#';
                    costs[r][c] = ch == '#' ? 1 : ch - '0';
                }
            }
            grid = new GridSnapshot(walls, costs, start, goal);
        } else {
            GridModel model = new GridModel(Integer.parseInt(properties.getProperty("openRows")),
                    Integer.parseInt(properties.getProperty("openColumns")));
            model.setEndpoints(start, goal);
            grid = model.snapshot();
        }
        return new Fixture(properties.getProperty("id"), grid,
                Integer.parseInt(properties.getProperty("minimumMoves")),
                Integer.parseInt(properties.getProperty("minimumCost")));
    }

    private static Cell cell(String encoded) {
        String[] parts = encoded.split(",");
        return new Cell(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
    }

    /** Independent Bellman-Ford oracle: no production frontier, heuristic, or neighbors. */
    static int oracle(GridSnapshot grid, boolean weighted) {
        int count = grid.rows() * grid.columns();
        int[] distance = new int[count];
        Arrays.fill(distance, 1_000_000);
        distance[grid.start().row() * grid.columns() + grid.start().column()] = 0;
        for (int pass = 0; pass < count - 1; pass++) {
            boolean changed = false;
            for (int from = 0; from < count; from++) {
                int row = from / grid.columns(), column = from % grid.columns();
                if (distance[from] == 1_000_000 || grid.isWall(new Cell(row, column))) { continue; }
                for (int[] delta : new int[][]{{-1, 0}, {0, 1}, {1, 0}, {0, -1}}) {
                    int r = row + delta[0], c = column + delta[1];
                    if (r < 0 || c < 0 || r >= grid.rows() || c >= grid.columns()) { continue; }
                    Cell next = new Cell(r, c);
                    if (grid.isWall(next)) { continue; }
                    int index = r * grid.columns() + c;
                    int candidate = distance[from] + (weighted ? grid.terrainCost(next) : 1);
                    if (candidate < distance[index]) { distance[index] = candidate; changed = true; }
                }
            }
            if (!changed) { break; }
        }
        int answer = distance[grid.goal().row() * grid.columns() + grid.goal().column()];
        return answer == 1_000_000 ? -1 : answer;
    }
}
