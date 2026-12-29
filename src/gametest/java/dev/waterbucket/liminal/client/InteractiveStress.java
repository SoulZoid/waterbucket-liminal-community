package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.benchmark.Benchmark;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.foundation.FoundationCatalog;
import dev.waterbucket.liminal.foundation.FurnitureCell;
import dev.waterbucket.liminal.foundation.Interactive;
import dev.waterbucket.liminal.foundation.SharedFurniture;
import dev.waterbucket.liminal.generation.Surface;
import io.netty.buffer.Unpooled;
import java.util.Locale;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.ObjIntConsumer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Disposable benchmark world only. Keep measurements off the regular gameplay path. */
final class InteractiveStress {
    private InteractiveStress() {}

    private static Vec3 origin(int slot) {
        return new Vec3(304 + 2 * (slot % 25), 81, 38 - 2 * (slot / 25));
    }

    /** One atomic assembly may overrun the time target. Never start another after that. */
    private static final class Queue {
        private int cursor;
        private long lastTick = Long.MIN_VALUE;
        private long total, peak;
        private int batches;

        void drain(ServerLevel level, int end, int cap, ObjIntConsumer<ServerLevel> place) {
            if (level.getGameTime() == lastTick) return;
            lastTick = level.getGameTime();
            long start = System.nanoTime();
            int stop = Math.min(cursor + cap, end);
            while (cursor < stop) {
                place.accept(level, cursor++);
                if (System.nanoTime() - start >= 4_000_000) break;
            }
            long elapsed = System.nanoTime() - start;
            total += elapsed;
            peak = Math.max(peak, elapsed);
            batches++;
        }

        void fill(ClientGameTestContext context, TestSingleplayerContext session, String scene,
                  int end, int cap, ObjIntConsumer<ServerLevel> place) {
            int deadline = (end - cursor) * 4 + 100;
            while (cursor < end) {
                if (--deadline < 0) throw new AssertionError("Server stopped advancing " + scene);
                session.getServer().runOnServer(mc -> drain(Objects.requireNonNull(mc.getLevel(Benchmark.KEY)), end, cap, place));
                context.waitTick();
            }
            System.out.printf(Locale.ROOT, "InteractiveStress %s count=%d batches=%d total_ms=%.3f peak_batch_ms=%.3f%n",
                    scene, cursor, batches, total / 1e6, peak / 1e6);
        }
    }

    static void run(ClientGameTestContext context, TestSingleplayerContext session,
                    BiConsumer<ServerLevel, Vec3> place, BiConsumer<ServerLevel, Vec3> toggle) {
        var server = session.getServer();
        server.runCommand("gamemode spectator @a");
        server.runCommand("execute in waterbucket_liminal:benchmark run tp @a 328.0 95 49.0 180 28");
        context.waitFor(c -> c.player != null && Math.abs(c.player.getX() - 328) < .1, 400);
        session.getClientWorld().waitForChunksRender(1200);
        new Queue().fill(context, session, "floor", 50 * 48, 128, (level, i) ->
                level.setBlock(new BlockPos(304 + i % 50, 80, i / 50), LiminalBlocks.state(Surface.OFFICE_CARPET), 2));
        var light = LiminalBlocks.state(Surface.OFFICE_LIGHT_SOURCE)
                .setValue(net.minecraft.world.level.block.LightBlock.LEVEL, 15);
        new Queue().fill(context, session, "lighting", 100, 32, (level, i) ->
                level.setBlock(new BlockPos(306 + i % 10 * 5, 84, 2 + i / 10 * 5), light, 2));
        new Queue().fill(context, session, "chairs", 48, 8, (level, i) ->
                SharedFurniture.place(level, FoundationCatalog.get("af_visitor_chair"),
                        new Vec3(309 - 3.5 + (i / 6) * .87, 81, 42 + (i % 6) * .8), 0));
        checkInterruption(context, session);
        var queue = new Queue();
        for (int count : new int[]{50, 100, 250, 500}) {
            queue.fill(context, session, "assets", count, 8, (level, slot) -> place.accept(level, origin(slot)));
            session.getClientWorld().waitForChunksRender(1200);
            context.waitTicks(20);
            sample(context, session, count, "idle");
            context.takeScreenshot("interactive-stress-" + count);
            server.runOnServer(mc -> {
                var level = Objects.requireNonNull(mc.getLevel(Benchmark.KEY));
                for (int i = 9; i < 17; i++) toggle.accept(level, origin(i));
            });
            sample(context, session, count, "motion-window");
            context.waitTicks(20);
            server.runOnServer(mc -> snapshot(Objects.requireNonNull(mc.getLevel(Benchmark.KEY)), count));
        }
    }

