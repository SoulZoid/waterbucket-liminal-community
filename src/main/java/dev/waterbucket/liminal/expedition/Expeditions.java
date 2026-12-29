package dev.waterbucket.liminal.expedition;

import dev.waterbucket.liminal.anomaly.Anomaly;
import dev.waterbucket.liminal.dimension.Pocket;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.UUID;

/** Server-thread session index. A retired slot remains reserved until its blocks are cleared. */
public final class Expeditions {
    private final LinkedHashMap<Integer, Run> bySlot = new LinkedHashMap<>();
    private final HashMap<UUID, Run> byPlayer = new HashMap<>();
    private final Set<Integer> retiring = new HashSet<>();

    public Run start(long seed, ExpeditionRoster roster) {
        if (roster.members().stream().anyMatch(byPlayer::containsKey)) {
            throw new IllegalArgumentException("A roster member is already in an expedition");
        }
        for (int slot = 0; slot < Pocket.SLOTS; slot++) {
            if (!bySlot.containsKey(slot) && !retiring.contains(slot)) {
                Run run = new Run(UUID.randomUUID(), seed, roster, new Pocket(slot, 0), 0, Set.of(), null, null);
                install(run);
                return run;
            }
        }
        throw new IllegalStateException("All expedition spaces are occupied or being cleared");
    }

    public void install(Run run) {
        if (bySlot.containsKey(run.pocket().slot()) || retiring.contains(run.pocket().slot())
                || run.roster().members().stream().anyMatch(byPlayer::containsKey)) {
            throw new IllegalArgumentException("Overlapping expedition state");
        }
        bySlot.put(run.pocket().slot(), run);
        run.roster().members().forEach(player -> byPlayer.put(player, run));
    }

    public Run player(UUID id) { return byPlayer.get(id); }
    public Run slot(int slot) { return bySlot.get(slot); }
    public Collection<Run> active() { return java.util.List.copyOf(bySlot.values()); }

    public void replace(Run run) {
        Run former = bySlot.get(run.pocket().slot());
        if (former == null || !former.id().equals(run.id()) || !former.roster().equals(run.roster())) {
            throw new IllegalArgumentException("The expedition is no longer active");
        }
        bySlot.put(run.pocket().slot(), run);
        run.roster().members().forEach(player -> byPlayer.put(player, run));
    }

    public Run enroll(Run run, UUID player) {
        if (bySlot.get(run.pocket().slot()) != run) {
            throw new IllegalArgumentException("The expedition is no longer active");
        }
        if (byPlayer.containsKey(player)) {
            throw new IllegalArgumentException("The player is already in an expedition");
        }
        Set<UUID> members = new HashSet<>(run.roster().members());
        if (members.size() >= 6) throw new IllegalArgumentException("The expedition already has six players");
        members.add(player);
        Run updated = new Run(run.id(), run.seed(), new ExpeditionRoster(run.roster().leader(), members),
                run.pocket(), run.depth(), run.dead(), run.forcedCorruption(), run.forcedAnomaly());
        bySlot.put(updated.pocket().slot(), updated);
        members.forEach(id -> byPlayer.put(id, updated));
        return updated;
    }

    /** Release one roster entry without retiring the slot or moving any other player. */
    public Run leave(Run run, UUID player) {
        if (bySlot.get(run.pocket().slot()) != run || byPlayer.get(player) != run)
            throw new IllegalArgumentException("The player is no longer in this expedition");
        Set<UUID> members = new HashSet<>(run.roster().members());
        members.remove(player);
        if (members.isEmpty()) throw new IllegalStateException("The last member must retire the expedition");
        UUID leader = run.roster().leader();
        if (player.equals(leader)) {
            leader = members.stream().min(java.util.Comparator.<UUID, Boolean>comparing(run.dead()::contains)
                    .thenComparing(UUID::compareTo)).orElseThrow();
        }
        Set<UUID> dead = new HashSet<>(run.dead());
        dead.remove(player);
        Run updated = new Run(run.id(), run.seed(), new ExpeditionRoster(leader, members),
                run.pocket(), run.depth(), dead, run.forcedCorruption(), run.forcedAnomaly());
        bySlot.put(updated.pocket().slot(), updated);
        byPlayer.remove(player);
        members.forEach(id -> byPlayer.put(id, updated));
        return updated;
    }

    public void retire(Run run) {
        if (bySlot.get(run.pocket().slot()) != run) {
            throw new IllegalArgumentException("The expedition is no longer active");
        }
        bySlot.remove(run.pocket().slot());
        run.roster().members().forEach(byPlayer::remove);
        retiring.add(run.pocket().slot());
    }

    public void hold(int slot) {
        if (bySlot.containsKey(slot)) throw new IllegalStateException("Slot is still active");
        retiring.add(slot);
    }

    public void released(int slot) { retiring.remove(slot); }

    public record Run(UUID id, long seed, ExpeditionRoster roster, Pocket pocket, int depth,
                      Set<UUID> dead, Double forcedCorruption, Anomaly forcedAnomaly) {
        public Run {
            dead = Set.copyOf(dead);
            if (id == null || roster == null || pocket == null || depth < 0 || !roster.members().containsAll(dead)) {
                throw new IllegalArgumentException("Invalid expedition state");
            }
        }

        public Run next(Pocket location, int destination, Double corruption, Anomaly anomaly) {
            return new Run(id, seed, roster, location, destination, dead, corruption, anomaly);
        }

        public Run kill(UUID player) {
            Set<UUID> victims = new HashSet<>(dead);
            victims.add(player);
            return new Run(id, seed, roster, pocket, depth, victims, forcedCorruption, forcedAnomaly);
        }
    }
}
