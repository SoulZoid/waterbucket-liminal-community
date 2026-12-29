package dev.waterbucket.liminal.server;

import static org.junit.jupiter.api.Assertions.*;
import static dev.waterbucket.liminal.server.StalkerAwareness.Phase.*;
import org.junit.jupiter.api.Test;

class StalkerAwarenessTest {
    @Test void repeatedPeekingBuildsRecognitionButSustainedCoverWorks() {
        var mind = new StalkerAwareness();
        for (int i = 0; i < 5; i++) {
            assertEquals(FREEZE, mind.sample(true,true,false,false));
            assertEquals(SEARCH, mind.sample(false,false,false,false));
        }
        assertEquals(PURSUE, mind.sample(true,true,false,false));
        for (int i = 0; i < 4; i++) assertEquals(SEARCH, mind.sample(false,false,false,false));
        assertEquals(FREEZE, mind.sample(true,true,true,false));
        mind.breakContact();
        assertEquals(STALK, mind.sample(true,false,true,false));
    }

    @Test void aSoundDoesNotShortenVisualMemory() {
        var mind = new StalkerAwareness();
        for (int i = 0; i < 6; i++) mind.sample(true, false, false, false);
        assertEquals(LISTEN, mind.sample(false, false, false, true));
        for (int i = 0; i < 9; i++) assertEquals(SEARCH, mind.sample(false, false, false, false));
        assertEquals(ROAM, mind.sample(false, false, false, false));
    }

    @Test void noiseNeverGrantsPursuit() {
        var mind = new StalkerAwareness();
        for (int i = 0; i < 90; i++) assertEquals(LISTEN, mind.sample(false,false,false,true));
        for (int i = 0; i < 6; i++) assertEquals(SEARCH, mind.sample(false,false,false,false));
        assertEquals(ROAM, mind.sample(false,false,false,false));
    }

    @Test void sightMemoryAndRespiteAreFinite() {
        var mind = new StalkerAwareness();
        assertEquals(FREEZE, mind.sample(true,true,false,false));
        for (int i = 0; i < 4; i++) assertEquals(STALK, mind.sample(true,false,false,false));
        assertEquals(PURSUE, mind.sample(true,false,false,false));
        for (int i = 0; i < 9; i++) assertEquals(SEARCH, mind.sample(false,false,false,false));
        assertEquals(ROAM, mind.sample(false,false,false,false));
        assertEquals(STALK, mind.sample(true,false,true,false));
        assertEquals(PURSUE, mind.sample(true,false,true,false));
        mind.fed();
        for (int i = 0; i < 15; i++) assertEquals(WITHDRAW, mind.sample(true,false,true,true));
        assertEquals(ROAM, mind.sample(false,false,false,false));
    }
}
