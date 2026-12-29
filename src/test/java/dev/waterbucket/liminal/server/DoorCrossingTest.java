package dev.waterbucket.liminal.server;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DoorCrossingTest {
    @Test void alignBeforeAdvancingAndCancelOnReversal() {
        for (int side : new int[]{-1, 1}) {
            double near = 10 - side, far = 10 + 3 * side;
            var approach = DoorCrossing.toward(5, 10, far, .63);
            assertTrue(approach.stillNeeded(near, far));
            assertEquals(10 - 1.55 * side, approach.waitingZ(near));
            assertEquals(10 + 1.55 * side, approach.waitingZ(10 + side));
            assertEquals(near, approach.steerZ(5.5, near));
            assertEquals(10 + 1.7 * side, approach.steerZ(4.9, near));
            assertFalse(approach.stillNeeded(near, 10 - 2 * side));
            assertFalse(approach.stillNeeded(10 + side, 10 + .5 * side));
            assertFalse(approach.cleared(10 + side));
            assertTrue(approach.cleared(10 + 1.4 * side));
        }
    }
}
