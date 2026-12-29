package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.benchmark.Benchmark;
import dev.waterbucket.liminal.dimension.ComplexDimension;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.lwjgl.glfw.GLFW;

final class BenchmarkTour {
    private BenchmarkTour() {}

    static void capture(ClientGameTestContext context) {
        context.runOnClient(client -> {
            client.options.renderDistance().set(4);
            client.options.simulationDistance().set(5);
            client.options.hideGui = true;
        });
        try (var session = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && client.level != null
                    && client.level.dimension().equals(ComplexDimension.KEY) && client.player.getX() > 1024, 1200);
            visit(context,session,1,2.5);
            view(context,session,"2.0 64.02 2.5 -6 8",2.5);
            context.takeScreenshot("benchmark-01-pink-tunnel");
            view(context,session,"2.4 64.02 14.4 -4 17",14.4);
            context.takeScreenshot("benchmark-02-wet-tiles");
            reloadAtNewResolution(context);
            context.takeScreenshot("benchmark-12-water-after-reload");
            view(context,session,"4.2 64.02 15.5 7 6",15.5);
            context.takeScreenshot("benchmark-03-cool-turn");
            visit(context,session,2,30.5);
            context.takeScreenshot("benchmark-04-poolroom");
            view(context,session,"7.5 63.02 36.1 0 5",36.1);
            context.takeScreenshot("benchmark-05-pool-arches");
            visit(context,session,3,49.5);
            Path violet = context.takeScreenshot("benchmark-06-violet-stairs");
            context.getInput().pressKey(GLFW.GLFW_KEY_J);
            context.waitTicks(16);
            assertBrighter(violet, context.takeScreenshot("benchmark-07-flashlight"));
            context.getInput().pressKey(GLFW.GLFW_KEY_J);
            visit(context,session,4,64.5);
            Path office = context.takeScreenshot("benchmark-08-office-medium");
            context.getInput().pressKey(GLFW.GLFW_KEY_K);
            context.waitTicks(15);
            context.takeScreenshot("benchmark-09-office-high");
            context.getInput().pressKey(GLFW.GLFW_KEY_K);
            context.waitTicks(15);
            assertBrighter(context.takeScreenshot("benchmark-10-office-minimal"), office);
            context.getInput().pressKey(GLFW.GLFW_KEY_K);
            context.waitTicks(15);
            context.takeScreenshot("benchmark-11-office-low");
            session.getServer().runCommand("execute as @a run liminal dev benchmark leave");
            context.waitFor(client -> client.level != null && client.level.dimension().equals(ComplexDimension.KEY), 1200);
        }
    }

    private static void reloadAtNewResolution(ClientGameTestContext context) {
        int[] previous = new int[2];
        AtomicReference<CompletableFuture<Void>> reload = new AtomicReference<>();
        context.runOnClient(client -> {
            var window = client.getWindow();
            previous[0] = window.getWidth();
            previous[1] = window.getHeight();
            window.setWindowed(768, 432);
            reload.set(client.reloadResourcePacks());
        });
        context.waitFor(client -> client.getWindow().getWidth() == 768 && reload.get().isDone(), 1200);
        reload.get().join();
        context.waitFor(client -> client.screen == null && client.getOverlay() == null, 1200);
        context.runOnClient(client -> client.getWindow().setWindowed(previous[0], previous[1]));
        context.waitFor(client -> client.getWindow().getWidth() == previous[0], 1200);
        context.waitTicks(14);
    }

    private static void assertBrighter(Path dark, Path light) {
        try {
            var first = ImageIO.read(dark.toFile());
            var second = ImageIO.read(light.toFile());
            long delta = 0;
            for (int y = first.getHeight() * 2 / 5; y < first.getHeight() * 4 / 5; y += 3) {
                for (int x = first.getWidth() * 2 / 5; x < first.getWidth() * 3 / 5; x += 3) {
                    int before = first.getRGB(x,y);
                    int after = second.getRGB(x,y);
                    delta += (after & 255) - (before & 255);
                    delta += ((after >> 8) & 255) - ((before >> 8) & 255);
                    delta += ((after >> 16) & 255) - ((before >> 16) & 255);
                }
            }
            if (delta <= 0) throw new AssertionError("Expected visible illumination change at " + light);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static void visit(ClientGameTestContext context, TestSingleplayerContext session, int area, double z) {
        session.getServer().runCommand("execute as @a run liminal dev benchmark " + area);
        waitForView(context,z);
    }

    private static void view(ClientGameTestContext context, TestSingleplayerContext session, String transform, double z) {
        session.getServer().runCommand("execute as @a in waterbucket_liminal:benchmark run tp @s " + transform);
        waitForView(context,z);
    }

    private static void waitForView(ClientGameTestContext context,double z) {
        context.waitFor(client -> client.player != null && client.level != null && client.level.dimension().equals(Benchmark.KEY)
                && Math.abs(client.player.getZ()-z)<.2, 1200);
        context.waitTicks(12);
        context.waitFor(client -> client.screen == null, 1200);
        context.waitTicks(20);
    }
}
