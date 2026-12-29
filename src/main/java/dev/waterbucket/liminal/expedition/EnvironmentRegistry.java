package dev.waterbucket.liminal.expedition;

import com.google.gson.Gson;
import dev.waterbucket.liminal.dimension.Pocket;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public final class EnvironmentRegistry {
    private final Map<String, Definition> definitions = new TreeMap<>();

    public EnvironmentRegistry(Collection<Definition> entries) {
        for (Definition entry : entries) {
            if (definitions.putIfAbsent(entry.id(), entry) != null) {
                throw new IllegalArgumentException("Duplicate environment " + entry.id());
            }
        }
        if (definitions.isEmpty()) throw new IllegalArgumentException("Empty environment registry");
    }

    public static EnvironmentRegistry builtIn() {
        try (var stream = Objects.requireNonNull(EnvironmentRegistry.class.getResourceAsStream(
                "/data/waterbucket_liminal/expedition/environments.json"));
             var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            var data = new Gson().fromJson(reader, RegistryFile.class);
            if (data.schema() != 1) throw new IllegalArgumentException("Unsupported environment registry schema");
            var entries = new java.util.ArrayList<>(data.environments());
            if (dev.waterbucket.liminal.generation.FoundryGreybox.enabled()) {
                for (String id : dev.waterbucket.liminal.generation.FoundryGreybox.IDS) {
                    entries.add(new Definition(id, id, id, new Footprint(96, 96, 128),
                            1, false, false, List.of("main_power"), List.of("freight_lift"), Map.of(), Map.of()));
                }
            }
            if (Boolean.getBoolean("waterbucket_liminal.director_fixture")) entries.add(new Definition("dev_transfer_chamber", "dev_transfer_chamber",
                    dev.waterbucket.liminal.generation.DirectorFixture.GENERATOR, new Footprint(32, 32, 128),
                    1, false, false, List.of("main_power"), List.of("freight_lift"), Map.of(), Map.of()));
            return new EnvironmentRegistry(entries);
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }

    public Definition get(String id) {
        return Objects.requireNonNull(definitions.get(id), "Unknown environment " + id);
    }

    public Collection<Definition> entries() {
        return java.util.Collections.unmodifiableCollection(definitions.values());
    }

    private record RegistryFile(int schema, List<Definition> environments) {}

    public record Footprint(int width, int length, int margin) {
        public Footprint {
            if (width <= 0 || length <= 0 || margin < 0
                    || Math.max(width, length) + 2L * margin > Pocket.SPACING) {
                throw new IllegalArgumentException("Footprint exceeds reserved cell");
            }
        }
    }

    public record Definition(String id, String family, String generator, Footprint footprint, int weight,
                             boolean entryOnly, boolean escapeEligible, List<String> objectives,
                             List<String> transitions, Map<String, String> properties,
                             Map<String, Double> characteristicWeights) {
        public Definition {
            for (String key : List.of(id, family, generator)) {
                if (!key.matches("[a-z0-9_./:-]+")) throw new IllegalArgumentException("Invalid identifier " + key);
            }
            Objects.requireNonNull(footprint);
            if (weight <= 0) throw new IllegalArgumentException("Environment weight must be positive");
            objectives = objectives == null ? List.of() : List.copyOf(objectives);
            transitions = transitions == null ? List.of() : List.copyOf(transitions);
            properties = properties == null ? Map.of() : Map.copyOf(properties);
            characteristicWeights = characteristicWeights == null ? Map.of() : Map.copyOf(characteristicWeights);
            if (characteristicWeights.values().stream().anyMatch(value -> !Double.isFinite(value) || Math.abs(value) > 16)) {
                throw new IllegalArgumentException("Invalid characteristic weight");
            }
        }
    }
}