    private static void checkInterruption(ClientGameTestContext context, TestSingleplayerContext session) {
        var origin = new Vec3(316, 81, 41);
        var server = session.getServer();
        server.runOnServer(mc -> {
            var level = Objects.requireNonNull(mc.getLevel(Benchmark.KEY));
            Interactive.place(level, origin, "terminal");
            var drive = Interactive.find(level, origin, "drive");
            if (!Interactive.toggle(level, drive) || Interactive.toggle(level, Interactive.find(level, origin, "power")))
                throw new AssertionError("Terminal interlock");
        });
        context.waitTicks(3);
        int stopped = server.computeOnServer(mc -> {
            var level = Objects.requireNonNull(mc.getLevel(Benchmark.KEY));
            var drive = Interactive.find(level, origin, "drive");
            int step = drive.components().getIntOr("step",0);
            if (step <= 0 || step >= 10 || !Interactive.condition(level,drive,false,false,false))
                throw new AssertionError("Drive did not stop mid-travel");
            return step;
        });
        context.waitTicks(12);
        server.runOnServer(mc -> {
            var level = Objects.requireNonNull(mc.getLevel(Benchmark.KEY));
            var drive = Interactive.find(level, origin, "drive");
            if (drive.components().getIntOr("step",0)!=stopped || Interactive.toggle(level,drive)
                    || !Interactive.condition(level,drive,true,false,false)
                    || !Interactive.toggle(level,Interactive.find(level, origin, "drive")))
                throw new AssertionError("Power-loss recovery");
        });
        context.waitTicks(12);
        server.runOnServer(mc -> {
            var level = Objects.requireNonNull(mc.getLevel(Benchmark.KEY));
            var drive = Interactive.find(level, origin, "drive");
            if (drive.components().getIntOr("step",-1)!=0 || drive.components().contains("goal"))
                throw new AssertionError("Drive failed to retract");
        });
    }

    private static void sample(ClientGameTestContext context, TestSingleplayerContext session, int count, String phase) {
        String scene = "InteractiveStress " + count + " " + phase;
        ExpeditionClientTest.measureFrameTime(context, scene);
        double mean = session.getServer().computeOnServer(net.minecraft.server.MinecraftServer::getAverageTickTimeNanos);
        var vm = Runtime.getRuntime();
        System.out.printf(Locale.ROOT, "%s rolling_tick_ms=%.3f heap_used_bytes=%d%n",
                scene, mean / 1e6, vm.totalMemory() - vm.freeMemory());
    }

    private static void snapshot(ServerLevel level, int count) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        long bytes = 0;
        int cells = 0;
        try {
            for (int i = 0; i < count; i++) {
                if (i>=9 && i<17) {
                    var data = Interactive.find(level, origin(i), "drawer_1").components();
                    int expected = count==50 || count==250 ? 12 : 0;
                    if (data.getIntOr("step",0)!=expected || data.contains("goal") || data.contains("obstructed"))
                        throw new AssertionError("Drawer did not settle at slot " + i);
                }
                var anchor = BlockPos.containing(origin(i));
                if (SharedFurniture.at(level, anchor).isEmpty()) throw new AssertionError("Missing asset " + i);
                for (var pos : BlockPos.betweenClosed(anchor, anchor.offset(1, 1, 1))) {
                    if (!(level.getBlockEntity(pos) instanceof FurnitureCell cell)) continue;
                    buffer.clear();
                    buffer.writeNbt(cell.getUpdateTag(level.registryAccess()));
                    bytes += buffer.readableBytes();
                    cells++;
                }
            }
        } finally {
            buffer.release();
        }
        System.out.println("InteractiveStress " + count + " cells=" + cells + " snapshot_nbt_bytes=" + bytes);
    }
}
