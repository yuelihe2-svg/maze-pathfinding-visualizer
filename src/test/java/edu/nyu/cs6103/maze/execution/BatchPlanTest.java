package edu.nyu.cs6103.maze.execution;

import edu.nyu.cs6103.maze.model.MazeGenerator;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

class BatchPlanTest {
    @Test void crossProductPreservesSeedsAndEveryMapCanBeRebuilt() {
        var plan = BatchPlan.parse("1,4x6,51×51", "-9223372036854775808,9223372036854775807", "0,0.25", BatchPlan.Terrain.BOTH);
        assertEquals(24, plan.mapCount()); var samples = plan.generate(() -> false);
        assertEquals(24, samples.size()); assertEquals(24, new HashSet<>(samples.stream().map(sample -> sample.id()).toList()).size());
        var settings = new HashSet<>();
        for (var sample : samples) {
            var recorded = sample.snapshot().generationSettings().orElseThrow();
            assertTrue(settings.add(recorded)); assertEquals(sample.snapshot(), new MazeGenerator().generate(recorded));
            assertTrue(plan.seeds().contains(recorded.seed()));
        }
        assertEquals(samples, plan.generate(() -> false));
        assertThrows(UnsupportedOperationException.class, () -> plan.seeds().add(7L));
    }

    @ParameterizedTest
    @CsvSource(value = {"0;1;0", "52;1;0", "3x;1;0", "3x4x5;1;0", "3;nope;0", "3;9223372036854775808;0",
            "3;1;NaN", "3;1;1.1", "3;1;-0.1", "3,3;1;0", "3;1,1;0", "3;1;0,-0.0", "3,;1;0"}, delimiter = ';')
    void malformedOrDuplicateParametersAreRejected(String sizes, String seeds, String passages) {
        assertThrows(IllegalArgumentException.class, () -> BatchPlan.parse(sizes, seeds, passages, BatchPlan.Terrain.BOTH));
    }

    @Test void limitsAndCancellationApplyBeforeLaunchingSearches() {
        var seeds = java.util.stream.LongStream.range(0, 50).mapToObj(Long::toString).collect(java.util.stream.Collectors.joining(","));
        assertThrows(IllegalArgumentException.class, () -> BatchPlan.parse("11,31,51", seeds, "0,1", BatchPlan.Terrain.BOTH));
        var plan = BatchPlan.parse("11,31", "1,2", "0", BatchPlan.Terrain.BOTH);
        assertThrows(CancellationException.class, () -> plan.generate(() -> true));
        AtomicInteger checks = new AtomicInteger();
        assertThrows(CancellationException.class, () -> plan.generate(() -> checks.incrementAndGet() > 2));
        assertEquals(3, checks.get());
    }

    @Test void randomSeedsAreDistinctVisibleValuesAcceptedByTheGenerator() {
        var seeds = BatchPlan.randomSeeds(50);
        assertEquals(50, new HashSet<>(seeds).size());
        assertTrue(seeds.stream().allMatch(seed -> seed >= 0 && seed < Integer.MAX_VALUE));
        var plan = new BatchPlan(List.of(new BatchPlan.Size(3, 5)), seeds, List.of(0.15), BatchPlan.Terrain.WEIGHTED);
        assertEquals(50, plan.generate(() -> false).size());
        assertThrows(IllegalArgumentException.class, () -> BatchPlan.randomSeeds(0));
        assertThrows(IllegalArgumentException.class, () -> BatchPlan.randomSeeds(51));
    }
}
