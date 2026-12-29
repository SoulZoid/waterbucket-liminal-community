package dev.waterbucket.liminal.server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.waterbucket.liminal.anomaly.Anomaly;
import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.corruption.Corruption;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.expedition.Expeditions.Run;
import dev.waterbucket.liminal.expedition.ExpeditionDirector;
import dev.waterbucket.liminal.survival.SurvivalRules;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class ExpeditionStore {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path directory;

    ExpeditionStore(Path directory) {
        this.directory = directory;
    }

    Corruption policy() {
        Corruption baseline = read("corruption.json", Corruption.class, Corruption.DEFAULT);
        if (!Files.exists(directory.resolve("corruption.json"))) write("corruption.json", baseline);
        return baseline;
    }

    AnomalyPolicy anomalies() {
        AnomalyPolicy policy = read("anomalies.json", AnomalyPolicy.class, AnomalyPolicy.DEFAULT);
        if (!Files.exists(directory.resolve("anomalies.json"))) write("anomalies.json", policy);
        return policy;
    }

    SurvivalRules survivalRules() {
        SurvivalRules rules = read("survival.json", SurvivalRules.class, SurvivalRules.DEFAULT);
        if (!Files.exists(directory.resolve("survival.json"))) write("survival.json", rules);
        return rules;
    }

    Snapshot load() {
        Snapshot snapshot = read("expeditions.json", Snapshot.class, new Snapshot(1, List.of(), List.of()));
        if ((snapshot.schema() != 1 && snapshot.schema() != 2) || snapshot.runs() == null || snapshot.floors() == null) {
            throw new IllegalStateException("Unsupported Waterbucket Liminal expedition state");
        }
        return snapshot;
    }

    void save(Snapshot snapshot) {
        write("expeditions.json", snapshot);
    }

    <T> T read(String name, Class<T> type, T fallback) {
        Path file = directory.resolve(name);
        if (Files.notExists(file)) return fallback;
        try (var reader = Files.newBufferedReader(file)) {
            T value = JSON.fromJson(reader, type);
            if (value == null) throw new IllegalStateException("Empty Liminal state file " + name);
            return value;
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not read Liminal state " + name, failure);
        }
    }

    void write(String name, Object state) {
        try {
            Files.createDirectories(directory);
            Path temporary = directory.resolve(name + ".tmp");
            try (var writer = Files.newBufferedWriter(temporary)) {
                JSON.toJson(state, writer);
            }
            Files.move(temporary, directory.resolve(name), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not write Liminal state " + name, failure);
        }
    }

    record Snapshot(int schema, List<Run> runs, List<Footprint> floors,
                    Set<Pocket> completed, Map<UUID, Pocket> landings,
                    Map<UUID, ExpeditionDirector.State> graphs, Map<UUID, Integer> exposureSeconds) {
        Snapshot {
            exposureSeconds = exposureSeconds == null ? Map.of() : Map.copyOf(exposureSeconds);
            graphs = graphs == null ? Map.of() : Map.copyOf(graphs);
            completed = completed == null ? Set.of() : Set.copyOf(completed);
            landings = landings == null ? Map.of() : Map.copyOf(landings);
        }

        Snapshot(int schema, List<Run> runs, List<Footprint> floors) {
            this(schema, runs, floors, Set.of(), Map.of(), Map.of(), Map.of());
        }
    }

    // Store the policy as well as the seed so old geometry can be cleared after a policy edit.
    record Footprint(Pocket pocket, long seed, int depth, Double forcedCorruption,
                     Anomaly forcedAnomaly, Corruption policy, AnomalyPolicy anomalies, int geometryVersion, boolean mainPower,
                     Set<UUID> closedDoors, String generator) {
        Footprint {
            closedDoors = closedDoors == null ? Set.of() : Set.copyOf(closedDoors);
        }

        Footprint(Pocket pocket, long seed, int depth, Double forcedCorruption,
                  Anomaly forcedAnomaly, Corruption policy, AnomalyPolicy anomalies, int geometryVersion,
                  boolean mainPower, Set<UUID> closedDoors) {
            this(pocket, seed, depth, forcedCorruption, forcedAnomaly, policy, anomalies, geometryVersion, mainPower,
                    closedDoors, null);
        }

        Footprint(Pocket pocket, long seed, int depth, Double forcedCorruption,
                  Anomaly forcedAnomaly, Corruption policy, AnomalyPolicy anomalies, int geometryVersion, boolean mainPower) {
            this(pocket, seed, depth, forcedCorruption, forcedAnomaly, policy, anomalies, geometryVersion, mainPower, Set.of());
        }
        Footprint(Pocket pocket, long seed, int depth, Double forcedCorruption, Anomaly forcedAnomaly,
                  Corruption policy, AnomalyPolicy anomalies, int geometryVersion) {
            this(pocket, seed, depth, forcedCorruption, forcedAnomaly, policy, anomalies, geometryVersion, false);
        }
        private static final int CURRENT_GEOMETRY = dev.waterbucket.liminal.generation.OfficeArchitecture.VERSION;

        boolean office() {
            return geometryVersion >= 5;
        }

        Footprint powered() {
            return new Footprint(pocket, seed, depth, forcedCorruption, forcedAnomaly, policy, anomalies, geometryVersion, true, closedDoors, generator);
        }

        Footprint currentGeometry() {
            return new Footprint(pocket, seed, depth, forcedCorruption, forcedAnomaly, policy, anomalies, Math.max(4, geometryVersion), mainPower, closedDoors, generator);
        }

        Footprint settledDoor(UUID id, boolean closed) {
            var updated = new java.util.HashSet<>(closedDoors);
            if (!(closed ? updated.add(id) : updated.remove(id))) return this;
            return new Footprint(pocket, seed, depth, forcedCorruption, forcedAnomaly, policy, anomalies,
                    geometryVersion, mainPower, updated, generator);
        }

        boolean needsLegacyClear() {
            return geometryVersion < 4;
        }

        static Footprint of(Run run, Corruption policy, AnomalyPolicy anomalies) {
            return of(run, policy, anomalies, true);
        }

        static Footprint of(Run run, Corruption policy, AnomalyPolicy anomalies, boolean office) {
            return new Footprint(run.pocket(), run.seed(), run.depth(), run.forcedCorruption(), run.forcedAnomaly(), policy, anomalies, office ? CURRENT_GEOMETRY : 4);
        }
    }
}
