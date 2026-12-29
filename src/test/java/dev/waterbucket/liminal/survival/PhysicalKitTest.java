package dev.waterbucket.liminal.survival;

import com.google.gson.Gson;
import java.util.HashSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static dev.waterbucket.liminal.survival.PhysicalKit.*;
import static org.junit.jupiter.api.Assertions.*;

class PhysicalKitTest {
    private static final Gson JSON = new Gson();

    @Test
    void packedCameraRequiresExplicitUnpackingBeforeWheelOrHotkeyUse() {
        var kit = migrate(FLASHLIGHT, 120, 1, 0);
        kit.startPack();
        assertTrue(kit.move(SHOULDER, CARGO));
        String before = JSON.toJson(kit);
        assertFalse(kit.cycleTo(CAMERA));
        assertFalse(kit.select(CAMERA));
        assertEquals(before, JSON.toJson(kit));
        assertTrue(kit.move(CARGO, SHOULDER));
        assertTrue(kit.cycleTo(CAMERA));
        assertTrue(kit.valid());
    }

    @Test
    void packedCellSurvivesReloadAndCannotSupplyEquipmentUntilUnpacked() {
        var kit = migrate(FLASHLIGHT, 25, 1, 0);
        kit.startPack();
        UUID cell = kit.id(kit.bestCell());
        assertTrue(kit.move(kit.bestCell(), CARGO));
        var restored = JSON.fromJson(JSON.toJson(kit), PhysicalKit.class);
        assertEquals(0, restored.spares());
        assertEquals(-1, restored.bestCell(), "A socket or tray must not extract a packed cell");
        assertFalse(restored.replaceLightCell());
        assertEquals(25, restored.charge());
        assertEquals(cell, restored.id(CARGO));
        assertTrue(restored.move(CARGO, LEFT));
        assertTrue(restored.replaceLightCell());
        assertEquals(480, restored.charge());
        assertNull(restored.id(LEFT));
        assertFalse(restored.replaceLightCell());
        assertTrue(restored.valid());
    }

    @Test
    void fullerPackCellCannotDisplaceAnAccessiblePartiallySpentCell() {
        var kit = migrate(FLASHLIGHT, 13, 1, 0);
        kit.startPack();
        var full = kit.id(kit.bestCell());
        assertTrue(kit.move(kit.bestCell(), CARGO));
        var partial = spareCell();
        for (int i = 0; i < 67; i++) assertTrue(partial.dischargeCell());
        assertTrue(kit.receive(partial));
        assertTrue(kit.replaceLightCell());
        assertEquals(413, kit.charge());
        assertEquals(full, kit.id(CARGO));
        assertEquals(0, kit.spares());
        assertTrue(kit.valid());
    }

    @Test
    void delayedWheelCannotUndoStowEvenAfterReload() {
        var kit = PhysicalKit.migrate(FLASHLIGHT, 127, 0, 0);
        assertTrue(kit.move(RIGHT, LEFT_BELT));
        var restored = JSON.fromJson(JSON.toJson(kit), PhysicalKit.class);
        String before = JSON.toJson(restored);
        assertFalse(restored.cycleTo(CAMERA));
        assertEquals(before, JSON.toJson(restored));
        assertTrue(restored.select(FLASHLIGHT));
        assertTrue(restored.cycleTo(CAMERA));
        assertEquals(kit.id(SHOULDER), restored.id(RIGHT));
    }

    @Test
    void radioCellTravelsWithItsHostAndCanBeRemovedAfterDepletion() {
        var kit = new PhysicalKit();
        kit.startPack();
        assertTrue(kit.stockRadios());
        assertFalse(kit.stockRadios());
        assertTrue(kit.move(8, RIGHT));
        assertFalse(kit.switchRadio());
        var spare = spareCell();
        UUID cell = spare.id(RIGHT);
        assertTrue(kit.receive(spare));
        assertTrue(kit.move(kit.bestCell(), LEFT));
        assertTrue(kit.exchangeRadioCell());
        assertNull(kit.id(LEFT));
        assertEquals(cell, kit.installedCell(RIGHT));
        assertFalse(kit.drainRadios());
        assertTrue(kit.switchRadio());
        assertFalse(kit.exchangeRadioCell());
        assertEquals(RIGHT, kit.receiver());
        assertTrue(kit.move(RIGHT, 8));
        assertEquals(-1, kit.receiver());
        var pack = kit.extract(BACK);
        assertTrue(pack.drainRadios());
        var restored = JSON.fromJson(JSON.toJson(pack), PhysicalKit.class);
        assertTrue(restored.valid());
        assertEquals(479, restored.radioSeconds(8));
        var peer = new PhysicalKit();
        assertTrue(peer.receive(restored));
        assertTrue(peer.move(8, RIGHT));
        for (int i = 0; i < 479; i++) assertTrue(peer.drainRadios());
        assertFalse(peer.drainRadios());
        assertFalse(peer.radioOn(RIGHT));
        assertFalse(peer.switchRadio());
        assertTrue(peer.exchangeRadioCell());
        assertEquals(cell, peer.id(LEFT));
        assertEquals(0, peer.cellCharge());
        assertNull(peer.installedCell(RIGHT));
        assertTrue(peer.valid());
    }

