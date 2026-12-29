package dev.waterbucket.liminal.benchmark;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

final class BenchmarkTest {
    @Test
    void thePoolAndStairsConnectWithoutFullHeightSteps() {
        for (int z = 1; z < Benchmark.LENGTH; z++) {
            double before = Benchmark.floor(z - .5);
            double after = Benchmark.floor(z + .5);
            assertTrue(Math.abs(after - before) <= .25, "Unwalkable floor join at " + z);
            assertTrue(Benchmark.ceiling(z) - after >= 2.2, "Low headroom at " + z);
        }
    }
}
