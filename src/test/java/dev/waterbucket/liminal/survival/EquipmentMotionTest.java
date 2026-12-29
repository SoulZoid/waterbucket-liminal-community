package dev.waterbucket.liminal.survival;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EquipmentMotionTest {
    @Test
    void equipmentSwapsAtTheFullyLoweredPose() {
        assertEquals(0, EquipmentMotion.hidden(0, true));
        assertEquals(1, EquipmentMotion.hidden(EquipmentMotion.HOLSTER, true));
        assertEquals(1, EquipmentMotion.hidden(0, false));
        assertEquals(0, EquipmentMotion.hidden(EquipmentMotion.DRAW, false));
        assertTrue(EquipmentMotion.hidden(EquipmentMotion.DRAW / 3, false) < 1);
    }

    @Test
    void inertiaDoesNotDependOnFrameRate() {
        float oneFrame = EquipmentMotion.settle(0, 1, 40_000_000L);
        float twoFrames = EquipmentMotion.settle(EquipmentMotion.settle(0, 1, 20_000_000L), 1, 20_000_000L);
        assertEquals(oneFrame, twoFrames, .00001f);
        assertEquals(0, EquipmentMotion.touch(0));
        assertEquals(0, EquipmentMotion.touch(260_000_000L));
        assertTrue(EquipmentMotion.touch(102_000_000L) > .98f);
    }
}
