package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.execution.ComparisonResult;
import edu.nyu.cs6103.maze.model.GridModel;
import edu.nyu.cs6103.maze.model.SampleMaps;
import edu.nyu.cs6103.maze.search.Algorithm;
import edu.nyu.cs6103.maze.search.SearchResult;
import java.time.Instant;
import java.util.Set;
import java.util.stream.Stream;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import static org.junit.jupiter.api.Assertions.*;

class ComparisonPlaybackTest {
    static Stream<Arguments> pairs() {
        return Stream.of(Algorithm.values()).flatMap(left -> Stream.of(Algorithm.values())
                .filter(right -> left != right).map(right -> Arguments.of(left, right)));
    }

    @ParameterizedTest @MethodSource("pairs")
    void allDistinctPairsAdvanceTogetherAndRetainFinishedSide(Algorithm left, Algorithm right) throws Exception {
        var map = SampleMaps.weightedDetour();
        var result = new ComparisonResult(1, Instant.now(), map, left.search(map), right.search(map));
        SwingUtilities.invokeAndWait(() -> {
            try (var playback = new ComparisonPlayback(() -> { })) {
                playback.load(result, false);
                int ticks = Math.max(result.left().steps().size(), result.right().steps().size());
                ComparisonPlayback.View fixedLeft = null, fixedRight = null;
                for (int step = 1; step <= ticks; step++) {
                    playback.step();
                    assertEquals(Math.min(step, result.left().steps().size()), playback.left().processed());
                    assertEquals(Math.min(step, result.right().steps().size()), playback.right().processed());
                    if (fixedLeft != null) { assertEquals(fixedLeft, playback.left()); }
                    if (fixedRight != null) { assertEquals(fixedRight, playback.right()); }
                    if (playback.left().finished()) { fixedLeft = playback.left(); }
                    if (playback.right().finished()) { fixedRight = playback.right(); }
                }
                assertTrue(playback.finished()); assertFalse(playback.canAdvance());
                assertEquals(Set.copyOf(result.left().path()), playback.left().path());
                assertEquals(Set.copyOf(result.right().path()), playback.right().path());
                assertEquals(result.left().exploredCells(), playback.left().visited().size());
                assertEquals(result.right().exploredCells(), playback.right().visited().size());
            }
        });
    }

    @Test void sharedClockHonorsPauseStepSpeedAndReset() throws Exception {
        var map = SampleMaps.weightedDetour();
        var comparison = new ComparisonResult(1, Instant.now(), map, Algorithm.BFS.search(map), Algorithm.ASTAR.search(map));
        SwingUtilities.invokeAndWait(() -> {
            try (var playback = new ComparisonPlayback(() -> { })) {
                playback.load(comparison, false); playback.play(); playback.tick(); playback.pause();
                var left = playback.left(); var right = playback.right(); playback.tick();
                assertEquals(left, playback.left()); assertEquals(right, playback.right());
                assertEquals(1, left.processed()); assertFalse(playback.playing());
                playback.step(); assertEquals(2, playback.left().processed()); assertEquals(2, playback.right().processed());
                playback.setStepsPerSecond(100); assertEquals(10, playback.delayMillis());
                assertThrows(IllegalArgumentException.class, () -> playback.setStepsPerSecond(0));
                playback.play(); playback.reset(); assertFalse(playback.playing());
                assertEquals(0, playback.left().processed()); assertEquals(Set.of(map.start()), playback.left().frontier());
                playback.finish(); assertTrue(playback.finished()); assertFalse(playback.playing());
                playback.clear(); assertFalse(playback.loaded()); assertFalse(playback.canAdvance());
            }
        });
    }

    @Test void noPathSingleCellAndOperationalErrorDoNotLeavePlaybackWaiting() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try (var playback = new ComparisonPlayback(() -> { })) {
                for (var map : java.util.List.of(SampleMaps.unreachable(), new GridModel(1, 1).snapshot())) {
                    playback.load(new ComparisonResult(1, Instant.now(), map, Algorithm.BFS.search(map), Algorithm.ASTAR.search(map)), false);
                    playback.finish(); assertTrue(playback.finished());
                    assertEquals(map.rows() == 1, playback.left().result().pathCost().isPresent());
                }
                var map = SampleMaps.weightedDetour();
                playback.load(new ComparisonResult(2, Instant.now(), map, SearchResult.error(Algorithm.BFS, "controlled failure"), Algorithm.ASTAR.search(map)), false);
                assertTrue(playback.left().finished()); assertTrue(playback.left().path().isEmpty());
                playback.finish(); assertTrue(playback.finished()); assertEquals(6, playback.right().result().pathCost().orElseThrow());
            }
        });
    }

    @Test void historicalResultsShowStoredPathsWithoutInventingReplay() throws Exception {
        var map = SampleMaps.weightedDetour();
        var comparison = new ComparisonResult(1, Instant.now(), map,
                Algorithm.BFS.search(map, false, () -> false), Algorithm.ASTAR.search(map, false, () -> false));
        SwingUtilities.invokeAndWait(() -> {
            try (var playback = new ComparisonPlayback(() -> { })) {
                playback.load(comparison, true); assertTrue(playback.finished()); assertFalse(playback.canAdvance());
                assertEquals(Set.copyOf(comparison.left().path()), playback.left().path());
                assertEquals(comparison.left().exploredCells(), playback.left().processed());
                assertTrue(playback.left().visited().isEmpty()); playback.play(); assertFalse(playback.playing());
                assertThrows(IllegalArgumentException.class, () -> playback.load(comparison, false));
                assertFalse(playback.loaded());
            }
        });
    }
}
