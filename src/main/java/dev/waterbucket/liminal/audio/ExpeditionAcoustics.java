package dev.waterbucket.liminal.audio;

import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.generation.FloorPlan;
import dev.waterbucket.liminal.foundation.FurnitureCellBlock;
import dev.waterbucket.liminal.foundation.FurnitureInstance;
import dev.waterbucket.liminal.foundation.SharedFurniture;
import dev.waterbucket.liminal.network.AcousticSound;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;

/** Spatial audio and gameplay perception for one expedition floor. */
public final class ExpeditionAcoustics {
    private static final int MAX_PLAYBACK_PER_TICK = 12;
    private static final int MAX_DISTANCE_SQUARED = 64 * 64;
    private final UUID expedition;
    private final Pocket pocket;
    private final FloorPlan floor;
    private final AcousticGraph graph;
    private final NoiseHistory history;
    private long budgetTick = -1;
    private int used;
    private long mixed;
    private long sequence;
    private long elapsedNanos;

    public ExpeditionAcoustics(UUID expedition, Pocket pocket, FloorPlan floor) {
        this.expedition = expedition;
        this.pocket = pocket;
        this.floor = floor;
        graph = new AcousticGraph(pocket, floor);
        history = new NoiseHistory(expedition);
    }

    public boolean isFor(Pocket pocket, FloorPlan floor) {
        return this.pocket.equals(pocket) && this.floor == floor;
    }

