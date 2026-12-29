package dev.waterbucket.liminal.server;

import dev.waterbucket.liminal.audio.ExpeditionAcoustics;
import dev.waterbucket.liminal.audio.NoiseHistory;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.foundation.FurnitureInstance;
import dev.waterbucket.liminal.foundation.OfficeDoor;
import dev.waterbucket.liminal.foundation.SharedFurniture;
import dev.waterbucket.liminal.generation.FloorPlan;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class Stalker extends PathfinderMob {
    static final boolean SEEK_COVER = Boolean.parseBoolean(
            System.getProperty("waterbucket_liminal.stalker_seek_cover", "true"));
    private static final int INJURY_TICKS = 20 * 300;
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "stalker");
    public static final EntityType<Stalker> TYPE = EntityType.Builder.of(Stalker::new, MobCategory.MISC)
            .sized(.55f, 2.45f).noSave().noSummon().clientTrackingRange(8)
            .build(ResourceKey.create(Registries.ENTITY_TYPE, ID));

    private static final int BRIGHT = 11;
    private AABB sanctuary;
    private List<AABB> shelter = List.of();
    private Vec3 memory;
    private final StalkerAwareness awareness = new StalkerAwareness();
    private long lastNoise = Long.MIN_VALUE;
    private int seconds;
    private int lastSeenId = -1;
    private int unseen;
    private boolean searching;
    private DoorCrossing crossing;
    private Vec3 lastApproach;
    private int blockedSamples;
    private int lastVisual;

    // Grid navigation cannot represent a passage centred on a block boundary.
    // Steer through the actual opening for the last few metres, retaining normal
    // entity collisions, gravity, and the freight threshold in move().
    private boolean approach(Vec3 target, double speed) {
        if (lastApproach != null && position().distanceToSqr(lastApproach) < .09) blockedSamples++;
        else blockedSamples = 0;
        lastApproach = position();
        var door = crossing == null ? null : doorAtCrossing();
        boolean opening = door != null && OfficeDoor.opening(door);
        if (!opening && blockedSamples >= (crossing == null ? 2 : 3)) {
            blockedSamples = 0;
            crossing = null;
            getNavigation().stop();
            wander(4);
            return true;
        }
        if (crossing != null) {
            if (!crossing.stillNeeded(getZ(), target.z)) crossing = null;
            else crossing = DoorCrossing.toward(crossing.x(), crossing.frameZ(), target.z, speed);
        }
        if (crossing == null && Math.abs(target.z - getZ()) > .5) crossing = findCrossing(target, speed);
        if (crossing == null) return getNavigation().moveTo(target.x, getY(), target.z, speed);
        getNavigation().stop();
        if (!steerThroughDoor()) {
            crossing = null;
            return getNavigation().moveTo(target.x, getY(), target.z, speed);
        }
        return true;
    }

    private DoorCrossing findCrossing(Vec3 target, double speed) {
        var feet = blockPosition().above();
        double bestDistance = Double.POSITIVE_INFINITY;
        DoorCrossing best = null;
        for (var pos : BlockPos.betweenClosed(feet.offset(-2, 0, -2), feet.offset(2, 0, 2))) {
            for (var door : SharedFurniture.at(level(), pos)) {
                if (!SharedFurniture.isOperableOfficeDoor(door) || OfficeDoor.locked(door)) continue;
                double z = door.components().getDoubleOr("frame_z", Double.NaN);
                if (!Double.isFinite(z) || (target.z - z) * (getZ() - z) > 0) continue;
                double x = Math.rint(door.renderBounds().getCenter().x);
                double distance = Math.hypot(x - getX(), z - getZ());
                if (Math.abs(getX() - x) > 1.8 || distance >= bestDistance) continue;
                var route = DoorCrossing.toward(x, z, target.z, speed);
                if (!route.stillNeeded(getZ(), target.z)) continue;
                best = route;
                bestDistance = distance;
            }
        }
        return best;
    }

    private FurnitureInstance doorAtCrossing() {
        var cell = BlockPos.containing(crossing.x(), getY() + 1, crossing.frameZ());
        for (var door : SharedFurniture.at(level(), cell)) {
            if (SharedFurniture.isOperableOfficeDoor(door)
                    && Math.abs(door.components().getDoubleOr("frame_z", Double.NaN) - crossing.frameZ()) < .01) {
                return door;
            }
        }
        return null;
    }

    private boolean steerThroughDoor() {
        var door = doorAtCrossing();
        if (door == null || OfficeDoor.locked(door)) return false;
        if (SharedFurniture.isOpenOfficeDoor(door) && !OfficeDoor.moving(door)) {
            getMoveControl().setWantedPosition(crossing.x(), getY(), crossing.steerZ(getX(), getZ()), crossing.speed());
        } else {
            double waitZ = crossing.waitingZ(getZ());
            getMoveControl().setWantedPosition(crossing.x(), getY(), waitZ, .65);
            // Retry while waiting so a temporary obstruction or another user's action
            // does not strand the resident until the next observation.
            if (distanceToSqr(crossing.x(), getY(), waitZ) < .25
                    && OfficeDoor.requestOpen((ServerLevel) level(), door)) {
                LiminalServer.machinery((ServerLevel) level(), door.anchor(), SoundEvents.WOODEN_DOOR_OPEN,
                        NoiseHistory.Category.DOOR, .55f, .83f);
            }
        }
        return true;
    }

    private void endApproach() {
        crossing = null;
        lastApproach = null;
        blockedSamples = 0;
    }

    @Override
    public void tick() {
        if (crossing != null && !level().isClientSide) {
            if (crossing.cleared(getZ()) || !steerThroughDoor()) crossing = null;
        }
        super.tick();
    }

    private Stalker(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    public static void register() {
        Registry.register(BuiltInRegistries.ENTITY_TYPE, ID, TYPE);
        FabricDefaultAttributeRegistry.register(TYPE, createMobAttributes()
                .add(Attributes.MAX_HEALTH, 30).add(Attributes.MOVEMENT_SPEED, .29)
                .add(Attributes.FOLLOW_RANGE, 28));
    }

    void guardThreshold(AABB cabin) {
        sanctuary = cabin;
    }

    static boolean serviceSpace(FloorPlan.Room room) {
        return switch (room.template()) {
            case SERVER_ROOM, ELECTRICAL, STORAGE, SERVICE_HALL -> true;
            default -> false;
        };
    }

    void preferShelter(FloorPlan floor, Pocket pocket) {
        var areas = new java.util.ArrayList<AABB>();
        for (var room : floor.rooms()) {
            if (serviceSpace(room)) {
                areas.add(new AABB(pocket.x() + room.left(), Pocket.BASE_Y, pocket.z() + room.north(),
                        pocket.x() + room.right() + 1, Pocket.BASE_Y + room.height(), pocket.z() + room.south() + 1));
            }
        }
        for (var hall : floor.architecture().halls()) {
            if (hall.name().equals("Main corridor")) continue;
            areas.add(new AABB(pocket.x() + hall.left(), Pocket.BASE_Y, pocket.z() + hall.north(),
                    pocket.x() + hall.right() + 1, Pocket.BASE_Y + 4, pocket.z() + hall.south() + 1));
        }
        shelter = List.copyOf(areas);
    }

    @Override
    public void move(MoverType type, Vec3 motion) {
        // A sound or a chase path planned before boarding can still cross
        // the sill between awareness samples. Keep gravity and stop the path.
        if (sanctuary != null && getBoundingBox().expandTowards(motion).intersects(sanctuary)
                && !getBoundingBox().intersects(sanctuary)) {
            getNavigation().stop();
            motion = new Vec3(0, motion.y, 0);
        }
        super.move(type, motion);
    }

    boolean pursuing() {
        return awareness.pursuing();
    }

    boolean watch(ServerLevel level, List<ServerPlayer> players, List<ExpeditionAcoustics.HeardNoise> noises) {
        seconds++;
        ServerPlayer visible = null;
        double nearest = 28 * 28;
        boolean seen = false;
        for (var player : players) {
            double distance = distanceToSqr(player);
            if (distance > 40 * 40 || !hasLineOfSight(player)) continue;
            seen |= isWatchedBy(player);
            var direction = player.getEyePosition().subtract(getEyePosition()).normalize();
            if (distance < nearest && (distance < 16 || getLookAngle().dot(direction) > .08)) {
                nearest = distance;
                visible = player;
            }
        }
        unseen = seen || visible != null ? 0 : unseen + 1;
        if (seconds > 120 && unseen > 15) return false;
        Vec3 heard = null;
        float gain = 0;
        long latest = lastNoise;
        for (var noise : noises) {
            if (noise.tick() <= lastNoise) continue;
            if (sanctuary != null && sanctuary.contains(noise.perception().arrival())) continue;
            latest = Math.max(latest, noise.tick());
            float salience = noise.perception().gain() * switch (noise.category()) {
                case SPRINT, LANDING, DISTRACTION -> 1.25f;
                case FOOTSTEP, DOOR, ITEM, WATER, VOICE -> 1f;
                case MACHINERY -> .42f;
            };
            if (salience > Math.max(gain, .09f)) {
                heard = noise.perception().arrival();
                gain = salience;
            }
        }
        lastNoise = latest;
        if (visible != null && lastSeenId != visible.getId()) awareness.breakContact();
        if (visible != null) lastSeenId = visible.getId();
        var phase = awareness.sample(visible != null, seen, nearest < 49, heard != null);
        if (phase == StalkerAwareness.Phase.WITHDRAW) {
            endApproach();
            if (getNavigation().isDone() && seconds % 3 == 0) wander(8);
            return true;
        }
        if (visible != null) {
            lastVisual = seconds;
            memory = visible.position();
            searching = false;
            getLookControl().setLookAt(visible, 30, 25);
            if (phase == StalkerAwareness.Phase.FREEZE) {
                endApproach();
                getNavigation().stop();
            } else if (pursuing() || !SEEK_COVER || light(memory) < BRIGHT) {
                approach(memory, pursuing() ? 1.18 : .63);
            } else {
                if (lastApproach != null) getNavigation().stop();
                endApproach();
                if (getNavigation().isDone()) wander(6);
            }
            if (pursuing() && nearest < 4.5) strike(level, visible);
        } else if (phase == StalkerAwareness.Phase.ROAM) {
            endApproach();
            if (memory != null) getNavigation().stop();
            memory = null;
            searching = false;
            if (!seen && getNavigation().isDone() && seconds % 6 == 0) wander(7);
        } else {
            if (heard != null && (memory == null || seconds - lastVisual > 3)) {
                memory = heard;
                searching = false;
            }
            if (memory != null && !searching) {
                getLookControl().setLookAt(memory.x, memory.y + 1, memory.z);
                searching = distanceToSqr(memory.x, getY(), memory.z) < 1
                        || SEEK_COVER && light(memory) >= BRIGHT;
                if (!searching) approach(memory, .86);
                else {
                    endApproach();
                    getNavigation().stop();
                }
            }
            if (searching && getNavigation().isDone()) wander(5);
        }
        return true;
    }

    private int light(Vec3 position) {
        return level().getBrightness(LightLayer.BLOCK, BlockPos.containing(position).above());
    }

    private void wander(int radius) {
        Vec3 next = null;
        int best = Integer.MAX_VALUE;
        for (int i = 0; i < (SEEK_COVER ? 5 : 1); i++) {
            Vec3 sample = LandRandomPos.getPos(this, radius, 1);
            if (sample == null || sanctuary != null && sanctuary.contains(sample)) continue;
            if (searching && memory != null && sample.subtract(memory).horizontalDistanceSqr() > 8 * 8) continue;
            int light = light(sample);
            if (SEEK_COVER && light >= BRIGHT) continue;
            int score = light - (shelter.stream().anyMatch(area -> area.contains(sample)) ? 3 : 0);
            if (score < best) {
                next = sample;
                best = score;
                if (score == -3) break;
            }
        }
        if (next != null) getNavigation().moveTo(next.x, next.y, next.z, .57);
    }

    private void strike(ServerLevel level, ServerPlayer player) {
        var chest = player.position().add(0, player.getBbHeight() * .65, 0);
        if (level.clip(new ClipContext(getEyePosition(), chest, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS) return;
        swing(InteractionHand.MAIN_HAND, true);
        boolean injured = player.hasEffect(MobEffects.SLOWNESS);
        float damage = injured ? player.getHealth() + player.getAbsorptionAmount() + 20
                : Math.min(4, Math.max(0, player.getHealth() - 1));
        if (damage > 0 && !player.hurtServer(level, level.damageSources().mobAttack(this), damage)) return;
        if (!injured && player.isAlive()) {
            player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, INJURY_TICKS, 3, false, false));
        }
        awareness.fed();
        endApproach();
        memory = null;
        getNavigation().stop();
        var retreat = LandRandomPos.getPosAway(this, 9, 1, player.position());
        if (retreat != null) getNavigation().moveTo(retreat.x, retreat.y, retreat.z, .86);
    }

    static boolean stabilize(ServerPlayer player) {
        MobEffectInstance injury = player.getEffect(MobEffects.SLOWNESS);
        if (injury == null || injury.getDuration() > INJURY_TICKS - 240) return false;
        player.removeEffect(MobEffects.SLOWNESS);
        player.heal(2);
        return true;
    }

    static boolean treat(ServerPlayer player) {
        if (!player.hasEffect(MobEffects.SLOWNESS) && player.getHealth() >= player.getMaxHealth()) return false;
        player.removeEffect(MobEffects.SLOWNESS);
        player.heal(8);
        return true;
    }

    private boolean isWatchedBy(ServerPlayer player) {
        Vec3 toStalker = getEyePosition().subtract(player.getEyePosition());
        return player.getLookAngle().dot(toStalker.normalize()) > .83;
    }
}
