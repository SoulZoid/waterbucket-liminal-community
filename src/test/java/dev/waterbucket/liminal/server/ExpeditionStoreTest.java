package dev.waterbucket.liminal.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.waterbucket.liminal.anomaly.Anomaly;
import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.corruption.Corruption;
import dev.waterbucket.liminal.expedition.ExpeditionRoster;
import dev.waterbucket.liminal.expedition.Expeditions;
import dev.waterbucket.liminal.server.ExpeditionStore.Footprint;
import dev.waterbucket.liminal.server.ExpeditionStore.Snapshot;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ExpeditionStoreTest {
    @Test
    void restoresRosterDeathAndPendingGeometryWithItsOriginalPolicies(@TempDir Path directory) {
        ExpeditionStore store = new ExpeditionStore(directory);
        assertEquals(Corruption.DEFAULT, store.policy());
        assertEquals(AnomalyPolicy.DEFAULT, store.anomalies());
        assertTrue(store.load().runs().isEmpty());
        UUID leader = UUID.randomUUID();
        var run = new Expeditions().start(578, new ExpeditionRoster(leader, Set.of(leader))).kill(leader);
        var pending = run.next(run.pocket().opposite(), 20, .8, Anomaly.INDOOR_TREE);
        var original = Footprint.of(run, Corruption.DEFAULT, AnomalyPolicy.DEFAULT);
        var next = Footprint.of(pending, Corruption.NONE, new AnomalyPolicy(java.util.Map.of()));
        UUID door = UUID.randomUUID();
        var withClosedDoor = original.settledDoor(door, true);
        Snapshot saved = new Snapshot(1, List.of(run), List.of(withClosedDoor, next));
        store.save(saved);
        var reopened = new ExpeditionStore(directory).load();
        assertEquals(saved, reopened);
        assertEquals(Set.of(door), reopened.floors().getFirst().currentGeometry().powered().closedDoors());
        assertTrue(reopened.floors().getFirst().settledDoor(door, false).closedDoors().isEmpty());
        assertEquals(FloorWorkshop.plan(original), FloorWorkshop.plan(store.load().floors().getFirst()));
        assertFalse(Files.exists(directory.resolve("expeditions.json.tmp")));
    }

    @Test
    void oldJournalsUpgradeAndDarknessCanBeOptedInto(@TempDir Path directory) throws Exception {
        ExpeditionStore store = new ExpeditionStore(directory);
        assertFalse(store.survivalRules().lethalDarkness());
        Files.writeString(directory.resolve("survival.json"), "{\"lethalDarkness\":true}");
        assertTrue(store.survivalRules().lethalDarkness());

        var legacy = new Footprint(new dev.waterbucket.liminal.dimension.Pocket(0, 0),
                100, 25, null, null, Corruption.DEFAULT, AnomalyPolicy.DEFAULT, 0);
        store.save(new Snapshot(1, List.of(), List.of(legacy)));
        Path journal = directory.resolve("expeditions.json");
        String oldFormat = Files.readString(journal).replaceAll(",\\s*\"geometryVersion\": 0", "");
        Files.writeString(journal, oldFormat);
        Footprint recovered = store.load().floors().getFirst();
        assertTrue(recovered.needsLegacyClear());
        assertFalse(recovered.currentGeometry().needsLegacyClear());
        assertEquals(legacy.seed(), recovered.currentGeometry().seed());
        assertEquals(legacy.depth(), recovered.currentGeometry().depth());
    }
}
