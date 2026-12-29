package dev.waterbucket.liminal.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.waterbucket.liminal.foundation.DrawerLoot;
import dev.waterbucket.liminal.survival.PhysicalKit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TrayRecoveryTest {
    @Test
    void journalWinsOverOlderChunkAndUncommittedWrite(@TempDir Path path) throws Exception {
        var store = new ExpeditionStore(path);
        var run = UUID.randomUUID();
        var cabinet = UUID.randomUUID();
        var cell = PhysicalKit.spareCell();
        var rows = Map.of(run, Map.of(cabinet, 3));
        var data = new CompoundTag();
        data.putInt(DrawerLoot.CELL, 3);
        String file = "physical-equipment.json";
        store.write(file, Map.of("trayRows", rows, "emptied", Map.of(run, Set.of(cabinet)),
                "kits", Map.of(UUID.randomUUID(), cell)));
        Files.writeString(path.resolve(file + ".tmp"), "{");
        var afterPickup = new PhysicalInventory(store, null);
        assertTrue(afterPickup.repairMarker(run, cabinet, data));
        assertFalse(data.contains(DrawerLoot.CELL));
        assertFalse(afterPickup.repairMarker(run, cabinet, data));

        store.write(file, Map.of("trayRows", rows, "trays", Map.of(run, Map.of(cabinet, cell))));
        var afterDeposit = new PhysicalInventory(store, null);
        assertFalse(afterDeposit.repairMarker(UUID.randomUUID(), cabinet, data));
        assertTrue(afterDeposit.repairMarker(run, cabinet, data));
        assertEquals(3, data.getIntOr(DrawerLoot.CELL, 0));
        assertFalse(afterDeposit.repairMarker(run, cabinet, data));
        assertEquals(2, data.getIntOr("drawer_revision", 0));

        store.write(file, Map.of("trays", Map.of(run, Map.of(cabinet, cell))));
        assertFalse(new PhysicalInventory(store, null).repairMarker(run, cabinet, data));
        assertEquals(3, data.getIntOr(DrawerLoot.CELL, 0));
    }
}
