package dev.waterbucket.liminal.client.equipment;

import dev.waterbucket.liminal.network.KitMessage;
import dev.waterbucket.liminal.survival.EquipmentAction;
import dev.waterbucket.liminal.survival.PhysicalKit;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;

/** Renders predicted selection locally and authoritative action timelines on all tracking clients. */
public final class HandlingAnimation {
    private record Point(float x, float y, float z) {
        Point towards(Point end, float fraction) {
            float t = smooth(fraction);
            return new Point(Mth.lerp(t, x, end.x), Mth.lerp(t, y, end.y), Mth.lerp(t, z, end.z));
        }
    }

    private record Selection(int entity, int source, int item, HumanoidArm arm, double start) {}
    private record Motion(EquipmentAction timeline, int item, HumanoidArm arm, double start,
                          Point selectedGrip) {}
    private record Recovery(Pose pose, double start, boolean returnItem) {}

    public record Pose(HumanoidArm arm, Point target, float strength, int item, int concealedSlot,
                       float supportGap, Point receivingTarget, float receivingStrength, boolean received) {
        private Pose(HumanoidArm arm, Point target, float strength, int item, int concealedSlot) {
            this(arm, target, strength, item, concealedSlot,
                    item == PhysicalKit.PACK ? 4 : item == PhysicalKit.CAMERA ? 2.4f : 0,
                    null, 0, false);
        }

        public void apply(ModelPart part) {
            aim(part, target, strength);
        }

        public HumanoidArm itemArm() {
            return received ? arm.getOpposite() : arm;
        }

        public boolean usesReceivingHand() {
            return receivingTarget != null;
        }

        public void receiveWith(ModelPart part) {
            aim(part, receivingTarget, receivingStrength);
        }

        public boolean supportsWithOtherHand() {
            return supportGap > 0;
        }

        public void support(ModelPart part) {
            var grip = new Point(target.x - side(arm) * supportGap, target.y + 1.1f, target.z + .4f);
            aim(part, grip, strength * .8f);
        }

        private static void aim(ModelPart part, Point target, float weight) {
            float x = target.x - part.x;
            float y = target.y - part.y;
            float z = target.z - part.z;
            // ModelPart composes Z, Y, then X. The resting arm points along local +Y.
            part.xRot = Mth.rotLerpRad(weight, part.xRot, (float) Math.atan2(z, Math.hypot(x, y)));
            part.yRot = Mth.rotLerpRad(weight, part.yRot, 0);
            part.zRot = Mth.rotLerpRad(weight, part.zRot, -(float) Math.atan2(x, y));
        }

        Pose release(float weight) {
            return new Pose(arm, target, strength * weight, -1, -1, supportGap,
                    receivingTarget, receivingStrength * weight, false);
        }
    }

    private static final float SELECT_TICKS = 5;
    private static final float RECOVER_TICKS = 4;
    private static final Map<Integer, Motion> motions = new HashMap<>();
    private static final Map<Integer, Recovery> returns = new HashMap<>();
    private static Selection selection;

