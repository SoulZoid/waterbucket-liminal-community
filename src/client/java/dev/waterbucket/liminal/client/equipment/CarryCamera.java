package dev.waterbucket.liminal.client.equipment;

import dev.waterbucket.liminal.client.audio.FreightRide;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A presentation-only pose for the main world camera. */
public final class CarryCamera {
    private static final long OPEN_NANOS = 1_050_000_000L;
    private static final long CLOSE_NANOS = 800_000_000L;
    private static final double[] RADII = {2.30, 1.76, 1.30, .90};
    private static final double MIN_CLEARANCE = .48;
    private static final double MIN_BODY_DISTANCE = .47;
    private static final double LIFT = .20;

    private static LocalPlayer viewer;
    private static ClientLevel world;
    private static int depth;
    private static UUID expedition;
    private static Vec3 lastEye;
    private static float originalYaw;
    private static float progress;
    private static double radius;
    private static long lastFrame;

    private CarryCamera() {}

    public record View(Vec3 position, float yaw, float pitch, boolean detached) {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!opening(client) && progress == 0) return;
            if (!valid(client) || changedExpedition(client)) interrupt(client);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> interrupt(client));
    }

    /** Called on the client thread when the server reports that the local player took damage. */
    public static void damageReceived(Minecraft client) {
        if (hidesFirstPerson(client)) interrupt(client);
    }

    public static float progress() { return progress; }

    public static float indicatorAlpha() {
        return ease((progress - .67f) / .33f);
    }

    public static boolean hidesFirstPerson(Minecraft client) {
        return progress > 0 || opening(client);
    }

    /**
     * Called after vanilla sets up the camera. The returned pose affects the same world
     * pass as the vanilla eye, including entity culling, fog and the player's own renderer.
     */
    public static View sample(Minecraft client, Camera camera, boolean vanillaDetached) {
        boolean opening = opening(client);
        if (!opening && progress == 0) return null;
        if (vanillaDetached || !valid(client) || changedExpedition(client)
                || camera.getEntity() != client.player) {
            interrupt(client);
            return null;
        }

        long now = System.nanoTime();
        Vec3 eye = camera.getPosition();
        double clearance = Math.max(MIN_CLEARANCE, camera.getNearPlane().getTopLeft().length() + .25);
        if (viewer == null) begin(client, eye, camera.getYRot(), now, clearance);
        if (lastEye.distanceToSqr(eye) > .80 * .80) {
            interrupt(client);
            return null;
        }
        long elapsed = Math.clamp(now - lastFrame, 0, 55_000_000L);
        lastFrame = now;
        progress = Math.clamp(progress + (opening ? (float) elapsed / OPEN_NANOS
                : -(float) elapsed / CLOSE_NANOS), 0, 1);

        double allowed = clearRadius(client.level, client.player, eye, lastEye, clearance);
        // Newly occupied space immediately overrides a cinematic pose. Increasing the
        // radius is amortized so a door opening never makes the camera jump outward.
        radius = Math.min(allowed, radius + elapsed * 4.0e-9);
        lastEye = eye;
        if (progress == 0 && !opening) {
            reset();
            return null;
        }
        if (radius == 0) return null;

        // A recovering clearance begins again at the eye, even with the UI already settled.
        float support = ease((float) (radius / RADII[RADII.length - 1]));
        float pullback = ease(progress / .35f) * support;
        float turn = ease((progress - .32f) / .68f) * support;
        float movementYaw = Mth.rotLerp(pullback, camera.getYRot(), originalYaw);
        float arc = Mth.rotLerp(turn, movementYaw, client.player.yBodyRot) + 180 * turn;
        double angle = Math.toRadians(arc);
        double distance = radius * pullback;
        Vec3 position = eye.add(Math.sin(angle) * distance, LIFT * pullback, -Math.cos(angle) * distance);
        Vec3 toward = eye.add(0, -.46 * pullback, 0).subtract(position);
        float targetYaw = (float) Math.toDegrees(Math.atan2(-toward.x, toward.z));
        float targetPitch = (float) -Math.toDegrees(Math.atan2(toward.y, toward.horizontalDistance()));
        return new View(position, Mth.rotLerp(pullback, camera.getYRot(), targetYaw),
                Mth.lerp(pullback, camera.getXRot(), targetPitch), distance > MIN_BODY_DISTANCE);
    }

    private static double clearRadius(ClientLevel level, LocalPlayer player, Vec3 eye, Vec3 previousEye,
                                      double clearance) {
        // Reserve the entire swept orbit with near-plane and occlusion clearance.
        // This rejects nearby corners and door apertures even when the next pose alone fits.
        // The envelope also includes the eye's movement since the last rendered frame.
        AABB eyes = new AABB(eye, previousEye).expandTowards(0, LIFT, 0).inflate(0, clearance, 0);
        for (double radius : RADII) {
            double extent = radius + clearance;
            AABB volume = eyes.inflate(extent, 0, extent);
            if (boundsLoaded(level, volume) && level.getWorldBorder().isWithinBounds(volume)
                    && !level.getBlockCollisions(player, volume).iterator().hasNext()) return radius;
        }
        return 0;
    }

    private static boolean boundsLoaded(ClientLevel level, AABB volume) {
        return level.isLoaded(BlockPos.containing(volume.minX, volume.minY, volume.minZ))
                && level.isLoaded(BlockPos.containing(volume.minX, volume.minY, volume.maxZ))
                && level.isLoaded(BlockPos.containing(volume.maxX, volume.maxY, volume.minZ))
                && level.isLoaded(BlockPos.containing(volume.maxX, volume.maxY, volume.maxZ));
    }

    private static boolean opening(Minecraft client) {
        return client.screen instanceof PhysicalScreen;
    }

    private static boolean valid(Minecraft client) {
        var player = client.player;
        var status = Atmosphere.status();
        return FieldEquipment.active(client) && !status.dead() && !status.liftArrival() && !FreightRide.active()
                && player.hurtTime == 0 && !player.isPassenger() && !player.isFallFlying()
                && !player.isSwimming() && !player.isSleeping()
                && (player.onGround() || (player.fallDistance <= .35 && player.getDeltaMovement().y >= -.22));
    }

    private static boolean changedExpedition(Minecraft client) {
        if (viewer == null) return false;
        return client.player != viewer || client.level != world || Atmosphere.status().depth() != depth
                || !FieldEquipment.floorView().expedition().equals(expedition);
    }

    private static void begin(Minecraft client, Vec3 eye, float yaw, long now, double clearance) {
        viewer = client.player;
        world = client.level;
        depth = Atmosphere.status().depth();
        expedition = FieldEquipment.floorView().expedition();
        lastEye = eye;
        originalYaw = yaw;
        lastFrame = now;
        radius = clearRadius(world, viewer, eye, eye, clearance);
    }

    private static void interrupt(Minecraft client) {
        reset();
        if (opening(client)) client.setScreen(null);
    }

    private static void reset() {
        progress = 0;
        radius = 0;
        viewer = null;
        world = null;
        expedition = null;
        lastEye = null;
    }

    private static float ease(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
