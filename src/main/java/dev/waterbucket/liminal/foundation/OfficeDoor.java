package dev.waterbucket.liminal.foundation;

import dev.waterbucket.liminal.generation.MeridianArchitecture;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Server-owned Meridian door poses. The cell payload carries the pose and pending motion together. */
public final class OfficeDoor {
    private static final int STEPS = 12;
    private static final int FIRST_LEAF = 3;
    private static final int LEAF_STRIPS = 24;
    private static final double HINGE_X = .0825;
    private static final double HINGE_Z = .142;
    private static final double ANGLE_PER_STEP = Math.toRadians(78.0 / STEPS);
    // Match the movement solver's tolerance at faces already in contact.
    private static final double EPSILON = 1e-7;
    private static final String LOCKED = "swing_locked";
    private static final String SWING_PREFIX = MeridianArchitecture.SOLID_DOOR + "_swing_";
    private static final String DESTINATION = "swing_destination";

    private OfficeDoor() {}

    public static boolean intermediate(FurnitureInstance door) {
        return door.model().asset().id().startsWith(SWING_PREFIX);
    }

    private static int step(FurnitureInstance door) {
        if (SharedFurniture.isOpenOfficeDoor(door)) return STEPS;
        if (!intermediate(door)) return 0;
        return Integer.parseInt(door.model().asset().id().substring(SWING_PREFIX.length()));
    }

    public static boolean moving(FurnitureInstance door) {
        return door.components().contains(DESTINATION);
    }

    public static boolean opening(FurnitureInstance door) {
        return door.components().getIntOr(DESTINATION, -1) == STEPS;
    }

    private static final String LAST = "swing_tick";
    private static final String RESUME = "swing_resume";

    public static boolean locked(FurnitureInstance door) {
        return door.components().getBooleanOr(LOCKED, false);
    }

    /** Locks secure a fully seated leaf. Existing doors default to unlocked. */
    public static boolean setLocked(ServerLevel level, FurnitureInstance door, boolean locked) {
        if (!SharedFurniture.isOperableOfficeDoor(door) || step(door) != 0 || moving(door)
                || !indexed(level, door)) return false;
        if (locked(door) == locked) return true;
        var state = door.components();
        if (locked) state.putBoolean(LOCKED, true);
        else state.remove(LOCKED);
        SharedFurniture.setComponents(level, door.anchor(), door.id(), state);
        return true;
    }

    // Competing inputs in the same server tick must not undo one another.
    public static boolean begin(ServerLevel level, FurnitureInstance door) {
        if (!SharedFurniture.isOperableOfficeDoor(door) || locked(door) || busy(level, door)) return false;
        int end = moving(door) ? STEPS - door.components().getIntOr(DESTINATION, 0)
                : door.components().getIntOr(RESUME, step(door) == STEPS ? 0 : STEPS);
        return advance(level, door, end);
    }

    /** A creature working the latch always requests clearance, even if a leaf is ajar. */
    public static boolean requestOpen(ServerLevel level, FurnitureInstance door) {
        return SharedFurniture.isOperableOfficeDoor(door) && !locked(door) && !busy(level, door)
                && !opening(door) && advance(level, door, STEPS);
    }

    private static boolean busy(ServerLevel level, FurnitureInstance door) {
        return door.components().getLongOr(LAST, -1) == level.getGameTime();
    }

    private record Pressure(FurnitureInstance door, double torque) {}

    /** Sample every player against the same world snapshot, then commit at most one step per door. */
    public static void push(List<ServerPlayer> players) {
        var pressures = new HashMap<ServerLevel, HashMap<UUID, Pressure>>();
        for (var player : players) {
            var contact = contact(player);
            if (contact == null) continue;
            pressures.computeIfAbsent(player.serverLevel(), level -> new HashMap<>())
                    .merge(contact.door().id(), contact,
                            (a, b) -> new Pressure(a.door(), a.torque() + b.torque()));
        }
        for (var entry : pressures.entrySet()) {
            var level = entry.getKey();
            // Use a stable order even when two adjacent leaves share swept space.
            for (var pressure : entry.getValue().values().stream()
                    .sorted(Comparator.comparing(p -> p.door().id())).toList()) {
                var door = pressure.door();
                int current = step(door);
                if (Math.abs(pressure.torque()) < EPSILON) continue;
                int next = current + (pressure.torque() > 0 ? 1 : -1);
                if (next < 0 || next > STEPS) continue;
                boolean impact = current == 0;
                if (advance(level, door, impact ? STEPS : next) && impact) {
                    dev.waterbucket.liminal.server.LiminalServer.doorImpact(level, door.anchor());
                }
            }
        }
    }