    @Test
    void handoffRequiresExactItemAndFreeHandAndPreservesCharge() {
        var donor = spentCell();
        var id = donor.id(RIGHT);
        var recipient = new PhysicalKit();
        assertFalse(donor.handTo(UUID.randomUUID(), recipient));
        assertFalse(donor.handTo(id, spareCell()));
        var full = migrate(0, 480, 2, 0);
        assertTrue(full.move(RIGHT, LEFT));
        assertFalse(donor.handTo(id, full));
        assertNull(full.id(RIGHT));
        assertEquals(id, donor.id(RIGHT));
        assertTrue(donor.handTo(id, recipient));
        assertNull(donor.id(RIGHT));
        assertEquals(id, recipient.id(RIGHT));
        assertEquals(0, recipient.cellCharge());
        assertFalse(donor.handTo(id, new PhysicalKit()));
    }

    @Test
    void trayCellKeepsItsIdentityAcrossReturnReloadAndCompetingClaims() {
        var tray = spareCell();
        var id = tray.id(RIGHT);
        var first = new PhysicalKit();
        var second = new PhysicalKit();
        assertTrue(first.receive(tray));
        assertFalse(second.receive(tray));
        var returned = first.extract(first.bestCell());
        assertEquals(-1, first.bestCell());
        var restored = JSON.fromJson(JSON.toJson(returned), PhysicalKit.class);
        assertTrue(second.receive(restored));
        assertFalse(first.receive(restored));
        assertEquals(id, second.id(second.bestCell()));
    }

    @Test
    void legacyRecordsKeepIdentityAndBothBatteriesAcrossReload() {
        var kit = migrate(FLASHLIGHT, 31, 2, 1);
        kit.cameraCharge(67);
        kit.startPack();
        UUID pack = kit.id(BACK);
        for (int pass = 0; pass < 3; pass++) {
            String snapshot = JSON.toJson(kit);
            kit = JSON.fromJson(snapshot, PhysicalKit.class);
            kit.startPack();
            assertTrue(kit.valid());
            assertEquals(snapshot, JSON.toJson(kit));
            assertEquals(pack, kit.id(BACK));
            assertEquals(31, kit.charge());
            assertEquals(67, kit.cameraCharge());
            assertEquals(2, kit.spares());
            assertEquals(1, kit.aid());
            var ids = new HashSet<UUID>();
            for (int slot = RIGHT; slot <= BACK; slot++) assertTrue(ids.add(kit.id(slot)));
        }
    }

    @Test
    void loadedPackCanBeRecoveredByAPlayerWithTheirOwnKit() {
        var owner = migrate(CAMERA, 71, 2, 1);
        assertEquals(CAMERA, owner.type(RIGHT));
        owner.cameraCharge(11);
        owner.startPack();
        assertTrue(owner.move(RIGHT, CARGO));
        assertTrue(owner.move(SHOULDER, CARGO + 1));
        assertTrue(owner.move(owner.find(CELL), CARGO + 2));
        assertTrue(owner.move(owner.find(DRESSING), CARGO + 3));
        var other = migrate(FLASHLIGHT, 160, 2, 1);
        assertTrue(other.receive(owner.extract(BACK)));
        assertEquals(160, other.charge());
        assertEquals(240, other.cameraCharge());
        assertEquals(2, other.spares());
        assertEquals(1, other.aid());
        assertFalse(other.move(LEFT_BELT, CARGO));
        assertTrue(other.move(RIGHT, CARGO + 1));
        assertTrue(other.move(SHOULDER, CARGO));
        assertEquals(71, other.charge());
        assertEquals(11, other.cameraCharge());
        assertTrue(other.valid());
    }

