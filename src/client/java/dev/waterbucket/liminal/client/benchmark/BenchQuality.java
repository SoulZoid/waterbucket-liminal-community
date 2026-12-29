package dev.waterbucket.liminal.client.benchmark;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

enum BenchQuality {
    MINIMAL, LOW, MEDIUM, HIGH;

    BenchQuality next() {
        return switch (this) {
            case MINIMAL -> LOW;
            case LOW -> MEDIUM;
            case MEDIUM -> HIGH;
            case HIGH -> MINIMAL;
        };
    }

    String label() {
        return name().toLowerCase(Locale.ROOT);
    }

    static BenchQuality load() {
        Path file = file();
        if (!Files.exists(file)) return MEDIUM;
        try (var reader = Files.newBufferedReader(file)) {
            var properties = new Properties();
            properties.load(reader);
            return valueOf(properties.getProperty("preset", "medium").strip().toUpperCase(Locale.ROOT));
        } catch (IOException | IllegalArgumentException failure) {
            LoggerFactory.getLogger("waterbucket_liminal").warn("Could not load benchmark graphics preset", failure);
            return MEDIUM;
        }
    }

    void save() {
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, "preset=" + label() + "\n");
        } catch (IOException failure) {
            LoggerFactory.getLogger("waterbucket_liminal").warn("Could not save benchmark graphics preset", failure);
        }
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("waterbucket-liminal-benchmark.properties");
    }
}