    private static Pressure contact(ServerPlayer player) {
        var input = player.getLastClientInput();
        int forward = (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0);
        int left = (input.left() ? 1 : 0) - (input.right() ? 1 : 0);
        if ((forward == 0 && left == 0) || !player.isAlive() || player.isSpectator()
                || player.isPassenger() || player.getAbilities().flying) return null;

        // The client predicts collision and may send zero translation while pressing
        // against a solid face. Reconstruct one tick of intended travel from server input.
        var level = player.serverLevel();
        double yaw = Math.toRadians(player.getYRot());
        double speed = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
        if (player.isShiftKeyDown()) speed *= player.getAttributeValue(Attributes.SNEAKING_SPEED);
        var travel = new Vec3(left * Math.cos(yaw) - forward * Math.sin(yaw), 0,
                forward * Math.cos(yaw) + left * Math.sin(yaw)).normalize().scale(speed);
        var box = player.getBoundingBox();
        var area = box.expandTowards(travel).inflate(EPSILON);
        boolean sprinting = forward > 0 && player.isSprinting();
        var doors = new HashSet<FurnitureInstance>();
        for (var pos : BlockPos.betweenClosed(area)) {
            for (var door : SharedFurniture.at(level, pos)) {
                if (SharedFurniture.isOperableOfficeDoor(door) && !moving(door)
                        && !busy(level, door) && !locked(door)
                        && (step(door) != 0 || sprinting)) doors.add(door);
            }
        }
        if (doors.isEmpty()) return null;

        var colliders = new ArrayList<VoxelShape>();
        level.getCollisions(player, area).forEach(colliders::add);
        var border = level.getWorldBorder();
        if (border.isInsideCloseToBorder(player, area)) colliders.add(border.getCollisionShape());
        var ordered = doors.stream().sorted(Comparator.comparing(FurnitureInstance::id)).toList();

        // Entity.move resolves the larger horizontal axis first (X wins ties).
        // Test the second axis from the clipped first-axis position: a wall may
        // stop lateral motion without preventing pressure against the leaf ahead.
        Axis first = Math.abs(travel.x) >= Math.abs(travel.z) ? Axis.X : Axis.Z;
        Axis second = first == Axis.X ? Axis.Z : Axis.X;
        double firstDelta = travel.get(first);
        double firstClipped = Shapes.collide(first, box, colliders, firstDelta);
        var initial = axisPressure(ordered, box, first, firstDelta, firstClipped);
        var shifted = box.move(Vec3.ZERO.with(first, firstClipped));
        double secondDelta = travel.get(second);
        var followup = axisPressure(ordered, shifted, second, secondDelta,
                Shapes.collide(second, shifted, colliders, secondDelta));
        if (initial == null) return followup;
        if (followup == null) return initial;
        if (initial.door().id().equals(followup.door().id())) {
            return new Pressure(initial.door(), initial.torque() + followup.torque());
        }
        return Math.abs(initial.torque()) >= Math.abs(followup.torque()) ? initial : followup;
    }

    private static Pressure axisPressure(List<FurnitureInstance> doors, AABB player, Axis axis,
                                         double intended, double clipped) {
        double force = intended - clipped;
        if (Math.abs(force) <= EPSILON) return null;
        double distance = Math.abs(clipped);
        Pressure result = null;
        for (var door : doors) {
            var parts = collision(door);
            for (int i = 0; i < FIRST_LEAF; i++) {
                // The stationary jamb takes the load when both parts share a contact.
                if (gap(player, door.transform(parts[i]), axis, intended) <= distance + EPSILON) return null;
            }
            var hinge = door.transform(HINGE_X, 0, HINGE_Z);
            var scale = door.scale();
            for (int i = FIRST_LEAF; i < parts.length; i++) {
                var leaf = door.transform(parts[i]);
                if (Math.abs(gap(player, leaf, axis, intended) - distance) > EPSILON) continue;
                var radius = leaf.getCenter().subtract(hinge);
                // Project the blocked movement onto the tangent of the hinge motion.
                double torque = axis == Axis.X ? -radius.z * force * scale.x / scale.z
                        : radius.x * force * scale.z / scale.x;
                if (step(door) == 0 && torque <= 0) continue;
                if (result == null || Math.abs(torque) > Math.abs(result.torque())) result = new Pressure(door, torque);
            }
        }
        return result;
    }

