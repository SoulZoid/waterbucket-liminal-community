package dev.waterbucket.liminal.survival;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public enum CameraMode {
    STANDARD("Standard"), LOW_LIGHT("Low light"), INFRARED("Infrared"), THERMAL("Thermal");

    private static final int CAPACITY = 240;
    private static AttachmentType<Integer> battery;
    private final String label;

    CameraMode(String label) { this.label = label; }

    public String label() { return label; }

    public CameraMode next() { return values()[(ordinal() + 1) % values().length]; }

    public static void register() {
        battery = AttachmentRegistry.createPersistent(ResourceLocation.fromNamespaceAndPath(
                "waterbucket_liminal", "camera_charge"), Codec.intRange(0, CAPACITY));
    }

    public static int seconds(ServerPlayer player) {
        return player.getAttachedOrElse(battery, CAPACITY);
    }

    public static int percent(ServerPlayer player) {
        return (seconds(player) * 100 + CAPACITY - 1) / CAPACITY;
    }

    public static void restore(ServerPlayer player, int seconds) {
        player.setAttached(battery, seconds);
    }

    public static void drain(ServerPlayer player) {
        player.setAttached(battery, Math.max(0, seconds(player) - 1));
    }
}
