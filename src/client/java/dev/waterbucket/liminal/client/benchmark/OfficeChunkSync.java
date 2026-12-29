package dev.waterbucket.liminal.client.benchmark;

import dev.waterbucket.liminal.dimension.ComplexDimension;
import dev.waterbucket.liminal.generation.OfficeArchitecture;
import dev.waterbucket.liminal.network.RoomView;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Recover a missed chunk delivery after integrated-server arrival. Never request generation. */
final class OfficeChunkSync {
    private final java.util.Map<Long, Integer> missing = new java.util.HashMap<>();
    private RoomView observed = RoomView.EMPTY;
    private int nextSend;

    void tick(Minecraft client, RoomView view) {
        if (observed != view) {
            observed = view;
            missing.clear();
            nextSend = 0;
        }
        var player = client.player;
        var level = client.level;
        var server = client.getSingleplayerServer();
        if (player == null || level == null || server == null || !level.dimension().equals(ComplexDimension.KEY)
                || view.geometry() < OfficeArchitecture.BASE_VERSION || player.tickCount % 10 != 0
                || !view.contains(player.getX(), player.getZ())) return;
        var center = player.chunkPosition();
        int tick = player.tickCount;
        missing.keySet().removeIf(key -> Math.abs(ChunkPos.getX(key) - center.x) > 2
                || Math.abs(ChunkPos.getZ(key) - center.z) > 2);
        for (int x = center.x - 2; x <= center.x + 2; x++) {
            for (int z = center.z - 2; z <= center.z + 2; z++) {
                // The last office section needs its outside neighbors before the renderer
                // will compile it from a distance. Keep the same bounded 5x5 window.
                long key = ChunkPos.asLong(x, z);
                if (level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) != null) {
                    missing.remove(key);
                    continue;
                }
                // Give normal streaming a second. Retry each gap at most once per ten seconds.
                if (missing.computeIfAbsent(key, ignored -> tick + 20) > tick || tick < nextSend) continue;
                missing.put(key, tick + 200);
                nextSend = tick + 10;
                var id = player.getUUID();
                var pos = new ChunkPos(x, z);
                server.execute(() -> {
                    var owner = server.getPlayerList().getPlayer(id);
                    if (owner == null || !server.isSingleplayerOwner(owner.getGameProfile())
                            || !owner.serverLevel().dimension().equals(ComplexDimension.KEY)
                            || owner.chunkPosition().getChessboardDistance(pos) > 2) return;
                    var source = owner.serverLevel().getChunkSource();
                    var chunk = source.getChunkNow(pos.x, pos.z);
                    if (chunk == null || !chunk.isLightCorrect()) return;
                    owner.connection.send(new ClientboundLevelChunkWithLightPacket(chunk, source.getLightEngine(), null, null));
                    if (Boolean.getBoolean("waterbucket_liminal.trace_director"))
                        System.out.println("OFFICE_CHUNK_RETRY " + pos);
                });
            }
        }
    }
}
