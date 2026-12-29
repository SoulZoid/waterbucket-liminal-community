package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.benchmark.Benchmark;
import dev.waterbucket.liminal.client.rendering.FlashlightLight;
import dev.waterbucket.liminal.foundation.FoundationCatalog;
import dev.waterbucket.liminal.foundation.FoundationStress;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.world.phys.AABB;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

final class FoundationTour {
    private static int inspectCount;
    private static int candidates;

    static {
        WorldRenderEvents.AFTER_ENTITIES.register(context -> {
            if (inspectCount == 0 || context.frustum() == null) return;
            candidates = 0;
            for (int i = 0; i < inspectCount; i++) {
                var pos = FoundationStress.anchor(i);
                if (context.world().getBlockState(pos).getBlock() == FoundationCatalog.get("test_bench")
                        && context.worldRenderer().isSectionCompiled(pos)
                        && context.frustum().isVisible(new AABB(pos).expandTowards(2, 0, 0))) candidates++;
            }
            inspectCount = 0;
        });
    }

    private FoundationTour() {}

    static void play(ClientGameTestContext context) {
        context.getInput().resizeWindow(960, 540);
        try (var session = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && client.getConnection() != null, 400);
            var server = session.getServer();
            server.runCommand("execute as @a run liminal dev foundation");
            context.waitFor(client -> client.level != null && client.level.dimension().equals(Benchmark.KEY)
                    && client.player != null && client.player.getX() > 128, 1200);
            session.getClientWorld().waitForChunksRender(1200);
            context.runOnClient(client -> client.player.lookAt(EntityAnchorArgument.Anchor.EYES, new Vec3(134, 65.8, 5.8)));
            context.waitTicks(8);
            context.takeScreenshot("foundation-lit-room");
            context.runOnClient(client -> {
                var state = client.level.getBlockState(new BlockPos(130, 65, 5));
                var other = client.level.getBlockState(new BlockPos(134, 65, 5));
                var renderer = client.getBlockRenderer();
                var baked = renderer.getBlockModel(state);
                var parts = baked.collectParts(RandomSource.create(1));
                if (state.getBlock() != FoundationCatalog.get("test_bench") || baked != renderer.getBlockModel(other)
                        || parts.getFirst() != baked.collectParts(RandomSource.create(2)).getFirst()
                        || parts.getFirst().getQuads(null).size() != 36
                        || !baked.particleIcon().contents().name().toString().endsWith("foundation/test_bench_0")) {
                    throw new AssertionError("The three-box workbench mesh and sprite must be shared");
                }
            });
            server.runCommand("execute in waterbucket_liminal:benchmark run tp @a 156.9 65 21.5 180 10");
            context.waitFor(client -> client.player != null && client.player.getZ() > 20, 300);
            session.getClientWorld().waitForChunksRender(1200);
            context.runOnClient(client -> {
                client.options.bobView().set(false);
                client.player.lookAt(EntityAnchorArgument.Anchor.EYES, new Vec3(156.9, 65.73, 17.5));
            });
            context.waitTicks(15);
            var off = context.takeScreenshot("foundation-dark-off");
            context.getInput().pressKey(GLFW.GLFW_KEY_J);
            context.waitFor(client -> FlashlightLight.visibleBeam(), 150);
            context.waitTicks(12);
            var on = context.takeScreenshot("foundation-dark-on");
            if (red(on) < red(off) + 18) throw new AssertionError("The procedural tabletop did not visibly brighten");
            if (Boolean.getBoolean("waterbucket_liminal.foundation_profile")) benchmark(context, server);
            System.out.println("Foundation fixture rendered from the shared procedural mesh and atlas sprite.");
        }
    }

    private static double red(java.nio.file.Path screenshot) {
        try {
            var image = javax.imageio.ImageIO.read(screenshot.toFile());
            int sum = 0;
            for (int x = 435; x < 460; x++) for (int y = 260; y < 272; y++) {
                sum += (image.getRGB(x, y) >> 16) & 255;
            }
            return sum / 300.0;
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }

    private static void benchmark(ClientGameTestContext context,
                                  net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server) {
        context.runOnClient(client -> {
            client.options.enableVsync().set(false);
            client.options.framerateLimit().set(260);
        });
        for (int count : new int[]{0, 10, 50, 200, 500, 1000}) {
            server.runCommand("execute as @a run liminal dev foundation stress " + count);
            context.waitFor(client -> client.player != null && FoundationStress.contains(client.player.getX(),
                    client.player.getY(), client.player.getZ()), 1200);
            context.waitTicks(45);
            context.getInput().pressKey(GLFW.GLFW_KEY_J);
            context.waitFor(client -> !FlashlightLight.visibleBeam(), 100);
            context.runOnClient(client -> inspectCount = count);
            context.waitFor(client -> inspectCount == 0, 100);
            int visible = count == 0 ? 0 : context.computeOnClient(client -> candidates);
            FurnitureRenderBenchmark.sample(context, "foundation-" + count + "-off");
            context.getInput().pressKey(GLFW.GLFW_KEY_J);
            context.waitFor(client -> FlashlightLight.visibleBeam(), 100);
            FurnitureRenderBenchmark.sample(context, "foundation-" + count + "-on");
            double tick = server.computeOnServer(net.minecraft.server.MinecraftServer::getAverageTickTimeNanos) / 1e6;
            System.out.printf(java.util.Locale.ROOT,
                    "Foundation stress %d objects, %d compiled/frustum candidates, server %.2f ms/tick%n", count, visible, tick);
        }
    }
}
