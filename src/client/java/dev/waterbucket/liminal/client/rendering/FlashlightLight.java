package dev.waterbucket.liminal.client.rendering;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import dev.waterbucket.liminal.dimension.ComplexDimension;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.optics.FlashlightOptics;
import it.unimi.dsi.fastutil.objects.Object2FloatOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** One aim pose and one bounded shadow cache per rendered frame. */
public final class FlashlightLight {
    private static final double BEAM_COS_SQUARED = FlashlightOptics.SPILL_COSINE * FlashlightOptics.SPILL_COSINE;
    private static final double BEAM_SIN = Math.sqrt(1 - BEAM_COS_SQUARED);
    private static final double INFRARED_COS_SQUARED = .77 * .77;
    private static final double INFRARED_SIN = Math.sqrt(1 - INFRARED_COS_SQUARED);
    private static final int MAX_SURFACE_RAYS = 2200;
    private static final int MAX_DETAIL_RAYS = 4000;
    private static final RayCache shadows = new RayCache(MAX_SURFACE_RAYS);
    private static final RayCache detailedShadows = new RayCache(MAX_DETAIL_RAYS);
    private static final Reference2ObjectOpenHashMap<VoxelShape, List<AABB>> modelBoxes = new Reference2ObjectOpenHashMap<>();
    private static ClientLevel rayLevel;
    private static Vec3 rayOrigin;
    private static boolean rayInfrared;
    private static long worldRevision, rayWorldRevision, beamRevision;
    private static Vec3 eye;
    private static Vec3 direction;
    private static Minecraft client;
    private static float power;
    private static boolean infrared;

    private FlashlightLight() {}

    // The hand pass follows world lighting. Retain its local grip only, never last frame's world aim.
    private static final Vector3f grip = new Vector3f();
    private static boolean haveGrip;
    private static final float LENS_OFFSET = (8f - 1.06f) / 16f * .40f;

    private static Vector3f aim(Vector3f center) {
        var hit = client.hitResult;
        double distance = hit == null || hit.getType() == HitResult.Type.MISS ? 14
                : client.player.getEyePosition().distanceTo(hit.getLocation());
        return new Vector3f(0, 0, -(float)Math.max(1.3, distance)).sub(center).normalize();
    }