    private HandlingAnimation() {}

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(KitMessage.Handling.TYPE, (message, context) -> receive(message));
    }

    static void forget(int entity) {
        motions.remove(entity);
        returns.remove(entity);
        if (selection != null && selection.entity == entity) selection = null;
    }

    static void reset() {
        motions.clear();
        returns.clear();
        selection = null;
    }

    public static void select(int source, int itemType) {
        var player = Minecraft.getInstance().player;
        if (player == null || source < 0 || source >= PhysicalKit.SIZE
                || itemType < 0 || itemType > PhysicalKit.RADIO) return;
        int id = player.getId();
        selection = new Selection(id, source, itemType, arm(id, source, -1), now());
    }

    public static void clearSelection() {
        if (selection == null) return;
        double time = now();
        returns.put(selection.entity, new Recovery(selectionPose(selection, time), time, true));
        selection = null;
    }

    /** True only after the server approves a transfer. The cursor preview never triggers this. */
    public static boolean active(int entity) {
        var motion = motions.get(entity);
        return motion != null && now() < motion.start + motion.timeline.duration() + RECOVER_TICKS;
    }

    static void finish(int entity) {
        var motion = motions.remove(entity);
        if (motion == null) return;
        double time = now();
        returns.put(entity, new Recovery(transferPose(motion, time), time, false));
    }

    private static void receive(KitMessage.Handling message) {
        int entity = message.entity();
        if (message.duration() == 0) {
            finish(entity);
            return;
        }
        double time = now();
        if (message.itemType() < 0 || message.itemType() > PhysicalKit.RADIO
                || message.from() < -1 || message.from() >= PhysicalKit.SIZE
                || message.to() < -1 || message.to() >= PhysicalKit.SIZE) return;
        var previous = returns.remove(entity);
        Pose selectedPose = null;
        if (selection != null && selection.entity == entity && selection.source == message.from()) {
            selectedPose = selectionPose(selection, time);
        } else if (previous != null && time - previous.start < RECOVER_TICKS) {
            selectedPose = recoveryPose(previous, time);
        }
        boolean continued = selectedPose != null && message.from() >= 0
                && selectedPose.concealedSlot == message.from() && selectedPose.item == message.itemType();
        var arm = continued ? selectedPose.arm : arm(entity, message.from(), message.to());
        if (selection != null && selection.entity == entity) selection = null;
        motions.put(entity, new Motion(new EquipmentAction(message.from(), message.to(), 0, message.duration()),
                message.itemType(), arm, time - Math.min(message.elapsed(), message.duration()),
                continued ? selectedPose.target : null));
    }

    public static Pose pose(int entity) {
        var motion = motions.get(entity);
        var local = selection;
        var recovery = returns.get(entity);
        if (motion == null && recovery == null && (local == null || local.entity != entity)) return null;
        double time = now();
        if (motion != null) {
            if (time < motion.start + motion.timeline.duration() + RECOVER_TICKS) return transferPose(motion, time);
            motions.remove(entity);
        }
        if (local != null && local.entity == entity) return selectionPose(local, time);
        if (recovery == null) return null;
        float age = (float) (time - recovery.start);
        if (age < RECOVER_TICKS) return recoveryPose(recovery, time);
        returns.remove(entity);
        return null;
    }

    private static Pose recoveryPose(Recovery recovery, double time) {
        var pose = recovery.pose;
        float t = (float) Math.clamp((time - recovery.start) / RECOVER_TICKS, 0, 1);
        if (!recovery.returnItem || pose.item < 0 || pose.concealedSlot < 0) {
            return pose.release(1 - smooth(t));
        }
        var mount = anchor(pose.concealedSlot, pose.arm, pose.item);
        final float release = .7f;
        if (t >= release) {
            return new Pose(pose.arm, mount, pose.strength, -1, -1, pose.supportGap, null, 0, false)
                    .release(1 - smooth((t - release) / (1 - release)));
        }
        var target = retrieve(mount, pose.target, 1 - t / release, pose.arm, pose.concealedSlot);
        return new Pose(pose.arm, target, pose.strength, pose.item, pose.concealedSlot);
    }

    private static Pose selectionPose(Selection value, double time) {
        float t = (float) Math.clamp((time - value.start) / SELECT_TICKS, 0, 1);
        var ready = ready(value.arm, value.item);
        var anchor = anchor(value.source, value.arm, value.item);
        boolean lifted = t >= .55f;
        var target = lifted ? retrieve(anchor, ready, (t - .55f) / .45f, value.arm, value.source) : anchor;
        return new Pose(value.arm, target, lifted ? 1 : smooth(t / .55f),
                lifted ? value.item : -1, lifted ? value.source : -1);
    }

    private static Pose transferPose(Motion value, double time) {
        var action = value.timeline;
        float t = action.progress(time - value.start);
        var from = anchor(action.source(), value.arm, value.item);
        var to = anchor(action.destination(), value.arm, value.item);
        var ready = ready(value.arm, value.item);
        float grasp = action.source() >= PhysicalKit.CARGO ? .4f : .32f;
        float strength = smooth(t / .24f);
        boolean lifted = t >= grasp;
        if (action.destination() >= PhysicalKit.RIGHT && action.destination() <= PhysicalKit.LEFT
                && hand(action.destination()) != value.arm) {
            return handoff(value, t, from, to, strength, grasp);
        }
        var target = from;
        if (value.selectedGrip != null) {
            target = retrieve(to, value.selectedGrip, 1 - (t - .1f) / .9f, value.arm, action.destination());
            strength = 1;
            lifted = true;
        } else if (lifted) {
            target = t < .55f ? retrieve(from, ready, (t - grasp) / (.55f - grasp), value.arm, action.source())
                    : retrieve(to, ready, 1 - (t - .55f) / .45f, value.arm, action.destination());
        } else if (action.source() >= PhysicalKit.CARGO) {
            // A brief inward/outward wrist motion reads as rummaging from the side of the pack.
            target = from.towards(new Point(from.x, from.y - .7f, from.z + 1.4f),
                    (float) Math.sin(Math.PI * Math.clamp((t - .2f) / .2f, 0, 1)));
        }
        // The nearby ground proxy is still visible and authoritative until the pickup commits.
        boolean held = action.source() >= 0 && lifted;
        return new Pose(value.arm, target, strength, held ? value.item : -1, held ? action.source() : -1);
    }

    private static Pose handoff(Motion motion, float t, Point from, Point to, float strength, float grasp) {
        // Both arms meet in front of the torso. The render attachment changes hands at contact,
        // while the authoritative inventory remains at the source until RELEASE.
        final float contact = .68f;
        final float catchStart = .38f;
        var center = ready(motion.arm, motion.item);
        var exchange = new Point(0, center.y, Math.min(center.z, -7));
        boolean lifted = motion.selectedGrip != null || t >= grasp;
        var target = from;
        if (motion.selectedGrip != null) {
            target = motion.selectedGrip.towards(exchange, t / contact);
            strength = 1;
        } else if (lifted) {
            target = retrieve(from, exchange, (t - grasp) / (contact - grasp), motion.arm,
                    motion.timeline.source());
        }
        boolean received = t >= contact;
        var receiving = received ? exchange.towards(to, (t - contact) / (1 - contact)) : exchange;
        if (received) strength *= 1 - smooth((t - contact) / (1 - contact));
        return new Pose(motion.arm, target, strength, lifted ? motion.item : -1,
                lifted ? motion.timeline.source() : -1, 0, receiving,
                smooth((t - catchStart) / (contact - catchStart)), received);
    }

    private static Point retrieve(Point anchor, Point ready, float progress, HumanoidArm arm, int slot) {
        if (slot < PhysicalKit.BACK) return anchor.towards(ready, progress);
        // Pass around the ribs on the way to and from the rear pack.
        var outside = new Point(side(arm) * 8.4f, 8.3f, .8f);
        return progress < .5f ? anchor.towards(outside, progress * 2)
                : outside.towards(ready, progress * 2 - 1);
    }

    private static Point ready(HumanoidArm arm, int item) {
        float side = side(arm);
        return switch (item) {
            case PhysicalKit.FLASHLIGHT -> new Point(side * 5.8f, 9, -7.2f);
            case PhysicalKit.CAMERA -> new Point(side * 3.4f, 5.6f, -8.4f);
            case PhysicalKit.DRESSING -> new Point(side * 2.9f, 9.6f, -6.4f);
            case PhysicalKit.CELL -> new Point(side * 4.8f, 8.4f, -5.9f);
            case PhysicalKit.PACK -> new Point(side * 7.9f, 9.7f, -5);
            default -> throw new IllegalArgumentException("Unknown physical equipment type");
        };
    }

    private static Point anchor(int slot, HumanoidArm arm, int item) {
        float side = side(arm);
        return switch (slot) {
            case PhysicalKit.RIGHT -> new Point(-5.6f, 11.7f, -1.3f);
            case PhysicalKit.LEFT -> new Point(5.6f, 11.7f, -1.3f);
            case PhysicalKit.LEFT_BELT -> new Point(2.6f, 10.8f, -3.9f);
            case PhysicalKit.RIGHT_BELT -> new Point(-2.6f, 10.8f, -3.9f);
            case PhysicalKit.SHOULDER -> new Point(2.8f, 4.6f, item == PhysicalKit.CAMERA ? -4.6f : -3.9f);
            case PhysicalKit.BACK -> new Point(side * 2.5f, 6.4f, 5.8f);
            case -1 -> new Point(side * 6, 14, -1.6f);
            default -> new Point(side * (4.2f + (slot - PhysicalKit.CARGO) % 2),
                    7.3f + (slot - PhysicalKit.CARGO) / 2 * 1.2f, 5.1f);
        };
    }

    private static float side(HumanoidArm arm) {
        return arm == HumanoidArm.LEFT ? 1 : -1;
    }

    private static HumanoidArm arm(int entity, int from, int to) {
        if (from == PhysicalKit.RIGHT || from == PhysicalKit.LEFT) return hand(from);
        if (to == PhysicalKit.RIGHT || to == PhysicalKit.LEFT) return hand(to);
        var slots = PhysicalClient.slots(entity);
        if (slots != null && (slots[0] < 0) != (slots[1] < 0)) return hand(slots[0] < 0 ? 0 : 1);
        return from == PhysicalKit.RIGHT_BELT || from == PhysicalKit.BACK || from == -1
                ? HumanoidArm.RIGHT : HumanoidArm.LEFT;
    }

    private static HumanoidArm hand(int slot) {
        return slot == PhysicalKit.LEFT ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
    }

    private static float smooth(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double now() {
        var client = Minecraft.getInstance();
        return client.level == null ? 0 : client.level.getGameTime()
                + client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
    }
}
