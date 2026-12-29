package dev.waterbucket.liminal.server;

import com.google.gson.Gson;
import dev.waterbucket.liminal.survival.PhysicalKit;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BayTest {
    @Test void transferAcrossSavePreservesIdentityAndCharge() {
        var bay = new FreightFeed.Bay();
        var a = PhysicalKit.spareCell();
        var id = a.id(a.bestCell());
        var b = PhysicalKit.spareCell();
        assertTrue(bay.exchange(a));
        assertEquals(-1, a.bestCell());
        int before = bay.charge();
        assertTrue(bay.battery.dischargeCell());
        var gson = new Gson();
        var loaded = gson.fromJson(gson.toJson(bay), FreightFeed.Bay.class);
        assertTrue(loaded.exchange(b));
        assertEquals(-1, loaded.charge());
        assertFalse(loaded.exchange(a));
        assertTrue(java.util.stream.IntStream.range(0, PhysicalKit.SIZE).anyMatch(i -> id.equals(b.id(i))));
        assertEquals(before - 1, loadedCharge(b, id));
    }

    private int loadedCharge(PhysicalKit b, java.util.UUID id) {
        int index = java.util.stream.IntStream.range(0, PhysicalKit.SIZE)
                .filter(i -> id.equals(b.id(i))).findFirst().orElseThrow();
        return b.extract(index).cellCharge();
    }
}
