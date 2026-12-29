package dev.waterbucket.liminal.server;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EnvironmentalEventsTest {
    @Test void cooldownAndEligibilityAreSharedAcrossListeners() {
        for (int seed = 0; seed < 100; seed++) {
            var events = new EnvironmentalEvents<String>(seed);
            for (int i = 0; i < 600; i++) assertNull(events.sample(List::of));
            int last = -1000;
            int count = 0;
            for (int second = 0; second < 2400; second++) {
                boolean open = second < 1200;
                var event = events.sample(() -> open ? List.of("relay", "duct") : List.of("duct"));
                if (event == null) continue;
                assertTrue(second - last >= 85);
                if (!open) assertEquals("duct", event);
                last = second;
                count++;
            }
            assertTrue(count >= 3 && count < 28);
        }
    }
}