    @Test
    void positionsRejectInvalidEndpointsAndSupportCompatibleSwaps() {
        var kit = migrate(FLASHLIGHT, 40, 0, 0);
        UUID light = kit.id(RIGHT);
        assertTrue(kit.move(RIGHT, LEFT));
        assertTrue(kit.move(LEFT, RIGHT_BELT));
        assertTrue(kit.move(RIGHT_BELT, LEFT_BELT));
        String before = JSON.toJson(kit);
        assertFalse(kit.move(LEFT_BELT, SHOULDER));
        assertFalse(kit.move(LEFT_BELT, BACK));
        assertFalse(kit.move(LEFT_BELT, CARGO));
        assertFalse(kit.move(LEFT_BELT, -1));
        assertFalse(kit.move(Integer.MAX_VALUE, RIGHT));
        assertFalse(kit.move(LEFT, RIGHT));
        assertFalse(kit.move(LEFT_BELT, LEFT_BELT));
        assertEquals(before, JSON.toJson(kit));
        assertTrue(kit.move(SHOULDER, LEFT));
        assertTrue(kit.move(LEFT_BELT, RIGHT));
        assertTrue(kit.move(RIGHT, LEFT));
        assertEquals(light, kit.id(LEFT));
        assertEquals(CAMERA, kit.type(RIGHT));
        assertTrue(kit.valid());
    }

    @Test
    void selectingAConsumableCanRotateThreeItemsAtFullLoad() {
        var kit = migrate(CAMERA, 99, 2, 1);
        UUID camera = kit.id(RIGHT);
        UUID light = kit.id(SHOULDER);
        assertTrue(kit.select(DRESSING));
        assertEquals(DRESSING, kit.type(RIGHT));
        assertEquals(camera, kit.id(SHOULDER));
        assertEquals(light, kit.id(kit.find(FLASHLIGHT)));
        assertTrue(kit.valid());
    }

    @Test
    void handsCanAutoStowOrRefuseWithoutChangingTheKit() {
        var kit = migrate(FLASHLIGHT, 40, 0, 0);
        assertTrue(kit.move(SHOULDER, LEFT));
        assertTrue(kit.require(Hands.NONE, -1, false));
        assertTrue(kit.require(Hands.HELD, CAMERA, false));
        assertFalse(kit.require(Hands.HELD, CELL, true));
        assertFalse(kit.require(Hands.ONE, -1, false));
        assertFalse(kit.require(Hands.RIGHT, -1, false));
        assertFalse(kit.require(Hands.LEFT, -1, false));
        assertTrue(kit.require(Hands.BOTH, -1, true));
        assertEquals(-1, kit.type(LEFT));
        assertEquals(-1, kit.type(RIGHT));
        var full = migrate(FLASHLIGHT, 40, 2, 1);
        String before = JSON.toJson(full);
        assertFalse(full.require(Hands.BOTH, -1, true));
        assertEquals(before, JSON.toJson(full));
        assertTrue(full.valid());
    }

    @Test
    void allFourPackSlotsTravelWithThePackAndOnlyOnePlayerCanClaimIt() {
        var sender = migrate(FLASHLIGHT, 38, 2, 1);
        sender.cameraCharge(119);
        sender.startPack();
        assertFalse(sender.move(BACK, CARGO));
        int[] contents = {RIGHT, LEFT, LEFT_BELT, SHOULDER};
        for (int i = 0; i < contents.length; i++) assertTrue(sender.move(contents[i], CARGO + i));
        UUID pack = sender.id(BACK);
        UUID camera = sender.id(CARGO + 3);
        var drop = sender.extract(BACK);
        assertNull(sender.extract(BACK));
        assertEquals(-1, sender.find(CAMERA));
        assertTrue(sender.valid());
        drop = JSON.fromJson(JSON.toJson(drop), PhysicalKit.class);
        var receiver = new PhysicalKit();
        assertTrue(receiver.receive(drop));
        assertFalse(sender.receive(drop));
        assertEquals(pack, receiver.id(BACK));
        assertEquals(camera, receiver.id(CARGO + 3));
        assertEquals(119, receiver.cameraCharge());
        assertEquals(38, receiver.charge());
        assertTrue(receiver.valid());
    }

