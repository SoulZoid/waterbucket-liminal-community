package dev.waterbucket.liminal.server;

import dev.waterbucket.liminal.electrical.FreightCircuit;
import dev.waterbucket.liminal.expedition.EnvironmentRegistry;
import dev.waterbucket.liminal.expedition.ObjectiveRoutes;
import java.util.HashMap;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static dev.waterbucket.liminal.server.DispatchPower.*;

class DispatchPowerTest {
    @Test void everyContactCombinationUsesOnlyAnIntactRoute() {
        var routes = ObjectiveRoutes.load("office_routes", EnvironmentRegistry.builtIn().get("meridian_office").objectives());
        String[] keys = {"manifest", "endorse", "priority", "isolate", "prime", "service",
                "main_power", "control_bus", "freight_feed"};
        for (int mask = 0; mask < (1 << keys.length); mask++) {
            var state = new HashMap<String, String>();
            for (int i = 0; i < keys.length; i++) if ((mask & (1 << i)) != 0) state.put(keys[i], "online");
            for (var relay : new FreightCircuit.Reading[]{
                    FreightCircuit.evaluate(false, false, 0, 9),
                    FreightCircuit.evaluate(false, false, 1, 9),
                    FreightCircuit.evaluate(true, true, 1, 9)}) {
                assertEquals(LOCKED, select(false, relay, routes, state));
                var enabled = state.keySet();
                var expected = enabled.containsAll(java.util.List.of("manifest", "endorse", "priority")) ? PRIORITY
                        : enabled.containsAll(java.util.List.of("isolate", "prime", "service")) ? AIR
                        : !enabled.containsAll(java.util.List.of("main_power", "control_bus", "freight_feed"))
                                || !relay.powered() ? LOCKED
                        : relay.onBattery() ? RESERVE : NORMAL;
                assertEquals(expected, select(true, relay, routes, state), state::toString);
            }
        }
    }
}
