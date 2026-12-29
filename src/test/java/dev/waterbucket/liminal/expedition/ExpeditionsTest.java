package dev.waterbucket.liminal.expedition;

import static org.junit.jupiter.api.Assertions.*;

import dev.waterbucket.liminal.dimension.Pocket;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ExpeditionsTest {
    private final Expeditions sessions = new Expeditions();

    @Test
    void withdrawalPreservesSurvivorsAndRejectsStaleRosters() {
        var leader = new UUID(0, 1);
        var dead = new UUID(0, 2);
        var survivor = new UUID(0, 3);
        var group = sessions.start(42, new ExpeditionRoster(leader, Set.of(leader, dead, survivor))).kill(dead);
        sessions.replace(group);
        var smaller = sessions.leave(group, leader);
        assertEquals(survivor, smaller.roster().leader());
        assertEquals(group.pocket(), smaller.pocket());
        assertEquals(group.id(), smaller.id());
        assertEquals(Set.of(dead), smaller.dead());
        assertNull(sessions.player(leader));
        assertSame(smaller, sessions.player(survivor));
        assertThrows(IllegalArgumentException.class, () -> sessions.leave(group, survivor));
        var alone = sessions.leave(smaller, dead);
        assertTrue(alone.dead().isEmpty());
        assertThrows(IllegalStateException.class, () -> sessions.leave(alone, survivor));
        var reunited = sessions.enroll(alone, leader);
        assertSame(reunited, sessions.player(leader));
        assertEquals(survivor, reunited.roster().leader());
    }

    @Test
    void playersCannotShareSessionsOrFootprints() {
        UUID lead = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        var group = sessions.start(42, new ExpeditionRoster(lead, Set.of(lead, member)));
        var solo = sessions.start(42, solo(UUID.randomUUID()));
        assertSame(group, sessions.player(member));
        assertNotEquals(group.id(), solo.id());
        assertNotEquals(group.pocket().x(), solo.pocket().x());
        assertFalse(group.pocket().contains(solo.pocket().x(), Pocket.BASE_Y + 1, solo.pocket().z()));
        assertThrows(IllegalArgumentException.class, () -> sessions.start(43, solo(member)));
    }

    @Test
    void retirementHoldsSlotUntilCleanupCompletes() {
        UUID leader = UUID.randomUUID();
        var old = sessions.start(1, solo(leader));
        sessions.retire(old);
        assertNull(sessions.player(leader));
        var other = sessions.start(2, solo(leader));
        assertNotEquals(old.pocket(), other.pocket());
        sessions.released(old.pocket().slot());
        var replacement = sessions.start(3, solo(UUID.randomUUID()));
        assertEquals(old.pocket(), replacement.pocket());
    }

    @Test
    void deathAndDepthFollowTheRosterAcrossPages() {
        UUID leader = UUID.randomUUID();
        var initial = sessions.start(42, solo(leader));
        var deeper = initial.kill(leader).next(initial.pocket().opposite(), 7, .7, null);
        sessions.replace(deeper);
        var reconnect = sessions.player(leader);
        assertEquals(7, reconnect.depth());
        assertEquals(initial.id(), reconnect.id());
        assertTrue(reconnect.dead().contains(leader));
        assertEquals(initial.pocket(), reconnect.pocket().opposite());
    }

    @Test
    void enrollmentPreservesTheFloorAndRejectsOtherRostersAndOverflow() {
        UUID leader = UUID.randomUUID();
        UUID taken = UUID.randomUUID();
        var group = sessions.start(42, solo(leader));
        sessions.start(43, solo(taken));
        assertThrows(IllegalArgumentException.class, () -> sessions.enroll(group, taken));
        var updated = group;
        for (int i = 0; i < 5; i++) {
            UUID guest = UUID.randomUUID();
            updated = sessions.enroll(updated, guest);
            assertSame(updated, sessions.player(guest));
            assertSame(updated, sessions.player(leader));
        }
        assertEquals(group.pocket(), updated.pocket());
        assertEquals(group.id(), updated.id());
        assertEquals(6, updated.roster().members().size());
        var full = updated;
        assertThrows(IllegalArgumentException.class, () -> sessions.enroll(full, UUID.randomUUID()));
    }

    private static ExpeditionRoster solo(UUID player) {
        return new ExpeditionRoster(player, Set.of(player));
    }
}
