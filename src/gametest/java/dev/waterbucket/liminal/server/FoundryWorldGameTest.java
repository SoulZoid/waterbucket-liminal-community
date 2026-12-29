package dev.waterbucket.liminal.server;

import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.corruption.Corruption;
import dev.waterbucket.liminal.dimension.ComplexDimension;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.generation.FoundryGreybox;
import dev.waterbucket.liminal.generation.OfficeArchitecture;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.phys.AABB;

public final class FoundryWorldGameTest {
    @GameTest(maxTicks = 1800)
    public void buildsAndRetiresBothGreyboxes(GameTestHelper helper) {
        var level = helper.getLevel().getServer().getLevel(ComplexDimension.KEY);
        var pools = footprint(new Pocket(0, 20), "env_002");
        var garage = footprint(new Pocket(1, 20), "env_003");
        var completed = new AtomicInteger();
        var waiting = new AtomicReference<ChunkPos>();
        var loadCount = new AtomicInteger();
        var release = new CompletableFuture<Void>();
        var workshop = new FloorWorkshop(level, false, pos -> {
            // The test clock can skip the chunk executor's normal task wait. Get the initial
            // chunk before simulating the storage delay with a pending FULL result.
            var load = CompletableFuture.completedFuture(ChunkResult.<ChunkAccess>of(level.getChunk(pos.x, pos.z)));
            if (pos.x >= (pools.pocket().x() >> 4) && pos.x < (garage.pocket().x() >> 4)) {
                waiting.compareAndSet(null, pos);
                if (pos.equals(waiting.get())) {
                    loadCount.incrementAndGet();
                    return load.thenCombine(release, (result, unused) -> result);
                }
            }
            return load;
        });
        var started = System.nanoTime();
        long startTick = level.getGameTime();
        Runnable poolReady = () -> {
            helper.assertTrue(completed.get() == 1, Component.literal("Unrelated garage completed during the storage delay"));
            completed.incrementAndGet();
        };
        workshop.write(pools, false, poolReady, failure -> fail(helper, failure));
        workshop.write(garage, false, completed::incrementAndGet, failure -> fail(helper, failure));
        await(helper, workshop, completed, 1, () -> {
            helper.assertTrue(loadCount.get() == 1, Component.literal("Pending FULL request stayed live during the stall"));
            release.complete(null);
            await(helper, workshop, completed, 2, () -> verifyAndRetire(helper, level, workshop,
                    pools, garage, completed, started, startTick));
        });
    }

    private static void verifyAndRetire(GameTestHelper helper, ServerLevel level, FloorWorkshop workshop,
            ExpeditionStore.Footprint pools, ExpeditionStore.Footprint garage, AtomicInteger completed,
            long started, long startTick) {
        var poolSource = local(pools.pocket(), 54, 1, 15);
        var parkingDeck = local(garage.pocket(), 48, 0, 17);
        helper.assertTrue(level.getFluidState(poolSource).isSource(), Component.literal("Pool has source water"));
        helper.assertTrue(!level.isEmptyBlock(parkingDeck), Component.literal("Garage deck was generated"));
        for (var footprint : List.of(pools, garage)) {
            verifyDoorway(helper, level, footprint.pocket());
            helper.assertTrue(!level.isEmptyBlock(local(footprint.pocket(), 16, 0, 16)),
                    Component.literal("Arrival has a floor"));
        }
        long generationMs = (System.nanoTime() - started) / 1_000_000;
        System.out.printf("FOUNDRY_WORKSHOP_METRIC generationMs=%d ticks=%d usedHeapMiB=%d%n",
                generationMs, level.getGameTime() - startTick,
                (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024 * 1024));
        workshop.retire(pools, completed::incrementAndGet, failure -> fail(helper, failure));
        await(helper, workshop, completed, 3, () -> {
            helper.assertTrue(level.getBlockState(poolSource).isAir(), Component.literal("Retirement cleared the water"));
            helper.assertTrue(!level.isEmptyBlock(parkingDeck), Component.literal("Pool retirement preserved the garage"));
            verifyRetiredOnDisk(helper, level, poolSource);
            workshop.retire(garage, completed::incrementAndGet, failure -> fail(helper, failure));
            await(helper, workshop, completed, 4, () -> {
                helper.assertTrue(level.isEmptyBlock(parkingDeck), Component.literal("Retirement cleared the garage"));
                helper.assertTrue(workshop.ticketCount() == 0, Component.literal("Workshop released its chunk tickets"));
                verifyRetiredOnDisk(helper, level, parkingDeck);
                helper.succeed();
            });
        });
    }

    private static void verifyRetiredOnDisk(GameTestHelper helper, ServerLevel level, BlockPos pos) {
        var stored = level.getChunkSource().chunkMap.read(new ChunkPos(pos)).join().orElseThrow();
        var data = SerializableChunkData.parse(level, level.registryAccess(), stored);
        var section = data.sectionData().stream().filter(entry -> entry.y() == (pos.getY() >> 4))
                .findFirst().orElseThrow().chunkSection();
        helper.assertTrue(section.getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15).isAir(),
                Component.literal("Retired geometry is cleared in the region file"));
    }

    private static void fail(GameTestHelper helper, RuntimeException failure) {
        helper.fail(Component.literal(failure.toString()));
    }

    private static ExpeditionStore.Footprint footprint(Pocket pocket, String id) {
        if (!FoundryGreybox.supports(id)) throw new IllegalArgumentException(id);
        return new ExpeditionStore.Footprint(pocket, 719, 0, null, null, Corruption.DEFAULT, AnomalyPolicy.DEFAULT,
                OfficeArchitecture.VERSION, true, Set.of(), id);
    }

    private static BlockPos local(Pocket pocket, int x, int y, int z) {
        return new BlockPos(pocket.x() + x, Pocket.BASE_Y + y, pocket.z() + z);
    }

    private static void verifyDoorway(GameTestHelper helper, ServerLevel level, Pocket pocket) {
        var threshold = local(pocket, 24, 1, 14);
        var lane = new AABB(threshold.getX() - 2.8, threshold.getY() + .01, threshold.getZ() + .21,
                threshold.getX() + 4.8, threshold.getY() + 1.81, threshold.getZ() + .79);
        helper.assertTrue(level.noCollision(null, lane), Component.literal("Freight threshold fits a player"));
    }

    private static void await(GameTestHelper helper, FloorWorkshop workshop, AtomicInteger completed,
                              int expected, Runnable verify) {
        workshop.tick();
        if (completed.get() == expected) verify.run();
        else helper.runAfterDelay(1, () -> await(helper, workshop, completed, expected, verify));
    }
}
