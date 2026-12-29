package dev.waterbucket.liminal.client.equipment;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import java.util.UUID;

/** Controlled poses for the disposable Minecraft client GameTest. */
public final class ViewmodelLab {
    private static final boolean ENABLED = FabricLoader.getInstance().isDevelopmentEnvironment()
            && Boolean.getBoolean("waterbucket_liminal.viewmodel_tour");
    private static Sample sample;
    private static PlayerSkin skin;
    private static long poseNanos;
    private static long drawNanos;
    private static int frames;

    private ViewmodelLab() {}

    public static void inspect(int slot, float yaw, float pitch) {
        inspect(slot, yaw, pitch, 0);
    }

    public static void inspect(int slot, float yaw, float pitch, float lift) {
        inspect(new Sample(slot, yaw, pitch, lift, 0));
    }

    public static void inspectCarry(int slot, float yaw, float pitch, float carry) {
        inspect(new Sample(slot, yaw, pitch, 0, carry));
    }

    private static void inspect(Sample pose) {
        if (!ENABLED) throw new IllegalStateException("The viewmodel lab is only available in its development run");
        sample = pose;
        frames = 0;
        poseNanos = 0;
        drawNanos = 0;
    }

    public static void skin(PlayerSkin.Model model) {
        skin(model, "");
    }

    public static void skin(PlayerSkin.Model model, String name) {
        if (!ENABLED) throw new IllegalStateException("The viewmodel lab is only available in its development run");
        for (int i = 0; i < 18; i++) {
            PlayerSkin candidate = DefaultPlayerSkin.get(new UUID(0, i));
            if (candidate.model() == model && (name.isEmpty() || candidate.texture().getPath().endsWith("/" + name + ".png"))) {
                skin = candidate;
                return;
            }
        }
        throw new IllegalStateException("No default skin for " + model + " " + name);
    }

    static PlayerSkin skin(PlayerSkin actual) { return ENABLED && skin != null ? skin : actual; }

    public static Sample sample() { return ENABLED ? sample : null; }

    public static void measure(long pose, long draw) {
        poseNanos += pose;
        drawNanos += draw;
        frames++;
    }

    public static String timings() {
        if (frames == 0) return "No hand submission";
        return String.format(java.util.Locale.ROOT, "pose %.3f ms, mesh and submission %.3f ms across %d frames",
                poseNanos / (frames * 1_000_000.0), drawNanos / (frames * 1_000_000.0), frames);
    }

    public record Sample(int slot, float yaw, float pitch, float lift, float carry) {}
}