    /**
     * Shared environmental query for playback, future hearing, and optional voice adapters.
     * Coordinates are world-space and must belong to this expedition.
     */
    public AcousticGraph.Perception perceive(ServerLevel level, Vec3 listener, Vec3 origin, float intensity) {
        if (!inside(listener) || !inside(origin) || listener.distanceToSqr(origin) > MAX_DISTANCE_SQUARED) {
            return graph.hear(listener, origin, AcousticMaterial.UNLOADED, 0);
        }
        graph.refresh(level.getGameTime(), pos -> {
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) return AcousticMaterial.UNLOADED;
            var state = chunk.getBlockState(pos);
            if (state.getBlock() instanceof FurnitureCellBlock) {
                return SharedFurniture.at(level, pos).stream().anyMatch(piece ->
                        SharedFurniture.isOfficeDoor(piece) && !SharedFurniture.isOpenOfficeDoor(piece))
                        ? AcousticMaterial.WOOD : AcousticMaterial.OPEN;
            }
            return AcousticMaterial.barrier(state);
        });
        // The walker never loads chunks. A fixture's endpoint itself is allowed to emit.
        AcousticMaterial direct = BlockGetter.traverseBlocks(listener, origin, level, (world, pos) -> {
            var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) return AcousticMaterial.UNLOADED;
            var state = chunk.getBlockState(pos);
            if (state.isAir()) return null;
            var hit = state.getCollisionShape(world, pos).clip(listener, origin, pos);
            if (hit == null || hit.getLocation().distanceToSqr(origin) < .75) return null;
            var material = AcousticMaterial.barrier(state);
            if (state.getBlock() instanceof FurnitureCellBlock) {
                var target = SharedFurniture.target(world, pos, listener, origin);
                if (target != null) material = furnitureBarrier(target.instance());
            }
            return material == AcousticMaterial.OPEN ? null : material;
        }, ignored -> AcousticMaterial.OPEN);
        return graph.hear(listener, origin, direct, intensity);
    }

    private static AcousticMaterial furnitureBarrier(FurnitureInstance instance) {
        if (SharedFurniture.isOfficeDoor(instance)) return AcousticMaterial.WOOD;
        return switch (instance.model().asset().id()) {
            case "opening_infill" -> AcousticMaterial.MASONRY;
            case "meridian_w150_supervisor", "meridian_w270_observation" -> AcousticMaterial.GLASS;
            default -> AcousticMaterial.FURNITURE;
        };
    }

    public List<BlockPos> portals() {
        return graph.probes();
    }

    private boolean inside(Vec3 pos) {
        return pocket.contains(pos.x, pos.y, pos.z);
    }

    public record HeardNoise(NoiseHistory.Category category, long tick, AcousticGraph.Perception perception) {}

    /** Deliberately exposes the arrival position, without the original entity or event coordinates. */
    public List<HeardNoise> hearRecent(ServerLevel level, Vec3 listener, float threshold) {
        List<HeardNoise> result = new ArrayList<>();
        var events = history.active(level.getGameTime());
        // Prefer the latest stimuli and bound localized geometry checks per hearing query.
        for (var event : events.reversed().stream().limit(24).toList()) {
            var perception = perceive(level, listener, event.origin(), event.intensity());
            if (perception.gain() >= Math.max(.001f, threshold)) {
                Vec3 arrival = perception.arrival();
                Vec3 approximate = new Vec3(Math.floor(arrival.x / 2) * 2 + 1,
                        Math.floor(arrival.y / 2) * 2 + 1, Math.floor(arrival.z / 2) * 2 + 1);
                result.add(new HeardNoise(event.category(), event.tick(), new AcousticGraph.Perception(
                        approximate, perception.gain(), perception.brightness(), perception.length(),
                        perception.room(), perception.routed())));
            }
        }
        return List.copyOf(result);
    }

    public void emit(ServerLevel level, List<ServerPlayer> listeners, ServerPlayer actor, Vec3 origin,
                     NoiseHistory.Category category, SoundEvent sound, SoundSource source, float intensity, float pitch) {
        if (!inside(origin)) return;
        long tick = level.getGameTime();
        long started = System.nanoTime();
        history.add(new NoiseHistory.Event(expedition, actor == null ? null : actor.getUUID(),
                origin, category, intensity, tick, category == NoiseHistory.Category.FOOTSTEP ? 24 : 65,
                graph.profile(origin)));
        if (budgetTick != tick) {
            budgetTick = tick;
            used = 0;
        }
        boolean quiet = category == NoiseHistory.Category.FOOTSTEP || category == NoiseHistory.Category.SPRINT
                || category == NoiseHistory.Category.WATER;
        if (used >= (quiet ? MAX_PLAYBACK_PER_TICK - 3 : MAX_PLAYBACK_PER_TICK)) return;
        used++;
        long seed = ++sequence * 0x9E3779B97F4A7C15L ^ tick ^ expedition.getLeastSignificantBits();
        for (ServerPlayer listener : listeners) {
            if (listener.serverLevel() != level || !inside(listener.position())) continue;
            var perception = perceive(level, listener.getEyePosition(), origin, intensity);
            if (perception.gain() < .012f) continue;
            if (ServerPlayNetworking.canSend(listener, AcousticSound.TYPE)) {
                var room = perception.room();
                ServerPlayNetworking.send(listener, new AcousticSound(expedition, floor.depth(),
                        actor == null ? -1 : actor.getId(), sound.location(), source, perception.arrival(),
                        perception.gain(), pitch, perception.brightness(), room.reflection(), room.decaySeconds(),
                        room.reflectionDelayMs(), seed));
            } else {
                Vec3 pos = perception.arrival();
                listener.connection.send(new ClientboundSoundPacket(Holder.direct(sound), source,
                        pos.x, pos.y, pos.z, perception.gain(), pitch, seed));
            }
        }
        mixed++;
        elapsedNanos += System.nanoTime() - started;
    }

    public String diagnostics(ServerLevel level, Vec3 listener) {
        var profile = graph.profile(listener);
        return String.format(java.util.Locale.ROOT,
                "%s · decay %.2fs · %d portal probes · revision %d · %d active events · mean mix %.3f ms (%d events)",
                profile.family(), profile.decaySeconds(), graph.portalCount(), graph.revision(),
                history.active(level.getGameTime()).size(), mixed == 0 ? 0 : elapsedNanos / (mixed * 1e6), mixed);
    }
}
