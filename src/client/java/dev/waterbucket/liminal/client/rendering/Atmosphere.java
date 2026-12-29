package dev.waterbucket.liminal.client.rendering;

import dev.waterbucket.liminal.dimension.ComplexDimension;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.network.ExpeditionStatus;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Properties;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.LightLayer;
import org.slf4j.LoggerFactory;

public final class Atmosphere {
    private static Settings settings = Settings.DEFAULT;
    private static ExpeditionStatus status = ExpeditionStatus.WAITING;
    private static float adaptedLight = 8;
    private static float fogRed = Profile.OFFICE.red;
    private static float fogGreen = Profile.OFFICE.green;
    private static float fogBlue = Profile.OFFICE.blue;
    private static float fogDistance = Profile.OFFICE.distance;
    private static float roomTone = Profile.OFFICE.tone;
    private static Profile currentProfile = Profile.OFFICE;
    private static final BlockPos.MutableBlockPos FLOOR_SAMPLE = new BlockPos.MutableBlockPos();

    private static final float DEFAULT_UNPOWERED_AMBIENT = .085f;

    private Atmosphere() {}

    public static void load() {
        var file = FabricLoader.getInstance().getConfigDir().resolve("waterbucket-liminal-client.properties");
        var properties = new Properties();
        try {
            if (Files.exists(file)) {
                try (var reader = Files.newBufferedReader(file)) {
                    properties.load(reader);
                }
            } else {
                Files.createDirectories(file.getParent());
                Files.writeString(file, """
                        # Liminal client options. Restart the client after editing.
                        fog=true
                        interactionHints=true
                        interactionDot=true
                        conditionText=false
                        hideHand=true
                        transitions=true
                        roomTone=true
                        vignette=true
                        equipmentMotion=true
                        unpoweredAmbient=0.085
                        """);
            }
            settings = new Settings(option(properties, "fog"), option(properties, "interactionHints"),
                    option(properties, "hideHand"), option(properties, "transitions"), option(properties, "roomTone"),
                    option(properties, "vignette"),
                    option(properties, "interactionDot"),
                    Boolean.parseBoolean(properties.getProperty("conditionText", "false")),
                    option(properties, "equipmentMotion"),
                    number(properties, "unpoweredAmbient", DEFAULT_UNPOWERED_AMBIENT, .05f, .40f));
        } catch (IOException | IllegalArgumentException error) {
            LoggerFactory.getLogger("waterbucket_liminal").warn("Could not load Liminal visual options", error);
        }
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!inComplex() || client.player == null || client.level == null) {
                adaptedLight = 8;
                currentProfile = Profile.OFFICE;
                fogRed = Profile.OFFICE.red;
                fogGreen = Profile.OFFICE.green;
                fogBlue = Profile.OFFICE.blue;
                fogDistance = Profile.OFFICE.distance;
                roomTone = Profile.OFFICE.tone;
                return;
            }
            int light = client.level.getBrightness(LightLayer.BLOCK, client.player.blockPosition());
            adaptedLight += (light - adaptedLight) * (light > adaptedLight ? .16f : .035f);
            FLOOR_SAMPLE.set(client.player.getBlockX(), Pocket.BASE_Y, client.player.getBlockZ());
            var floor = client.level.getBlockState(FLOOR_SAMPLE);
            if (!floor.isAir()) {
                String surface = BuiltInRegistries.BLOCK.getKey(floor.getBlock()).getPath();
                currentProfile = Profile.of(surface, status.depth());
            }
            fogRed += (currentProfile.red - fogRed) * .12f;
            fogGreen += (currentProfile.green - fogGreen) * .12f;
            fogBlue += (currentProfile.blue - fogBlue) * .12f;
            fogDistance += (currentProfile.distance - fogDistance) * .12f;
            roomTone += (currentProfile.tone - roomTone) * .065f;
        });
    }

    private static boolean option(Properties properties, String name) {
        return !properties.getProperty(name, "true").trim().equalsIgnoreCase("false");
    }

    private static float number(Properties properties, String name, float fallback, float min, float max) {
        try {
            float value = Float.parseFloat(properties.getProperty(name, Float.toString(fallback)));
            if (Float.isFinite(value)) return Math.clamp(value, min, max);
        } catch (NumberFormatException ignored) {
            // Retain the default for an invalid local value.
        }
        return fallback;
    }

    public static boolean inComplex() {
        var level = Minecraft.getInstance().level;
        return level != null && level.dimension().equals(ComplexDimension.KEY);
    }

    public static Settings settings() { return settings; }
    public static ExpeditionStatus status() { return status; }
    public static void update(ExpeditionStatus value) { status = value; }
    public static float fogRed() { return fogRed; }
    public static float fogGreen() { return fogGreen; }
    public static float fogBlue() { return fogBlue; }
    public static float fogDistance() { return fogDistance; }
    public static float roomTone() { return roomTone; }

    static int vignetteOpacity() {
        return Math.min(100, Math.round(28 + adaptedLight * 2.5f + status.exposure() * .95f));
    }

    private enum Profile {
        OFFICE(.069f, .066f, .05f, 36, .26f),
        HOTEL(.079f, .061f, .046f, 37, .2f),
        SERVICE(.043f, .065f, .066f, 24, .38f),
        INVERTED(.068f, .065f, .078f, 27, .16f);

        final float red, green, blue, distance, tone;

        Profile(float red, float green, float blue, float distance, float tone) {
            this.red = red;
            this.green = green;
            this.blue = blue;
            this.distance = distance;
            this.tone = tone;
        }

        static Profile of(String floor, int depth) {
            return switch (floor) {
                case "hotel_carpet", "hardwood" -> HOTEL;
                case "rubber", "ceramic_floor", "concrete", "vinyl" -> SERVICE;
                case "polished_concrete" -> depth >= 72 ? INVERTED : SERVICE;
                case "office_carpet", "stained_carpet" -> OFFICE;
                default -> depth >= 72 ? INVERTED : depth >= 30 ? SERVICE : OFFICE;
            };
        }
    }

    public record Settings(boolean fog, boolean interactionHints, boolean hideHand, boolean transitions,
                           boolean roomTone, boolean vignette, boolean interactionDot,
                           boolean conditionText, boolean equipmentMotion, float unpoweredAmbient) {
        private static final Settings DEFAULT = new Settings(true, true, true, true, true, true, true, false, true, DEFAULT_UNPOWERED_AMBIENT);
    }
}
