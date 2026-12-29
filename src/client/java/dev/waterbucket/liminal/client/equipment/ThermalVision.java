package dev.waterbucket.liminal.client.equipment;

import dev.waterbucket.liminal.client.capture.FrameCapture;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.survival.CameraMode;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/** Heat palettes replace textures on the normal depth-tested models. */
public final class ThermalVision {
    private static final double RANGE_SQUARED = 14 * 14;

    public enum Signature {
        HUMAN("human"), STALKER("stalker");

        private final ResourceLocation texture;

        Signature(String name) {
            texture = ResourceLocation.fromNamespaceAndPath("waterbucket_liminal",
                    "textures/equipment/thermal_" + name + ".png");
        }

        public ResourceLocation texture() { return texture; }
    }

    private ThermalVision() {}

    public static boolean active(double distanceSquared) {
        var status = Atmosphere.status();
        return distanceSquared <= RANGE_SQUARED && Atmosphere.inComplex() && !status.dead()
                && Camcorder.viewfinder(Minecraft.getInstance()) && status.cameraMode() == CameraMode.THERMAL
                && !FrameCapture.diagnosticFrame();
    }
}
