package dev.waterbucket.liminal.server;

import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.generation.Architect;
import dev.waterbucket.liminal.foundation.FurnitureInstance;
import dev.waterbucket.liminal.foundation.OfficeFurniture;
import dev.waterbucket.liminal.foundation.SharedFurniture;
import dev.waterbucket.liminal.generation.Blueprint;
import dev.waterbucket.liminal.generation.OfficeArchitecture;
import dev.waterbucket.liminal.generation.DirectorFixture;
import dev.waterbucket.liminal.generation.FoundryGreybox;
import dev.waterbucket.liminal.foundation.LiftFurniture;
import dev.waterbucket.liminal.generation.Facing;
import dev.waterbucket.liminal.generation.FloorPlan;
import dev.waterbucket.liminal.generation.Surface;
import dev.waterbucket.liminal.mixin.ChunkStorageAccess;
import dev.waterbucket.liminal.mixin.ServerChunkCacheAccess;
import dev.waterbucket.liminal.server.ExpeditionStore.Footprint;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.IntStream;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class FloorWorkshop {
    private static final Logger LOG = LoggerFactory.getLogger("waterbucket_liminal");
    private static final int BLOCKS_PER_TICK = 768;
    private static final long NANOS_PER_TICK = 8_000_000L;
    private static final int PREFETCH_CHUNKS = 3;
    private static final int MAX_TICKETS = 9;
    private static final int MAX_IDLE_TICKS = 3;
    // Non-persistent, loading-only tickets also expire if a job is interrupted.
    private static final class WorkshopTicket {
        private static final TicketType TYPE = new TicketType(1200, false, TicketType.TicketUse.LOADING);
    }
    private final ServerLevel level;
    private final boolean acceleratedLoads;
    private final boolean acceleratedTicks;
    private final ServerChunkCache chunks;
    private final Function<ChunkPos, CompletableFuture<ChunkResult<ChunkAccess>>> request;
    private final ArrayDeque<Job> queue = new ArrayDeque<>();
    private final Set<ChunkPos> tickets = new HashSet<>();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    FloorWorkshop(ServerLevel level) {
        this(level, level.getServer() instanceof net.minecraft.gametest.framework.GameTestServer
                || System.getProperty("fabric.client.gametest") != null,
                pos -> request(level.getChunkSource(), pos));
    }

    FloorWorkshop(ServerLevel level, boolean acceleratedLoads,
                  Function<ChunkPos, CompletableFuture<ChunkResult<ChunkAccess>>> request) {
        this.level = level;
        this.chunks = level.getChunkSource();
        this.acceleratedLoads = acceleratedLoads;
        this.acceleratedTicks = level.getServer() instanceof net.minecraft.gametest.framework.GameTestServer;
        this.request = request;
    }

    static CompletableFuture<ChunkResult<ChunkAccess>> request(ServerChunkCache chunks, ChunkPos pos) {
        return ((ServerChunkCacheAccess) chunks).liminal$requestChunk(pos.x, pos.z, ChunkStatus.FULL, true);
    }

    static void registerTicketType() {
        Registry.register(BuiltInRegistries.TICKET_TYPE,
                ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "workshop"), WorkshopTicket.TYPE);
    }

    static FloorPlan plan(Footprint footprint) {
        if (DirectorFixture.GENERATOR.equals(footprint.generator())) {
            return DirectorFixture.plan(footprint.seed(), footprint.depth());
        }
        if (FoundryGreybox.supports(footprint.generator())) {
            return FoundryGreybox.plan(footprint.seed(), footprint.depth());
        }
        var architect = new Architect(footprint.policy(), footprint.anomalies());
        if (footprint.geometryVersion() >= dev.waterbucket.liminal.generation.OfficeArchitecture.BASE_VERSION) {
            return architect.commercialOffice(footprint.seed(), footprint.depth(),
                    footprint.forcedCorruption(), footprint.forcedAnomaly(),
                    footprint.geometryVersion());
        }
        return footprint.office() ? architect.office(footprint.seed(), footprint.depth(),
                footprint.forcedCorruption(), footprint.forcedAnomaly())
                : architect.generate(footprint.seed(), footprint.depth(), footprint.forcedCorruption(), footprint.forcedAnomaly());
    }

    void write(Footprint footprint, boolean clear, Runnable completed) {
        write(footprint, clear, completed, failure -> {});
    }

    void write(Footprint footprint, boolean clear, Runnable completed, Consumer<RuntimeException> failed) {
        write(footprint, clear, completed, failed, cells -> {});
    }

    void write(Footprint footprint, boolean clear, Runnable completed, Consumer<RuntimeException> failed,
               Consumer<Map<BlockPos, List<FurnitureInstance>>> provision) {
        queue(footprint, clear, completed, failed, provision, null);
    }

    void retire(Footprint footprint, Runnable completed, Consumer<RuntimeException> failed) {
        queue(footprint, true, completed, failed, cells -> {}, new Retirement());
    }

    private void queue(Footprint footprint, boolean clear, Runnable completed, Consumer<RuntimeException> failed,
                       Consumer<Map<BlockPos, List<FurnitureInstance>>> provision, Retirement retirement) {
        boolean legacy = clear && footprint.needsLegacyClear();
        ArrayDeque<Batch> batches = new ArrayDeque<>();
        Pocket pocket = footprint.pocket();
        FloorPlan lightingPlan = null;
        if (legacy) {
            // Geometry 3 introduced physical water. Its basins are unchanged, so
            // clear their known source cells before removing the legacy shells.
            if (footprint.geometryVersion() == 3) {
                Map<ChunkPos, List<Blueprint.Voxel>> wet = new LinkedHashMap<>();
                for (var voxel : Blueprint.of(plan(footprint), footprint.geometryVersion() >= 6).occupied()) {
                    if (voxel.surface() == Surface.WATER) {
                        wet.computeIfAbsent(chunk(pocket, voxel.x(), voxel.z()), ignored -> new ArrayList<>()).add(voxel);
                    }
                }
                append(batches, wet);
            }
            for (int x = 0; x < Architect.X_SIZE; x += 16) {
                for (int z = 0; z < Architect.Z_SIZE; z += 16) {
                    batches.addLast(new Batch(chunk(pocket, x, z), legacyChunk(x, z)));
                }
            }
        } else {
            Map<ChunkPos, List<Blueprint.Voxel>> byChunk = new LinkedHashMap<>();
            Map<ChunkPos, List<Blueprint.Voxel>> wet = new LinkedHashMap<>();
            var floor = plan(footprint);
            lightingPlan = floor;
            boolean greybox = FoundryGreybox.supports(footprint.generator());
            var blueprint = greybox ? FoundryGreybox.blueprint(footprint.generator(), floor)
                    : Blueprint.of(floor, footprint.geometryVersion() >= 6);
            var furniture = greybox || DirectorFixture.GENERATOR.equals(footprint.generator())
                    ? LiftFurniture.indexedAssembly(floor, pocket, floor.entry()) : OfficeFurniture.plan(floor, blueprint, pocket);
            if (!clear) OfficeFurniture.restoreClosedDoors(furniture, footprint.closedDoors());
            for (Blueprint.Voxel voxel : blueprint.occupied()) {
                var target = voxel.surface() == Surface.WATER ? wet : byChunk;
                target.computeIfAbsent(chunk(pocket, voxel.x(), voxel.z()), ignored -> new ArrayList<>()).add(voxel);
            }
            if (clear) {
                var retired = new java.util.LinkedHashSet<>(furniture.keySet());
                furniture.forEach((pos, pieces) -> {
                    for (var piece : pieces) {
                        if (piece.anchor().equals(pos) && dev.waterbucket.liminal.foundation.Drawer.count(piece) > 0) {
                            retired.addAll(dev.waterbucket.liminal.foundation.Drawer.sweptCells(piece));
                        }
                    }
                });
                if (!greybox && !DirectorFixture.GENERATOR.equals(footprint.generator())
                        && dev.waterbucket.liminal.generation.LiftLayout.installed(floor) && floor.depth() == 0) {
                    retired.addAll(new FreightFeed(pocket, floor).cells());
                }
                retired.forEach(pos -> {
                    int x = pos.getX() - pocket.x(), z = pos.getZ() - pocket.z();
                    byChunk.computeIfAbsent(chunk(pocket, x, z), ignored -> new ArrayList<>())
                            .add(new Blueprint.Voxel(x, pos.getY() - Pocket.BASE_Y, z, Surface.AIR, Facing.NORTH));
                });
            }
            // Sources arrive after their containment and are removed before it.
            if (clear) append(batches, wet);
            var groups = new LinkedHashMap<ChunkPos, List<Map.Entry<BlockPos, List<FurnitureInstance>>>>();
            if (!clear) {
                provision.accept(furniture);
                furniture.entrySet().forEach(cell -> {
                    var position = new ChunkPos(cell.getKey());
                    groups.computeIfAbsent(position, ignored -> new ArrayList<>()).add(cell);
                    byChunk.computeIfAbsent(position, ignored -> new ArrayList<>());
                });
            }
            byChunk.forEach((position, voxels) -> batches.addLast(new Batch(position, voxels.iterator(),
                    groups.getOrDefault(position, List.of()).iterator())));
            if (!clear) append(batches, wet);
        }
        queue.addLast(new Job(pocket, lightingPlan, batches, clear, legacy, footprint.mainPower(),
                completed, failed, System.nanoTime(), batches.size(), retirement));
    }

    long ticketCount() {
        return tickets.size();
    }

    private static void append(ArrayDeque<Batch> batches, Map<ChunkPos, List<Blueprint.Voxel>> groups) {
        groups.forEach((position, voxels) -> batches.addLast(new Batch(position, voxels.iterator())));
    }

    void tick() {
        long deadline = System.nanoTime() + NANOS_PER_TICK;
        int remaining = BLOCKS_PER_TICK;
        if (queue.isEmpty()) return;
        var waiting = new ArrayDeque<Job>();
        var waitingPockets = new HashSet<Pocket>();
        try {
            while (remaining > 0 && System.nanoTime() < deadline && !queue.isEmpty()) {
                Job job = queue.getFirst();
                if (waitingPockets.contains(job.pocket())) {
                    waiting.addLast(queue.removeFirst());
                    continue;
                }
                boolean complete;
                try {
                    complete = job.batches().isEmpty() && retirementFlushed(job);
                    if (!complete) {
                        int cost = job.batches().isEmpty() ? -1 : writeNext(job);
                        if (cost < 0) {
                            // Do not retry an unready job this tick. The next job may use the
                            // remaining budget even while this pocket waits on storage.
                            waitingPockets.add(job.pocket());
                            waiting.addLast(queue.removeFirst());
                        } else remaining -= cost;
                        continue;
                    }
                } catch (RuntimeException failure) {
                    queue.removeFirst();
                    job.batches().stream().filter(batch -> batch.load != null).map(batch -> batch.position)
                            .distinct().forEach(this::releaseTicket);
                    LOG.error("Liminal workshop failed at {}", job.pocket(), failure);
                    job.failed().accept(failure);
                    continue;
                }
                queue.removeFirst();
                job.completed().run();
                if (Boolean.getBoolean("waterbucket_liminal.trace_director")) {
                    LOG.info("workshop region={} clear={} chunks={} elapsedMs={}", job.pocket(), job.clear(),
                            job.chunkCount(), (System.nanoTime() - job.started()) / 1_000_000);
                }
            }
        } finally {
            // Restore the original order before the next tick, including same-pocket work
            // still in the queue when this tick ran out of budget.
            while (!waiting.isEmpty()) queue.addFirst(waiting.removeLast());
        }
    }

    private boolean retirementFlushed(Job job) {
        var retirement = job.retirement();
        if (retirement == null) return true;
        if (retirement.flush == null) {
            retirement.flush = ((ChunkStorageAccess) chunks.chunkMap).liminal$worker().synchronize(true);
        }
        if (!acceleratedTicks && !retirement.flush.isDone()) return false;
        retirement.flush.join();
        return true;
    }

    /** Returns -1 when chunk work needs another server tick. */
    private int writeNext(Job job) {
        Batch batch = job.batches().getFirst();
        if (!batch.ready) {
            // Only advancing to a new batch or retrying a load changes the window.
            // Avoid scanning it again for every voxel and furniture cell.
            prefetch(job);
            if (batch.load == null) return -1;
            ChunkResult<ChunkAccess> result = batch.load.getNow(null);
            if (!acceleratedLoads) {
                // A pending FULL future is still doing work. Releasing its ticket here
                // can unload its dependencies and restart the same generation each retry.
                long age = level.getGameTime() - batch.requestedAt;
                if (result == null) {
                    // A busy region writer can hold reads for longer than the ticket lifetime.
                    // Only a completed failure is a rejection. Keep the original future alive.
                    if (age >= batch.nextReport) {
                        LOG.warn("Workshop {} waiting for FULL {} after {} ticks", job.pocket(), batch.position, age);
                        batch.nextReport = age + 1200;
                    }
                    return -1;
                }
                if (!result.isSuccess()) {
                    LOG.warn("Workshop {} rejected FULL {} after {} ticks: {}", job.pocket(), batch.position, age, result);
                    if (++batch.attempts >= 3) throw new IllegalStateException("Could not load " + batch.position + ": " + result);
                    batch.load = null;
                    releaseUnlessShared(job, batch.position);
                    return -1;
                }
            } else {
                if (result == null && ++batch.idleTicks < MAX_IDLE_TICKS) return -1;
                if (result == null || !result.isSuccess()) {
                    // Accelerated GameTest ticks can skip the normal chunk task wait phase.
                    chunks.getChunk(batch.position.x, batch.position.z, ChunkStatus.FULL, true);
                }
            }
            batch.ready = true;
        }
        if (!batch.voxels.hasNext() && !batch.furniture.hasNext()) {
            if (job.retirement() != null && !saveRetiredBatch(batch)) {
                prefetch(job);
                return -1;
            }
            job.batches().removeFirst();
            releaseUnlessShared(job, batch.position);
            return 0;
        }
        if (!batch.voxels.hasNext()) {
            var cell = batch.furniture.next();
            SharedFurniture.writeGeneratedCell(level, cell.getKey(), cell.getValue());
            return 1;
        }
        Blueprint.Voxel voxel = batch.voxels.next();
        cursor.set(job.pocket().x() + voxel.x(), Pocket.BASE_Y + voxel.y(), job.pocket().z() + voxel.z());
        if (!job.legacy() || isLegacyArchitecture(voxel, cursor)) {
            var state = LiminalBlocks.state(job.clear() ? Surface.AIR : voxel.surface(), voxel.facing());
            if (!job.clear() && job.powered()) {
                state = switch (voxel.surface()) {
                    case OFFICE_FIXTURE -> state.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT, true);
                    case OFFICE_LIGHT_SOURCE -> state.setValue(net.minecraft.world.level.block.LightBlock.LEVEL,
                            OfficeArchitecture.mainsLevel(job.lightingPlan(), voxel.x(), voxel.z()));
                    default -> state;
                };
            }
            level.setBlock(cursor, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        return 1;
    }

    private boolean saveRetiredBatch(Batch batch) {
        if (batch.saved == null) {
            var chunk = chunks.getChunkNow(batch.position.x, batch.position.z);
            if (chunk == null) throw new IllegalStateException("Lost retired chunk " + batch.position);
            // Use the same ordered region writer as vanilla. Prepare the snapshot on the server
            // thread and leave NBT encoding and the physical write on their respective workers.
            var snapshot = SerializableChunkData.copyOf(level, chunk);
            var encoded = CompletableFuture.supplyAsync(snapshot::write, Util.backgroundExecutor());
            batch.saved = chunks.chunkMap.write(batch.position, encoded::join);
        }
        // GameTest can advance hundreds of virtual ticks before a disk worker gets
        // a slice. Let it wait for disk-only futures, as it already does for FULL loads.
        if (!acceleratedTicks && !batch.saved.isDone()) return false;
        batch.saved.join();
        return true;
    }

    private void releaseUnlessShared(Job job, ChunkPos position) {
        if (job.batches().stream().noneMatch(next -> next.load != null && next.position.equals(position))) {
            releaseTicket(position);
        }
    }

    private void releaseTicket(ChunkPos position) {
        if (tickets.remove(position)) chunks.removeTicketWithRadius(WorkshopTicket.TYPE, position, 0);
    }

    private void renew(Batch batch, long now) {
        if (now - batch.renewedAt >= 400) {
            chunks.addTicketWithRadius(WorkshopTicket.TYPE, batch.position, 0);
            batch.renewedAt = now;
        }
    }

    private boolean isLegacyArchitecture(Blueprint.Voxel voxel, BlockPos position) {
        var existing = level.getBlockState(position);
        return voxel.surface() == Surface.WATER && existing.is(net.minecraft.world.level.block.Blocks.WATER)
                || BuiltInRegistries.BLOCK.getKey(existing.getBlock()).getNamespace().equals("waterbucket_liminal");
    }

    private void prefetch(Job job) {
        int window = PREFETCH_CHUNKS;
        for (Batch batch : job.batches()) {
            if (window-- == 0) return;
            long now = level.getGameTime();
            if (batch.load != null) {
                renew(batch, now);
                continue;
            }
            if (!tickets.contains(batch.position) && tickets.size() >= MAX_TICKETS) break;
            tickets.add(batch.position);
            chunks.addTicketWithRadius(WorkshopTicket.TYPE, batch.position, 0);
            batch.requestedAt = batch.renewedAt = now;
            batch.nextReport = 200;
            try {
                batch.load = request.apply(batch.position);
            } catch (RuntimeException failure) {
                releaseUnlessShared(job, batch.position);
                throw failure;
            }
        }
    }

    private static ChunkPos chunk(Pocket pocket, int x, int z) {
        return new ChunkPos((pocket.x() + x) >> 4, (pocket.z() + z) >> 4);
    }

    private static Iterator<Blueprint.Voxel> legacyChunk(int x, int z) {
        return IntStream.range(0, 16 * 16 * Architect.HEIGHT).mapToObj(index -> {
            int column = index / Architect.HEIGHT;
            return new Blueprint.Voxel(x + column / 16, index % Architect.HEIGHT, z + column % 16, Surface.AIR, Facing.NORTH);
        }).iterator();
    }

    private static final class Batch {
        private final ChunkPos position;
        private final Iterator<Blueprint.Voxel> voxels;
        private final Iterator<Map.Entry<BlockPos, List<FurnitureInstance>>> furniture;
        private CompletableFuture<ChunkResult<ChunkAccess>> load;
        private CompletableFuture<Void> saved;
        private int idleTicks;
        private int attempts;
        private long requestedAt;
        private long renewedAt;
        private long nextReport;
        private boolean ready;

        Batch(ChunkPos position, Iterator<Blueprint.Voxel> voxels) {
            this(position, voxels, java.util.Collections.emptyIterator());
        }

        Batch(ChunkPos position, Iterator<Blueprint.Voxel> voxels,
              Iterator<Map.Entry<BlockPos, List<FurnitureInstance>>> furniture) {
            this.position = position;
            this.voxels = voxels;
            this.furniture = furniture;
        }
    }

    private static final class Retirement {
        private CompletableFuture<Void> flush;
    }

    private record Job(Pocket pocket, FloorPlan lightingPlan, ArrayDeque<Batch> batches, boolean clear, boolean legacy, boolean powered,
                       Runnable completed, Consumer<RuntimeException> failed, long started, int chunkCount, Retirement retirement) {}
}
