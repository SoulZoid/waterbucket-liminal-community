package dev.waterbucket.liminal.optics;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FlashlightOpticsTest {
    @Test void coreOutreachesSpillWithContinuousCutoff() {
        assertTrue(FlashlightOptics.energy(25, 1, 1, false) > .09);
        assertTrue(FlashlightOptics.energy(12, 1, 1, false) > 5 * FlashlightOptics.energy(12, .91, 1, false));
        assertTrue(FlashlightOptics.energy(35.99, 1, 1, false) < .00001);
        assertEquals(0, FlashlightOptics.energy(36, 1, 1, false));
        assertEquals(0, FlashlightOptics.energy(4, -.05, 1, false));
    }

    @Test void nadirAndYawWrapStillProduceFinitePeakEnergy() {
        for (int yaw = -360; yaw <= 360; yaw += 5) {
            var aim = Vec3.directionFromRotation(90, yaw);
            var towardFloor = new Vec3(0, -1, 0);
            assertEquals(FlashlightOptics.energy(1.5, 1, 1, false),
                    FlashlightOptics.energy(1.5, towardFloor.dot(aim), 1, false), 1e-5);
        }
    }

    @Test void eyesRequireLitFrontAndRetroreflection() {
        var eyes = new FlashlightOptics.Eyes(0xd5c397, .54f, 34, .48);
        var front = new Vec3(0, 0, 1);
        assertEquals(0, eyes.reflection(0, 15, front, front, front));
        assertEquals(0, eyes.reflection(.3, 35, front, front, front));
        assertEquals(0, eyes.reflection(.3, 15, front.scale(-1), front, front));
        assertEquals(0, eyes.reflection(.3, 15, front, front.scale(-1), front));
        assertTrue(eyes.reflection(.3, 15, front, front, front) > .1);
        assertTrue(eyes.reflection(.3, 33, front, front, front) < eyes.reflection(.3, 20, front, front, front));
    }
}