    @Test
    void rejectedAcquisitionAndInvalidSupplyChangesPreserveBothLedgers() {
        var owner = migrate(FLASHLIGHT, 100, 1, 1);
        UUID light = owner.id(RIGHT);
        var ground = owner.extract(RIGHT);
        assertEquals(-1, owner.find(FLASHLIGHT));
        assertEquals(0, owner.charge());
        var other = migrate(FLASHLIGHT, 55, 1, 0);
        String before = JSON.toJson(other);
        assertFalse(other.receive(ground));
        assertFalse(other.supplies(481, 0, 0));
        assertFalse(other.supplies(0, 3, 0));
        assertEquals(before, JSON.toJson(other));
        assertEquals(light, ground.id(RIGHT));
        assertTrue(owner.receive(ground));
        assertEquals(100, owner.charge());
        assertTrue(owner.supplies(480, 0, 0));
        assertEquals(0, owner.spares());
        assertEquals(0, owner.aid());
        assertEquals(light, owner.id(owner.find(FLASHLIGHT)));
        assertTrue(owner.valid());
    }

    @Test
    void droppingAnIndividualPocketItemCreatesAReloadableIndependentRecord() {
        var kit = migrate(CAMERA, 42, 1, 0);
        kit.startPack();
        UUID camera = kit.id(RIGHT);
        assertTrue(kit.move(RIGHT, CARGO));
        var detached = JSON.fromJson(JSON.toJson(kit.extract(CARGO)), PhysicalKit.class);
        assertTrue(detached.valid());
        assertTrue(kit.receive(detached));
        assertEquals(camera, kit.id(kit.find(CAMERA)));
        assertTrue(kit.valid());
    }

    @Test
    void failedHandoffRestoresExactSourceAnchor() {
        var donor = migrate(DRESSING, 37, 1, 1);
        var other = migrate(FLASHLIGHT, 29, 1, 1);
        String before = JSON.toJson(donor);
        assertFalse(donor.transferTo(RIGHT, other));
        assertEquals(before, JSON.toJson(donor));
        assertFalse(donor.transferTo(RIGHT, donor));
    }

    @Test
    void previewAndLedgerAgreeForBodyAndPackDestinations() {
        var full = migrate(FLASHLIGHT, 40, 2, 0);
        var loaded = migrate(CAMERA, 70, 1, 1);
        loaded.startPack();
        assertTrue(loaded.move(loaded.find(CELL), CARGO));
        assertTrue(loaded.move(loaded.find(DRESSING), CARGO + 1));
        assertTrue(full.receive(loaded.extract(BACK)));
        assertFalse(full.canMove(CARGO, LEFT));
        for (PhysicalKit kit : java.util.List.of(migrate(FLASHLIGHT, 30, 0, 0), full)) {
            int[] view = java.util.stream.IntStream.range(0, SIZE).map(kit::type).toArray();
            String snapshot = JSON.toJson(kit);
            for (int from = -1; from <= SIZE; from++) {
                for (int to = -1; to <= SIZE; to++) {
                    var copy = JSON.fromJson(snapshot, PhysicalKit.class);
                    boolean predicted = PhysicalKit.canMove(view, from, to);
                    assertEquals(predicted, copy.move(from, to), from + " to " + to);
                    assertTrue(copy.valid());
                    if (!predicted) assertEquals(snapshot, JSON.toJson(copy));
                }
            }
        }
    }

    @Test
    void interruptionOrStaleStateBlocksCommitDuringEveryPhase() {
        var action = new EquipmentAction(CARGO, LEFT, 100, 20);
        var phases = java.util.EnumSet.noneOf(EquipmentAction.Phase.class);
        for (long tick = 100; tick <= 120; tick++) {
            phases.add(action.phase(tick));
            assertTrue(action.interrupted(false, true, 7, 7));
            assertTrue(action.interrupted(true, false, 7, 7));
            assertTrue(action.interrupted(true, true, 7, 8));
            assertFalse(action.interrupted(true, true, 7, 7));
        }
        assertEquals(java.util.EnumSet.allOf(EquipmentAction.Phase.class), phases);
        assertEquals(EquipmentAction.Phase.RELEASE, action.phase(120));
    }
}
