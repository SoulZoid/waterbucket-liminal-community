package dev.waterbucket.liminal.server;

import dev.waterbucket.liminal.electrical.FreightCircuit;
import dev.waterbucket.liminal.expedition.ObjectiveRoutes;
import java.util.Map;

/** The three control branches share one traction motor. Only K1 can draw a Carry cell. */
enum DispatchPower {
    LOCKED, PRIORITY, AIR, NORMAL, RESERVE;

    static DispatchPower select(boolean mains, FreightCircuit.Reading relay,
                                ObjectiveRoutes routes, Map<String, String> signals) {
        if (!mains) return LOCKED;
        if (routes.active("administrative", signals)) return PRIORITY;
        if (routes.active("maintenance", signals)) return AIR;
        if (!relay.powered() || !routes.active("electrical", signals)) return LOCKED;
        return relay.onBattery() ? RESERVE : NORMAL;
    }
}
