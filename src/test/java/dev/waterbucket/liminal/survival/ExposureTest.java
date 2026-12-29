package dev.waterbucket.liminal.survival;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ExposureTest {
    @Test
    void clampsConstructionAndSaturatesAtIntegerExtremes() {
        assertEquals(Exposure.CLEAR, new Exposure(Integer.MIN_VALUE));
        assertEquals(new Exposure(45), new Exposure(Integer.MAX_VALUE));
        assertEquals(new Exposure(45), new Exposure(45).update(0));
        assertEquals(Exposure.CLEAR, new Exposure(0).update(2));
        for (int i = 0; i <= 45; i++) {
            assertEquals(Math.min(45, i + 1), new Exposure(i).update(1).seconds());
            assertEquals(Math.max(0, i - 3), new Exposure(i).update(2).seconds());
        }
    }

    @Test
    void warnsBeforeDamageAndRecoversInLight() {
        Exposure exposure = Exposure.CLEAR;
        for (int i = 0; i < 20; i++) exposure = exposure.update(1);
        assertTrue(exposure.warning());
        assertFalse(exposure.damaging());
        for (int i = 0; i < 20; i++) exposure = exposure.update(0);
        assertTrue(exposure.damaging());
        for (int i = 0; i < 14; i++) exposure = exposure.update(8);
        assertEquals(Exposure.CLEAR, exposure);
    }
}
