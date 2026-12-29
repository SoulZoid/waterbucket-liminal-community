package dev.waterbucket.liminal.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.waterbucket.liminal.expedition.ExpeditionRoster;
import dev.waterbucket.liminal.expedition.Expeditions;
import dev.waterbucket.liminal.survival.Flashlight;
import dev.waterbucket.liminal.survival.PhysicalKit;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SharedCacheTest {
    @Test
    void capacityRaceReplayReloadAndSiblingPage(@TempDir Path path) {
        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        var run = new Expeditions().start(12, new ExpeditionRoster(a, Set.of(a, b)));
        var store = new ExpeditionStore(path);
        var inventory = new PhysicalInventory(store, null);
        var full = PhysicalKit.migrate(0, 480, 2, 0);
        var first = PhysicalKit.migrate(0, 480, 1, 0);
        var second = PhysicalKit.migrate(0, 480, 1, 0);
        assertFalse(inventory.claimCache(run, full, false));
        assertTrue(inventory.claimCache(run, first, false));
        assertFalse(inventory.claimCache(run, second, false));
        assertEquals(2, first.spares());
        assertEquals(1, second.spares());
        inventory.save();
        var reloaded = new PhysicalInventory(store, null);
        var light = new Flashlight(480, 1, 0, "", -1);
        assertTrue(reloaded.cacheClaimed(run, light));
        assertFalse(reloaded.claimCache(run, second, false));
        var sibling = run.next(run.pocket().opposite(), run.depth(), null, null);
        assertFalse(reloaded.cacheClaimed(sibling, light));
        assertTrue(reloaded.claimCache(sibling, second, true));
        assertEquals(1, second.aid());
    }
}
