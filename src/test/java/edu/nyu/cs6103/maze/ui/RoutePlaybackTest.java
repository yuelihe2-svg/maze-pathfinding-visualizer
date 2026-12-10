package edu.nyu.cs6103.maze.ui;

import edu.nyu.cs6103.maze.model.*;
import edu.nyu.cs6103.maze.planning.*;
import edu.nyu.cs6103.maze.search.*;
import java.util.*;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RoutePlaybackTest {
    private static RouteResult route(Algorithm algorithm) {
        return new RoutePlanner().plan(new RouteRequest(SampleMaps.weightedDetour(),
                List.of(new Cell(0, 3), new Cell(0, 1)), algorithm));
    }

    @Test void everyFrameMatchesRecordedSearchAndEachLegHasFreshState() throws Exception {
        for (var algorithm : List.of(Algorithm.ASTAR, Algorithm.DIJKSTRA)) {
            var route = route(algorithm);
            SwingUtilities.invokeAndWait(() -> {
                try (var playback = new RoutePlayback(() -> { })) {
                    playback.load(route); assertEquals(0, playback.position());
                    assertEquals(Set.of(route.request().map().start()), playback.view().frontier());
                    int total = 0;
                    for (int leg = 0; leg < route.segments().size(); leg++) {
                        var result = route.segments().get(leg);
                        Set<Cell> visited = new HashSet<>(), frontier = new HashSet<>(Set.of(route.request().segmentStart(leg)));
                        Map<Cell, DistanceUpdate> distances = new HashMap<>();
                        for (var step : result.steps()) {
                            visited.add(step.processed()); frontier.remove(step.processed()); frontier.addAll(step.frontierAdded());
                            step.distanceUpdates().forEach(d -> distances.put(d.cell(), d));
                            playback.step(); total++;
                            var view = playback.view();
                            assertEquals(leg, playback.leg()); assertEquals(total, playback.position());
                            assertEquals(step.processed(), view.current()); assertEquals(visited, view.visited());
                            assertEquals(frontier, view.frontier()); assertEquals(distances, view.distances());
                            assertEquals(route.segments().subList(0, leg).stream().map(s -> s.path()).toList(), playback.completedPaths());
                            assertEquals(view.finished() ? new HashSet<>(result.path()) : Set.of(), view.path());
                        }
                    }
                    assertEquals(total, playback.totalSteps()); assertTrue(playback.finished());
                    assertFalse(playback.canAdvance()); playback.step(); assertEquals(total, playback.position());
                }
            });
        }
    }

    @Test void seekingAcrossLegBoundariesReproducesEveryFrameAndPauses() throws Exception {
        var route = route(Algorithm.ASTAR);
        SwingUtilities.invokeAndWait(() -> {
            try (var playback = new RoutePlayback(() -> { })) {
                playback.load(route);
                var frames = new ArrayList<ComparisonPlayback.View>(); var legs = new ArrayList<Integer>();
                frames.add(playback.view()); legs.add(playback.leg());
                while (playback.canAdvance()) { playback.step(); frames.add(playback.view()); legs.add(playback.leg()); }
                for (int i = frames.size() - 1; i >= 0; i--) {
                    playback.seek(i); assertEquals(frames.get(i), playback.view()); assertEquals(legs.get(i), playback.leg());
                }
                playback.play(); assertTrue(playback.playing()); playback.seek(3); assertFalse(playback.playing());
                assertEquals(frames.get(3), playback.view()); playback.finish(); assertTrue(playback.finished());
                assertThrows(IllegalArgumentException.class, () -> playback.seek(-1));
                assertThrows(IllegalArgumentException.class, () -> playback.seek(playback.totalSteps() + 1));
            }
        });
    }

    @Test void pauseResetClearCloseAndTimerCannotAdvanceInvalidatedResults() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var playback = new RoutePlayback(() -> { }); playback.load(route(Algorithm.DIJKSTRA));
            playback.setStepsPerSecond(100); assertEquals(10, playback.delayMillis());
            assertThrows(IllegalArgumentException.class, () -> playback.setStepsPerSecond(0));
            playback.play(); playback.tick(); assertEquals(1, playback.position());
            playback.pause(); playback.tick(); assertEquals(1, playback.position());
            playback.reset(); assertEquals(0, playback.position()); assertFalse(playback.playing());
            playback.play(); playback.clear(); playback.tick(); assertFalse(playback.loaded()); assertEquals(0, playback.position());
            playback.load(route(Algorithm.ASTAR)); playback.play(); playback.close(); playback.tick();
            assertFalse(playback.playing()); assertFalse(playback.loaded());
        });
    }

    @Test void unreachableLegStopsReplayWithoutInventingLaterSegments() throws Exception {
        var route = new RoutePlanner().plan(new RouteRequest(SampleMaps.unreachable(),
                List.of(new Cell(0, 1), new Cell(2, 1)), Algorithm.ASTAR));
        SwingUtilities.invokeAndWait(() -> {
            try (var playback = new RoutePlayback(() -> { })) {
                playback.load(route); playback.finish();
                assertEquals(1, playback.leg()); assertEquals(SearchOutcome.NO_PATH, playback.view().result().outcome());
                assertTrue(playback.view().path().isEmpty()); assertEquals(1, playback.completedPaths().size());
                assertEquals(route.totalExploredCells(), playback.position()); assertTrue(playback.finished());
            }
        });
    }

    @Test void repeatedTargetsAndEightZeroLengthLegsStillReplayRealProcessing() throws Exception {
        var map = new GridModel(1, 1).snapshot();
        var route = new RoutePlanner().plan(new RouteRequest(map, Collections.nCopies(8, map.start()), Algorithm.ASTAR));
        SwingUtilities.invokeAndWait(() -> {
            try (var playback = new RoutePlayback(() -> { })) {
                playback.load(route); assertEquals(9, playback.totalSteps());
                for (int i = 0; i < 9; i++) {
                    playback.step(); assertEquals(i, playback.leg()); assertEquals(1, playback.view().visited().size());
                }
                assertTrue(playback.finished()); assertEquals(0, route.pathCost().orElseThrow());
            }
        });
    }

    @Test void rejectsMetricsOnlyRoutesAndCanLoadBothOptimizedAndOriginalTraces() throws Exception {
        var request = route(Algorithm.ASTAR).request();
        var comparison = new RouteOptimizer().optimize(request);
        SwingUtilities.invokeAndWait(() -> {
            try (var playback = new RoutePlayback(() -> { })) {
                assertThrows(IllegalArgumentException.class, () -> playback.load(new RoutePlanner().plan(request, SearchOptions.metricsOnly())));
                assertFalse(playback.loaded());
                playback.load(comparison.optimized().orElseThrow()); playback.finish();
                assertEquals(6, comparison.optimized().orElseThrow().pathCost().orElseThrow());
                playback.load(comparison.original().orElseThrow()); assertEquals(0, playback.position());
                assertFalse(playback.playing()); assertEquals(0, playback.leg());
            }
        });
    }

    @Test void maximumMapEightTargetsSupportBackwardSeekingWithoutLostSteps() throws Exception {
        var map = new GridModel(51, 51).snapshot();
        var route = new RoutePlanner().plan(new RouteRequest(map, List.of(new Cell(50, 0), new Cell(0, 50),
                new Cell(25, 25), new Cell(0, 0), new Cell(50, 50), new Cell(25, 0), new Cell(0, 25), new Cell(50, 25)), Algorithm.DIJKSTRA));
        SwingUtilities.invokeAndWait(() -> {
            try (var playback = new RoutePlayback(() -> { })) {
                playback.load(route); playback.finish(); var end = playback.view();
                assertEquals(route.totalExploredCells(), playback.position());
                playback.seek(1); assertEquals(0, playback.leg()); assertEquals(1, playback.view().processed());
                playback.finish(); assertEquals(end, playback.view());
            }
        });
    }
}
