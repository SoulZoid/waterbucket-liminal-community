package dev.waterbucket.liminal.client.equipment;

import java.util.function.DoubleSupplier;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;

/** Samples the attachment transforms in the regular world entity pass. */
public final class CarryProjection {
    private static final Matrix4f worldToClip = new Matrix4f();
    private static final Vector4f point = new Vector4f();
    private static final float[] x = new float[6];
    private static final float[] y = new float[6];
    private static DoubleSupplier alpha = () -> 1;
    private static int player = -1;
    private static int captured;

    private CarryProjection() {}

    public static void register() {
        WorldRenderEvents.START.register(context -> {
            var client = Minecraft.getInstance();
            captured = 0;
            player = client.screen instanceof PhysicalScreen && client.player != null ? client.player.getId() : -1;
            if (player >= 0) worldToClip.set(context.projectionMatrix()).mul(context.positionMatrix());
        });
        WorldRenderEvents.END.register(context -> player = -1);
    }

    public static void setAlpha(DoubleSupplier supplier) { alpha = supplier; }

    static float alpha() { return (float) alpha.getAsDouble(); }

    public static void capture(int entityId, int slot, Matrix4fc cameraRelativePose) {
        if (player < 0 || entityId != player) return;
        point.set(cameraRelativePose.m30(), cameraRelativePose.m31(), cameraRelativePose.m32(), 1);
        worldToClip.transform(point);
        if (point.w <= 0 || Math.abs(point.x) > point.w || Math.abs(point.y) > point.w) return;
        x[slot] = .5f + .5f * point.x / point.w;
        y[slot] = .5f - .5f * point.y / point.w;
        captured |= 1 << slot;
    }

    static boolean has(int slot) { return (captured & (1 << slot)) != 0; }
    static int x(int slot, int width) { return Math.round(x[slot] * width); }
    static int y(int slot, int height) { return Math.round(y[slot] * height); }
}