    private static double gap(AABB player, AABB solid, Axis axis, double direction) {
        Axis across = axis == Axis.X ? Axis.Z : Axis.X;
        if (player.maxY <= solid.minY + EPSILON || player.minY >= solid.maxY - EPSILON
                || player.max(across) <= solid.min(across) + EPSILON
                || player.min(across) >= solid.max(across) - EPSILON) return Double.POSITIVE_INFINITY;
        double gap = direction > 0 ? solid.min(axis) - player.max(axis) : player.min(axis) - solid.max(axis);
        return gap < -EPSILON ? Double.POSITIVE_INFINITY : Math.max(0, gap);
    }

    static void tick(ServerLevel level, BlockPos pos) {
        for (var door : SharedFurniture.at(level, pos)) {
            if (!door.anchor().equals(pos) || !SharedFurniture.isOperableOfficeDoor(door) || !moving(door)) continue;
            int end = door.components().getIntOr(DESTINATION, 0);
            if (SharedFurniture.cells(door).stream().anyMatch(cell -> !level.hasChunkAt(cell))) {
                // A loaded hinge may tick before a neighbouring leaf cell finishes loading.
                level.scheduleTick(pos, level.getBlockState(pos).getBlock(), 10);
            } else if (busy(level, door)) {
                level.scheduleTick(pos, level.getBlockState(pos).getBlock(), 1);
            } else if (indexed(level, door) && !advance(level, door, end)) {
                var stopped = door.components();
                stopped.remove(DESTINATION);
                stopped.putInt(RESUME, end);
                SharedFurniture.setComponents(level, pos, door.id(), stopped);
            }
        }
    }

    private static boolean indexed(ServerLevel level, FurnitureInstance door) {
        for (var pos : SharedFurniture.cells(door)) {
            if (!level.hasChunkAt(pos) || !SharedFurniture.at(level, pos).contains(door)) return false;
        }
        return true;
    }

    public static FurnitureInstance closedPose(FurnitureInstance open) {
        var state = open.components();
        state.remove(DESTINATION);
        return new FurnitureInstance(open.id(), FoundationCatalog.get(MeridianArchitecture.SOLID_DOOR),
                new Vec3(open.position().x, open.position().y, closedZ(open, state.getDoubleOr("frame_z", 0))), open.turn(), state);
    }

    private static double closedZ(FurnitureInstance door, double center) {
        double depth = FoundationCatalog.get(MeridianArchitecture.SOLID_DOOR).asset().size()[2];
        return door.turn() == 0 ? center - .103 : center - depth + .103;
    }

    private static boolean advance(ServerLevel level, FurnitureInstance door, int end) {
        int current = step(door);
        int nextStep = current + Integer.compare(end, current);
        var model = FoundationCatalog.get(switch (nextStep) {
            case 0 -> MeridianArchitecture.SOLID_DOOR;
            case STEPS -> MeridianArchitecture.OPEN_DOOR;
            default -> SWING_PREFIX + nextStep;
        });
        if (model == null || current == nextStep || locked(door) || busy(level, door) || !indexed(level, door)) {
            return false;
        }

        var state = door.components();
        double center = state.getDoubleOr("frame_z", Double.NaN);
        if (!Double.isFinite(center)) return false;
        state.putLong(LAST, level.getGameTime());
        state.remove(RESUME);
        if (nextStep != end) state.putInt(DESTINATION, end);
        else {
            state.remove(DESTINATION);
            if (end > 0 && end < STEPS) state.putInt(RESUME, end > current ? STEPS : 0);
        }
        double depth = model.asset().size()[2];
        double z = door.turn() == 0 ? center - .103 : center - depth + .103;
        var next = new FurnitureInstance(door.id(), model,
                new Vec3(door.position().x, door.position().y, z), door.turn(), state);
        if (!clearSwing(level, door, next)) return false;

        SharedFurniture.replace(level, door, next);
        if (nextStep != end) {
            level.scheduleTick(next.anchor(), level.getBlockState(next.anchor()).getBlock(), 1);
        } else if (end == 0 || end == STEPS) {
            dev.waterbucket.liminal.server.LiminalServer.doorSettled(level, next, end == 0);
        }
        return true;
    }

