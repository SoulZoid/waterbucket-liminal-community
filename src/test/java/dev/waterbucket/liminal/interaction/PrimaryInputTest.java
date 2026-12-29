package dev.waterbucket.liminal.interaction;

import dev.waterbucket.liminal.survival.EquipmentSlot;
import dev.waterbucket.liminal.survival.Flashlight;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PrimaryInputTest {
    @Test
    void aHeldPressOnlyFiresOnceEvenAfterCooldown() {
        var input = new PrimaryInput();
        assertTrue(input.press(100));
        assertFalse(input.press(101));
        assertFalse(input.press(200));
        input.release();
        assertTrue(input.press(201));
    }

    @Test
    void rapidClicksCannotQueueASecondAction() {
        var input = new PrimaryInput();
        assertTrue(input.press(100));
        input.release();
        assertFalse(input.press(101));
        assertFalse(input.press(104));
        input.release();
        assertTrue(input.press(104));
    }

    @Test
    void simultaneousPressesHaveIndependentPlayerState() {
        var first = new PrimaryInput();
        var second = new PrimaryInput();
        assertTrue(first.press(100));
        assertTrue(second.press(100));
        first.release();
        assertFalse(first.held());
        assertTrue(second.held());
    }

    @Test
    void cyclingSkipsEmptyDressingInBothDirections() {
        assertEquals(EquipmentSlot.FLASHLIGHT, EquipmentSlot.CAMERA.step(1, false));
        assertEquals(EquipmentSlot.CAMERA, EquipmentSlot.FLASHLIGHT.step(-1, false));
        assertEquals(EquipmentSlot.DRESSING, EquipmentSlot.CAMERA.step(1, true));
        assertEquals(EquipmentSlot.FLASHLIGHT, EquipmentSlot.DRESSING.step(1, false));
    }

    @Test
    void reloadSpendsOneSpareAndRefusesEmptyOrRecentlyReplacedCells() {
        var light = new Flashlight(0, 2, 1, "", -1);
        var replaced = light.replace();
        assertEquals(100, replaced.percent());
        assertEquals(1, replaced.spares());
        assertEquals(1, replaced.aid());
        assertSame(replaced, replaced.replace());
        var empty = new Flashlight(0, 0, 0, "", -1);
        assertSame(empty, empty.replace());
    }

    @Test
    void cacheClaimSurvivesConsumptionAndAllowsLaterFloorClaims() {
        var expedition = UUID.randomUUID();
        var light = new Flashlight(0, 0, 0, "", -1);
        var claimed = light.discover(expedition, 1, true).useAid();
        assertTrue(claimed.claimed(expedition, 1));
        assertSame(claimed, claimed.discover(expedition, 1, true));
        assertEquals(1, claimed.discover(expedition, 2, true).aid());
    }
}
