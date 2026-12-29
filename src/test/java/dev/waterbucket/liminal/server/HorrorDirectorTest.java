package dev.waterbucket.liminal.server;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HorrorDirectorTest {
    @Test
    void pressureEscalatesAndCuesHaveBreathingRoom() {
        var director = new HorrorDirector(42);
        var pressure = new HorrorDirector.Conditions(1, 1, 1, 1, false);
        int latest = -24;
        int cues = 0;
        for (int second = 0; second < 900; second++) {
            if (director.update(pressure)) {
                assertTrue(second - latest >= 24);
                latest = second;
                cues++;
            }
        }
        assertEquals(HorrorDirector.Tension.ESCALATION, director.tension());
        assertTrue(cues > 0);
    }

    @Test
    void dangerSuppressesCuesAndStartsRecovery() {
        var director = new HorrorDirector(42);
        assertFalse(director.update(new HorrorDirector.Conditions(1, 1, 1, 1, true)));
        assertEquals(HorrorDirector.Tension.DANGER, director.tension());
        for (int second = 0; second < 25; second++) {
            assertFalse(director.update(new HorrorDirector.Conditions(1, 1, 1, 1, false)));
            assertEquals(HorrorDirector.Tension.RECOVERY, director.tension());
        }
    }
}