    private static boolean clearSwing(ServerLevel level, FurnitureInstance door, FurnitureInstance next) {
        var neighbours = new HashSet<FurnitureInstance>();
        for (var pos : SharedFurniture.cells(next)) {
            if (!level.hasChunkAt(pos)) return false;
            if (level.isEmptyBlock(pos)) continue;
            if (!(level.getBlockEntity(pos) instanceof FurnitureCell cell)) return false;
            if (cell.members().size() >= FurnitureCell.MAX_MEMBERS && !cell.members().contains(door)) return false;
            for (var other : cell.members()) {
                if (!other.id().equals(door.id())) neighbours.add(other);
            }
        }

        var sweeps = new ArrayList<AABB>();
        int from = step(door);
        int to = step(next);
        for (int i = 0; i < LEAF_STRIPS; i++) {
            // Subdivide the swept strips so a nearby body at the edge of the arc
            // does not block an entire animation step's enclosing rectangle.
            for (int part = 0; part < 4; part++) {
                double a = (from + (to - from) * part / 4.0) * ANGLE_PER_STEP;
                double b = a + (to - from) * ANGLE_PER_STEP / 4;
                sweeps.add(next.transform(strip(i, Math.min(a, b), Math.max(a, b))));
            }
        }
        var bounds = sweeps.stream().reduce(AABB::minmax).orElseThrow();
        for (var entity : level.getEntities((Entity) null, bounds, e -> e.isAlive() && !e.isSpectator())) {
            if (intersects(sweeps, entity.getBoundingBox())) return false;
        }
        // A neighboring block can have a collision shape protruding into the arc.
        for (var pos : BlockPos.betweenClosed(bounds.inflate(1))) {
            if (!level.hasChunkAt(pos)) {
                if (bounds.intersects(new AABB(pos))) return false;
                continue;
            }
            if (level.getBlockEntity(pos) instanceof FurnitureCell cell) {
                for (var other : cell.members()) if (!other.id().equals(door.id())) neighbours.add(other);
            } else {
                for (var box : level.getBlockState(pos).getCollisionShape(level, pos).toAabbs()) {
                    if (intersects(sweeps, box.move(pos))) return false;
                }
            }
        }
        for (var other : neighbours) {
            for (var box : SharedFurniture.collision(other)) {
                if (intersects(sweeps, other.transform(box))) return false;
            }
        }
        return true;
    }

    private static boolean intersects(List<AABB> sweeps, AABB obstruction) {
        // Shared coplanar faces can differ by a few ulps after model and cell transforms.
        return sweeps.stream().anyMatch(sweep -> sweep.intersects(obstruction)
                && Math.min(sweep.maxX, obstruction.maxX) - Math.max(sweep.minX, obstruction.minX) > EPSILON
                && Math.min(sweep.maxZ, obstruction.maxZ) - Math.max(sweep.minZ, obstruction.minZ) > EPSILON);
    }

    private static final class Proxies {
        static final double[][][] POSES = build();

        private static double[][][] build() {
            var poses = new double[STEPS + 1][][];
            for (int step = 0; step <= STEPS; step++) {
                var boxes = new double[FIRST_LEAF + LEAF_STRIPS][];
                System.arraycopy(closedCollision(), 0, boxes, 0, FIRST_LEAF);
                for (int i = 0; i < LEAF_STRIPS; i++) {
                    boxes[FIRST_LEAF + i] = strip(i, step * ANGLE_PER_STEP, step * ANGLE_PER_STEP);
                }
                poses[step] = boxes;
            }
            return poses;
        }
    }

    static double[][] collision(FurnitureInstance door) {
        return Proxies.POSES[step(door)];
    }

    private static double[][] closedCollision() {
        return FoundationCatalog.get(MeridianArchitecture.SOLID_DOOR).asset().collision();
    }

    /** Bounds of one strip over an angular interval, including extrema between its endpoints. */
    private static double[] strip(int i, double a, double b) {
        var slab = closedCollision()[FIRST_LEAF];
        double width = (slab[3] - slab[0]) / LEAF_STRIPS;
        var result = new double[]{Double.POSITIVE_INFINITY, slab[1], Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY, slab[4], Double.NEGATIVE_INFINITY};
        for (double x : new double[]{slab[0] + i * width - HINGE_X, slab[0] + (i + 1) * width - HINGE_X}) {
            for (double z : new double[]{slab[2] - HINGE_Z, slab[5] - HINGE_Z}) {
                double phase = Math.atan2(z, x);
                double radius = Math.hypot(x, z);
                double lo = a + phase, hi = b + phase;
                double x0 = HINGE_X + radius * Math.cos(lo), x1 = HINGE_X + radius * Math.cos(hi);
                double z0 = HINGE_Z + radius * Math.sin(lo), z1 = HINGE_Z + radius * Math.sin(hi);
                result[0] = Math.min(result[0], Math.min(x0, x1));
                result[3] = Math.max(result[3], lo <= 0 && hi >= 0 ? HINGE_X + radius : Math.max(x0, x1));
                result[2] = Math.min(result[2], lo <= -Math.PI / 2 && hi >= -Math.PI / 2
                        ? HINGE_Z - radius : Math.min(z0, z1));
                result[5] = Math.max(result[5], Math.max(z0, z1));
            }
        }
        return result;
    }
}
