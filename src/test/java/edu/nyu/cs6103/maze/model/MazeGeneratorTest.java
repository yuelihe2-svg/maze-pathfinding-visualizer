package edu.nyu.cs6103.maze.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class MazeGeneratorTest {
    @ParameterizedTest
    @CsvSource({"1,1", "1,2", "2,1", "2,2", "3,4", "4,3", "20,24", "25,25", "51,51"})
    void generationIsRepeatableAndAllOpenCellsAreConnected(int rows, int columns) {
        MazeGenerator generator = new MazeGenerator();
        for (double passages : new double[]{0, 0.25, 1}) {
            for (boolean weighted : new boolean[]{false, true}) {
                GenerationSettings settings = new GenerationSettings(rows, columns, 2026L, passages, weighted);
                GridSnapshot first = generator.generate(settings);
                assertEquals(first, generator.generate(settings));
                assertEquals(settings, first.generationSettings().orElseThrow());
                Set<Cell> reached = floodFill(first);
                assertTrue(reached.contains(first.goal()));
                for (int r = 0; r < rows; r++) {
                    for (int c = 0; c < columns; c++) {
                        Cell cell = new Cell(r, c);
                        if (!first.isWall(cell)) { assertTrue(reached.contains(cell)); }
                        assertTrue(Set.of(1, 3, 5).contains(first.terrainCost(cell)));
                        if (!weighted) { assertEquals(1, first.terrainCost(cell)); }
                    }
                }
            }
        }
    }

    @Test
    void seedAndPassageSettingsAffectMapAndEditingClearsReproductionMetadata() {
        MazeGenerator generator = new MazeGenerator();
        GridSnapshot base = generator.generate(new GenerationSettings(25, 25, 7, 0, true));
        GridSnapshot differentSeed = generator.generate(new GenerationSettings(25, 25, 8, 0, true));
        assertFalse(java.util.Arrays.deepEquals(base.copyWalls(), differentSeed.copyWalls()));
        GridSnapshot loops = generator.generate(new GenerationSettings(25, 25, 7, 1, true));
        assertTrue(floodFill(loops).size() > floodFill(base).size());
        Set<Integer> terrain = new HashSet<>();
        for (int[] row : base.copyTerrainCosts()) { for (int cost : row) { terrain.add(cost); } }
        assertEquals(Set.of(1, 3, 5), terrain);
        GridModel editable = new GridModel(base);
        editable.setTerrainCost(editable.start(), 5);
        assertTrue(editable.snapshot().generationSettings().isEmpty());
        assertEquals(base, generator.generate(new GenerationSettings(25, 25, 7, 0, true)));
    }

    @Test
    void rejectsInvalidGenerationInputs() {
        assertThrows(IllegalArgumentException.class, () -> new GenerationSettings(52, 1, 0, 0, false));
        for (double probability : new double[]{-0.1, 1.1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new GenerationSettings(3, 3, 0, probability, false));
        }
    }

    private static Set<Cell> floodFill(GridSnapshot grid) {
        // Independent reachability check: no production search or neighbor helper.
        Set<Cell> reached = new HashSet<>();
        ArrayDeque<Cell> queue = new ArrayDeque<>();
        queue.add(grid.start());
        reached.add(grid.start());
        while (!queue.isEmpty()) {
            Cell cell = queue.remove();
            for (int[] delta : new int[][]{{-1, 0}, {0, 1}, {1, 0}, {0, -1}}) {
                int r = cell.row() + delta[0], c = cell.column() + delta[1];
                if (r < 0 || c < 0 || r >= grid.rows() || c >= grid.columns()) { continue; }
                Cell next = new Cell(r, c);
                if (!grid.isWall(next) && reached.add(next)) { queue.add(next); }
            }
        }
        return reached;
    }
}
