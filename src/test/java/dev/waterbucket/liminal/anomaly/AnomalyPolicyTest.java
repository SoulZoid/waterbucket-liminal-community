package dev.waterbucket.liminal.anomaly;

import static org.junit.jupiter.api.Assertions.*;

import dev.waterbucket.liminal.generation.Theme;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AnomalyPolicyTest {
    @Test
    void filtersThemeDepthAndDisabledEntriesBeforeRolling() {
        var hotel = new AnomalyPolicy.Rule(2, 5, Set.of(Theme.HOTEL));
        var disabled = new AnomalyPolicy.Rule(0, 0, Set.of(Theme.OFFICE, Theme.HOTEL));
        var policy = new AnomalyPolicy(Map.of(Anomaly.PRISTINE_KIOSK, hotel, Anomaly.STREETLIGHT, disabled));
        Random random = new Random(22);
        assertEquals(Anomaly.NONE, policy.select(Theme.OFFICE, 100, true, random));
        assertEquals(Anomaly.NONE, policy.select(Theme.HOTEL, 4, true, random));
        assertEquals(Anomaly.NONE, policy.select(Theme.HOTEL, 5, false, random));
        assertEquals(Anomaly.PRISTINE_KIOSK, policy.select(Theme.HOTEL, 5, true, random));
    }
}
