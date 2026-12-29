package dev.waterbucket.liminal.expedition;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public record ExpeditionRoster(UUID leader, Set<UUID> members) {
    public ExpeditionRoster {
        Objects.requireNonNull(leader, "leader");
        members = Set.copyOf(members);
        if (!members.contains(leader)) {
            throw new IllegalArgumentException("The expedition leader must be a member");
        }
    }
}
