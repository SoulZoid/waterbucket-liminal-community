package dev.waterbucket.liminal.expedition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ExpeditionRosterTest {
    @Test
    void capturesAnIndependentRoster() {
        UUID leader = UUID.randomUUID();
        Set<UUID> members = new HashSet<>(Set.of(leader));
        ExpeditionRoster roster = new ExpeditionRoster(leader, members);
        members.clear();
        assertEquals(Set.of(leader), roster.members());
    }

    @Test
    void rejectsALeaderOutsideTheRoster() {
        assertThrows(IllegalArgumentException.class,
                () -> new ExpeditionRoster(UUID.randomUUID(), Set.of()));
    }

    @Test
    void laterInputSetAdditionsDoNotAffectRoster() {
        UUID leader = UUID.randomUUID();
        Set<UUID> members = new HashSet<>(Set.of(leader));
        ExpeditionRoster roster = new ExpeditionRoster(leader, members);
        members.add(UUID.randomUUID());
        assertEquals(Set.of(leader), roster.members());
    }

    @Test
    void rosterMembersRejectsMutation() {
        UUID leader = UUID.randomUUID();
        Set<UUID> members = new HashSet<>(Set.of(leader));
        ExpeditionRoster roster = new ExpeditionRoster(leader, members);
        assertThrows(UnsupportedOperationException.class,
                () -> roster.members().add(UUID.randomUUID()));
    }
}
