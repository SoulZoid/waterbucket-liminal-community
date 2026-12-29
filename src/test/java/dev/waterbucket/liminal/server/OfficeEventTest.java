package dev.waterbucket.liminal.server;

import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

class OfficeEventTest {
    @Test void signalsChangeTheirPhysicalSources() {
        var state = new HashMap<String,String>();
        for (var event : OfficeEvent.values()) assertFalse(event.eligible(state, true));
        state.put("main_power", "online");
        assertTrue(OfficeEvent.FEED.eligible(state, true));
        assertFalse(OfficeEvent.RING.eligible(state, true));
        assertFalse(OfficeEvent.RELAY.eligible(state, false));
        assertTrue(OfficeEvent.RELAY.eligible(state, true));
        state.put("manifest", "online");
        assertFalse(OfficeEvent.FEED.eligible(state, true));
        assertTrue(OfficeEvent.RING.eligible(state, true));
        state.put("endorse", "online");
        assertFalse(OfficeEvent.RING.eligible(state, true));
        assertTrue(OfficeEvent.HISS.eligible(state, true));
        state.put("prime", "online");
        state.put("isolate", "online");
        assertFalse(OfficeEvent.HISS.eligible(state, true));
        assertTrue(OfficeEvent.COMPRESSOR.eligible(state, true));
        state.put("service", "online");
        assertFalse(OfficeEvent.RELAY.eligible(state, true));
        assertFalse(OfficeEvent.COMPRESSOR.eligible(state, true));
        assertTrue(OfficeEvent.TYPING.eligible(state, true));
    }

    @Test void everySoundShipsInTheResourcePack() throws Exception {
        String base = "/assets/waterbucket_liminal/";
        try (var reader = new InputStreamReader(getClass().getResourceAsStream(base + "sounds.json"))) {
            var sounds = JsonParser.parseReader(reader).getAsJsonObject();
            for (var type : OfficeEvent.values()) {
                assertTrue(sounds.has(type.sound));
                try (var stream = getClass().getResourceAsStream(base + "sounds/" + type.sound + ".ogg")) {
                    assertArrayEquals(new byte[]{79,103,103,83}, stream.readNBytes(4));
                }
            }
        }
    }
}