    public static void alignHand(PoseStack poses, org.joml.Matrix4f inverseParent) {
        client = Minecraft.getInstance();
        var matrix = inverseParent.mul(poses.last().pose());
        matrix.getTranslation(grip);
        haveGrip = true;
        var localAim = aim(grip).rotate(matrix.getUnnormalizedRotation(new Quaternionf()).conjugate());
        poses.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 0, -1), localAim));
    }

    private static Vec3 detachedGrip;

    /** ItemInHandLayer has already applied the animated arm in camera-relative world coordinates. */
    public static void alignDetached(PoseStack poses) {
        Camera camera = client.gameRenderer.getMainCamera();
        if (!camera.isDetached() || camera.getEntity() != client.player) return;
        float partial = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        // Item display transform translates (0,2,1) pixels, then turns the barrel +90 around X.
        poses.translate(0, .125, .0625);
        var matrix = poses.last().pose();
        var offset = camera.getPosition().add(matrix.m30(), matrix.m31(), matrix.m32())
                .subtract(client.player.getEyePosition(partial));
        if (offset.lengthSqr() < 3) {
            detachedGrip = offset;
            var axis = client.player.getViewVector(partial).scale(10).subtract(offset).normalize();
            var local = new Vector3f((float)axis.x, (float)axis.y, (float)axis.z)
                    .rotate(matrix.getUnnormalizedRotation(new Quaternionf()).conjugate());
            poses.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), local));
        }
        poses.translate(0, -.125, -.0625);
    }

    private static Vec3 constrainLens(Vec3 eye, Vec3 lens) {
        var clip = new ModelClip(eye, lens);
        var hit = BlockGetter.traverseBlocks(eye, lens, clip, FlashlightLight::clipSurfaceBlock, ignored -> null);
        if (hit == null) return lens;
        // Never start a beam on the far side of a wall, even with the rendered barrel against it.
        return eye.lerp(lens, Math.max(0, (eye.distanceTo(hit.getLocation()) - .035) / eye.distanceTo(lens)));
    }

    public static void begin(Camera camera, boolean active, boolean ir, int charge) {
        client = Minecraft.getInstance();
        Vec3 nextEye = active && client.player != null ? camera.getPosition() : null;
        Vec3 nextDirection = nextEye == null ? null : Vec3.directionFromRotation(camera.getXRot(), camera.getYRot());
        if (nextEye != null && camera.isDetached() && camera.getEntity() == client.player) {
            float partial = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            nextEye = client.player.getEyePosition(partial);
            nextDirection = client.player.getViewVector(partial);
            if (detachedGrip != null && !ir && client.level.dimension().equals(ComplexDimension.KEY)) {
                nextDirection = nextDirection.scale(10).subtract(detachedGrip).normalize();
                Vec3 lens = nextEye.add(detachedGrip).add(nextDirection.scale((8 - .65) / 16 * .55));
                nextEye = constrainLens(nextEye, lens);
            }
        }
        if (nextEye != null && !ir && client.level.dimension().equals(ComplexDimension.KEY)
                && camera.getEntity() == client.player && !camera.isDetached()) {
            var slots = dev.waterbucket.liminal.client.equipment.PhysicalClient.slots(client.player.getId());
            boolean left = slots == null ? client.player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT
                    : slots[1] == dev.waterbucket.liminal.survival.PhysicalKit.FLASHLIGHT;
            var center = haveGrip ? grip : new Vector3f(left ? -.337f : .337f, -.277f, -.79f);
            var axis = aim(center);
            var lens = new Vector3f(center).fma(LENS_OFFSET, axis).rotate(camera.rotation());
            axis.rotate(camera.rotation());
            nextDirection = new Vec3(axis.x, axis.y, axis.z);
            nextEye = constrainLens(nextEye, nextEye.add(lens.x, lens.y, lens.z));
        }
        detachedGrip = null;
        haveGrip = false;
        float nextPower = .36f + .64f * Math.clamp(charge / 20f, 0, 1);
        // A millimetre of idle breathing otherwise invalidates every shadow ray every frame.
        // Compare against the last rebuild, so a slow pan cannot accumulate unbounded drift.
        boolean reset = rayLevel != client.level || worldRevision != rayWorldRevision
                || nextEye != null && (rayOrigin == null || nextEye.distanceToSqr(rayOrigin) > .004 * .004
                    || ir != rayInfrared);
        if (reset) {
            rayLevel = client.level;
            rayOrigin = nextEye;
            rayInfrared = ir;
            rayWorldRevision = worldRevision;
        }
        shadows.begin(reset);
        detailedShadows.begin(reset);
        if (reset || !java.util.Objects.equals(eye, nextEye)
                || !java.util.Objects.equals(direction, nextDirection) || nextPower != power || ir != infrared) {
            beamRevision++;
        }
        eye = nextEye;
        direction = nextDirection;
        power = nextPower;
        infrared = ir;
    }

    public static void clear() {
        detachedGrip = null;
        haveGrip = false;
        if (rayLevel == null) return;
        rayLevel = null;
        rayOrigin = null;
        modelBoxes.clear();
        eye = null;
        direction = null;
        shadows.begin(true);
        detailedShadows.begin(true);
        beamRevision++;
    }

    public static boolean raysLimited() { return shadows.limited || detailedShadows.limited; }

    public static long beamRevision() { return beamRevision; }
    public static long worldRevision() { return worldRevision; }

    public static void blockChanged(ClientLevel level, BlockPos pos) {
        if (rayLevel == level && (rayOrigin == null
                || pos.distToCenterSqr(rayOrigin.x, rayOrigin.y, rayOrigin.z) <= 40 * 40)) worldRevision++;
    }

    public static void chunkChanged(ClientLevel level, ChunkPos pos) {
        if (rayLevel == level && (rayOrigin == null
                || Math.abs(pos.getMiddleBlockX() - rayOrigin.x) <= 48
                && Math.abs(pos.getMiddleBlockZ() - rayOrigin.z) <= 48)) worldRevision++;
    }

    public static boolean active() { return eye != null; }
    public static Vec3 eye() { return eye; }

    public static boolean physicalBeam() {
        return active() && !infrared && client.level != null
                && client.level.dimension().equals(ComplexDimension.KEY) && Atmosphere.status().beam();
    }

    public static boolean visibleBeam() {
        return active() && !infrared;
    }

    public static boolean inBeam(double x, double y, double z, double radius) {
        if (!active()) return false;
        double lengthSquared = x * x + y * y + z * z;
        double range = (infrared ? 13 : FlashlightOptics.RANGE) + radius;
        if (lengthSquared > range * range) return false;
        double along = x * direction.x + y * direction.y + z * direction.z;
        if (along + radius < 0) return false;
        // A sphere intersects the cone if its radius reaches the nearest cone side.
        double limit = radius + along * (infrared ? INFRARED_SIN : BEAM_SIN);
        double cosSquared = infrared ? INFRARED_COS_SQUARED : BEAM_COS_SQUARED;
        return limit >= 0 && limit * limit + 1e-5 >= (lengthSquared - along * along) * cosSquared;
    }

    public static double surface(Vec3 target) {
        double energy = surfaceEnergy(target);
        return energy > 0 ? energy * shadows.visibility(target) : 0;
    }

    public static double detailedSurface(Vec3 target) {
        double energy = surfaceEnergy(target);
        return energy > 0 ? energy * detailedShadows.visibility(target) : 0;
    }

    public static double surfaceEnergy(Vec3 target) {
        double energy = intensity(target);
        double edge = Math.clamp((energy - .006) / .012, 0, 1);
        return energy * edge * edge * (3 - 2 * edge);
    }

    static float meshVisibility(Vec3 center, Vec3 normal) {
        // Snap in the receiving plane, then bias outward. Rounding the biased point in
        // world coordinates can move it behind a thin chair or tabletop proxy.
        var grid = new Vec3(Math.rint(center.x * 16) / 16,
                Math.rint(center.y * 16) / 16, Math.rint(center.z * 16) / 16);
        double plane = Math.fma(center.x - grid.x, normal.x,
                Math.fma(center.y - grid.y, normal.y, (center.z - grid.z) * normal.z));
        Vec3 probe = grid.add(normal.scale(plane + .024));
        // Canonicalize roundoff so coplanar triangles can reuse the same ray.
        return detailedShadows.visibility(new Vec3(Math.rint(probe.x * 4096) / 4096,
                Math.rint(probe.y * 4096) / 4096, Math.rint(probe.z * 4096) / 4096));
    }

    public static float detailedVisibility(Vec3 target) {
        return detailedShadows.visibility(target);
    }

    /** The occlusion ray depends on its endpoints and block states, independent of aim and charge. */
    private static final class RayCache {
        private final int perFrameLimit;
        private final Object2FloatOpenHashMap<Vec3> values = new Object2FloatOpenHashMap<>();
        private int traced;
        private boolean limited;

        RayCache(int perFrameLimit) {
            this.perFrameLimit = perFrameLimit;
            values.defaultReturnValue(Float.NaN);
        }

        void begin(boolean reset) {
            traced = 0;
            limited = false;
            if (reset || values.size() > perFrameLimit * 4) values.clear();
        }

        float visibility(Vec3 target) {
            float cached = values.getFloat(target);
            if (!Float.isNaN(cached)) return cached;
            if (traced >= perFrameLimit) {
                limited = true;
                return 0;
            }
            traced++;
            Vec3 end = target.lerp(eye, Math.min(.12, .018 / eye.distanceTo(target)));
            float result = transmission(eye, end, !infrared);
            values.put(target, result);
            return result;
        }
    }

    public static double sample(Vec3 target) {
        double energy = intensity(target);
        return energy > 0 ? energy * transmission(eye, target, false) : 0;
    }

    public static int surfaceRays() { return shadows.traced + detailedShadows.traced; }

    private static double intensity(Vec3 target) {
        if (eye == null || client.level == null || client.player == null) return 0;
        double x = target.x - eye.x, y = target.y - eye.y, z = target.z - eye.z;
        double distance = Math.sqrt(x * x + y * y + z * z);
        return FlashlightOptics.energy(distance, (x * direction.x + y * direction.y + z * direction.z) / distance,
                power, infrared);
    }

    private static float transmission(Vec3 start, Vec3 target, boolean modelShapes) {
        Vec3 ray = target.subtract(start).normalize();
        float light = 1;
        for (int pane = 0; pane <= 2; pane++) {
            ClipContext clip = modelShapes ? new ModelClip(start, target)
                    : new ClipContext(start, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, client.player);
            var hit = modelShapes ? BlockGetter.traverseBlocks(start, target, clip,
                    FlashlightLight::clipSurfaceBlock, ignored -> null) : client.level.clip(clip);
            if (hit == null || hit.getType() == HitResult.Type.MISS) return light;
            var pos = hit.getBlockPos();
            var state = client.level.getBlockState(pos);
            if (pane == 2 || !(state.getSoundType() == SoundType.GLASS
                    || LiminalBlocks.isGlassPartition(state))) return 0;
            light *= .72f;
            Vec3 impact = hit.getLocation();
            double exit = Math.min(exitCell(impact.x, ray.x, pos.getX()),
                    Math.min(exitCell(impact.y, ray.y, pos.getY()), exitCell(impact.z, ray.z, pos.getZ())));
            if (impact.distanceTo(target) <= exit + .001) return light;
            start = impact.add(ray.scale(exit + .001));
        }
        return 0;
    }

    private static BlockHitResult clipSurfaceBlock(ClipContext clip, BlockPos pos) {
        var level = client.level;
        var state = level.getBlockState(pos);
        VoxelShape shape = clip.getBlockShape(state, level, pos);
        if (shape.isEmpty()) return null;
        Vec3 from = clip.getFrom(), to = clip.getTo();
        if (!LiminalBlocks.hasDetailedModel(state)
                && !(state.getBlock() instanceof dev.waterbucket.liminal.foundation.FurnitureCellBlock)) {
            return shape.clip(from, to, pos);
        }
        // VoxelShape.clip decomposes the same rotated furniture outline into boxes for each ray.
        // Keep the vanilla inside test and bounding-box clip, with the decomposition shared.
        Vec3 delta = to.subtract(from);
        if (delta.lengthSqr() < 1e-7) return null;
        if (modelBoxes.size() >= 512) modelBoxes.clear();
        var boxes = modelBoxes.computeIfAbsent(shape, VoxelShape::toAabbs);
        double x = from.x + delta.x * .001, y = from.y + delta.y * .001, z = from.z + delta.z * .001;
        for (var box : boxes) {
            if (box.contains(x - pos.getX(), y - pos.getY(), z - pos.getZ())) {
                return new BlockHitResult(new Vec3(x, y, z),
                        Direction.getApproximateNearest(delta.x, delta.y, delta.z).getOpposite(), pos, true);
            }
        }
        return AABB.clip(boxes, from, to, pos);
    }

    private static final class ModelClip extends ClipContext {
        ModelClip(Vec3 start, Vec3 target) {
            super(start, target, Block.COLLIDER, Fluid.NONE, client.player);
        }

        @Override
        public VoxelShape getBlockShape(BlockState state, BlockGetter level, BlockPos pos) {
            if (state.getBlock() instanceof dev.waterbucket.liminal.foundation.FurnitureBlock furniture) {
                return furniture.opticalShape(state);
            }
            if (state.getBlock() instanceof dev.waterbucket.liminal.foundation.FurnitureCellBlock furniture) {
                return furniture.opticalShape(level, pos);
            }
            return LiminalBlocks.hasDetailedModel(state) ? state.getShape(level, pos) : super.getBlockShape(state, level, pos);
        }
    }

    private static double exitCell(double position, double direction, int cell) {
        if (Math.abs(direction) < 1e-8) return Double.POSITIVE_INFINITY;
        return Math.max(0, ((direction > 0 ? cell + 1 : cell) - position) / direction);
    }
}
