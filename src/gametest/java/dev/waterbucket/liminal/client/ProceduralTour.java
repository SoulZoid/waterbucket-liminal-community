package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.corruption.Corruption;
import dev.waterbucket.liminal.dimension.ComplexDimension;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.generation.Architect;
import dev.waterbucket.liminal.generation.NativeRoom;
import dev.waterbucket.liminal.generation.Surface;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.Screenshot;
import dev.waterbucket.liminal.client.capture.FrameCapture;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.BlockPos;
import org.lwjgl.glfw.GLFW;

final class ProceduralTour {
    private ProceduralTour() {}

    static void capture(ClientGameTestContext context) {
        context.runOnClient(client -> {
            client.options.renderDistance().set(4);
            client.options.simulationDistance().set(5);
            client.options.hideGui = true;
        });
        try (var session = context.worldBuilder().create()) {
            arrival(context);
            start(context, session, 719);
            captureDoorway(context, session, 719);
            for (var family : new NativeRoom.Family[]{NativeRoom.Family.OFFICE, NativeRoom.Family.TUNNEL,
                    NativeRoom.Family.STAIR, NativeRoom.Family.POOL}) captureRoom(context, session, 719, family);
            start(context, session, 720);
            captureRoom(context, session, 720, NativeRoom.Family.POOL);
        }
    }

    private static void start(ClientGameTestContext context, TestSingleplayerContext session, long seed) {
        session.getServer().runCommand("execute as @a run liminal end");
        context.waitFor(client -> client.player != null && client.player.getX() < 3, 400);
        context.waitTicks(240);
        session.getServer().runCommand("execute as @a run liminal dev start " + seed);
        arrival(context);
        context.waitFor(client -> client.screen == null, 1200);
    }

    private static void captureDoorway(ClientGameTestContext context, TestSingleplayerContext session, long seed) {
        var floor = new Architect(Corruption.DEFAULT, AnomalyPolicy.DEFAULT).generate(seed, 0, null, null);
        var edge = floor.passages().stream()
                .filter(route -> route.b() - route.a() == 1)
                .filter(route -> NativeRoom.from(floor, floor.rooms().get(route.b())).family() == NativeRoom.Family.OFFICE)
                .findFirst().orElseThrow();
        var destination = floor.rooms().get(edge.b());
        var pocket = new Pocket(0, 0);
        double door = pocket.x() + destination.left() + 1;
        double z = pocket.z() + destination.z() + 1;
        move(context, session, door - 2.25, z, -90, 0);
        context.takeScreenshot("seed719-connected-doorway");
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.waitTicks(8);
        context.takeScreenshot("seed719-connected-flashlight");
        move(context, session, door + .65, z, 90, 0);
        context.runOnClient(client -> {
            var path = new AABB(door - .75, Pocket.BASE_Y + 1.001, z - .29,
                    door + .75, Pocket.BASE_Y + 2.79, z + .29);
            if (!client.level.noCollision(client.player, path)) {
                throw new AssertionError("Player-sized doorway sweep intersects server architecture");
            }
        });
        context.getInput().holdKey(GLFW.GLFW_KEY_W);
        try {
            context.waitFor(client -> client.player != null && client.player.getX() < door - .25, 160);
        } finally {
            context.getInput().releaseKey(GLFW.GLFW_KEY_W);
        }
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.takeScreenshot("seed719-doorway-crossed");
    }

    private static void captureRoom(ClientGameTestContext context, TestSingleplayerContext session,
                                    long seed, NativeRoom.Family family) {
        var floor = new Architect(Corruption.DEFAULT, AnomalyPolicy.DEFAULT).generate(seed, 0, null, null);
        var room = floor.rooms().stream().filter(candidate -> candidate.id() != floor.entry() && candidate.id() != floor.exit())
                .map(candidate -> NativeRoom.from(floor, candidate))
                .filter(candidate -> candidate.family() == family)
                .filter(candidate -> seed != 720 || candidate.waterLayers() == 2)
                .findFirst().orElseThrow();
        var pocket = new Pocket(0, 0);
        double x = pocket.x() + room.x();
        double z = pocket.z() + room.z();
        move(context, session, x + 2.5, z + room.length() - 2.5, 180, 9);
        String label = String.format(Locale.ROOT, "seed%d-%s", seed, family.name().toLowerCase(Locale.ROOT));
        if (family == NativeRoom.Family.STAIR) {
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            move(context, session, x + 1.5, z + (room.hasRamp() ? 9.5 : 8.5), 180, 0);
            context.getInput().holdKey(GLFW.GLFW_KEY_W);
            try {
                context.waitFor(client -> client.player != null && client.player.getY() > Pocket.BASE_Y + 1.4, 100);
            } finally {
                context.getInput().releaseKey(GLFW.GLFW_KEY_W);
            }
        }
        if (family == NativeRoom.Family.TUNNEL) {
            move(context, session, x + 1.85, z + 1.5, -9, 15);
            context.takeScreenshot(label + "-wet-curve");
            if (Boolean.getBoolean("waterbucket_liminal.f2_tour")) captureF2Matrix(context);
            move(context, session, x + 2.5, z + room.length() - 2.5, 180, 9);
        }
        if (family == NativeRoom.Family.POOL) {
            move(context, session, x + room.width() - 2.5, z + room.length() - 2.5, 152, -7);
            context.takeScreenshot(label + "-vault");
            move(context, session, x + room.bayWidth() + .5, Pocket.BASE_Y + 1 + room.waterLayers(), z + 2.5, 90, 28);
        }
        context.waitTicks(18);
        context.takeScreenshot(label);
        if (family == NativeRoom.Family.STAIR) {
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            if (room.hasRamp()) {
                move(context, session, x + 1.7, Pocket.BASE_Y + 2, z + 5, 0, 14);
                context.takeScreenshot(label + "-descent");
                context.getInput().holdKey(GLFW.GLFW_KEY_W);
                try {
                    context.waitFor(client -> client.player != null && client.player.getZ() > z + 8.35
                            && client.player.getY() < Pocket.BASE_Y + 1.3, 120);
                } finally {
                    context.getInput().releaseKey(GLFW.GLFW_KEY_W);
                }
            }
        }
        if (family == NativeRoom.Family.POOL) {
            move(context, session, x + 1.5, z + 1.5, 0, 12);
            try {
                context.waitFor(client -> client.player != null && client.player.isInWater(), 260);
            } catch (AssertionError timeout) {
                var source = BlockPos.containing(x + 1.5, Pocket.BASE_Y + 1, z + 1.5);
                var serverState = session.getServer().computeOnServer(server ->
                        server.getLevel(ComplexDimension.KEY).getBlockState(source).toString());
                context.runOnClient(client -> System.err.println("Pool traversal at " + client.player.position()
                        + " targeted " + source + " with server " + serverState
                        + " and client " + client.level.getBlockState(source)));
                throw timeout;
            }
            if (room.waterLayers() == 2) {
                context.waitFor(client -> client.player != null && client.player.isUnderWater(), 400);
            }
            if (room.waterLayers() == 2 && Boolean.getBoolean("waterbucket_liminal.f2_tour")) nativeScreenshot(context, 2);
            context.takeScreenshot(label + (room.waterLayers() == 2 ? "-submerged" : "-wading"));
            if (room.waterLayers() == 2) {
                context.getInput().holdKey(GLFW.GLFW_KEY_SPACE);
                try {
                    context.waitFor(client -> client.player != null && client.player.getY() > Pocket.BASE_Y + 1.45, 100);
                } finally {
                    context.getInput().releaseKey(GLFW.GLFW_KEY_SPACE);
                }
            }
            move(context, session, x + 2.5, z + room.length() - 2.5, 180, 9);
            context.waitFor(client -> client.player != null && !client.player.isInWater(), 400);
        }
    }

    private static void captureF2Matrix(ClientGameTestContext context) {
        context.runOnClient(client -> {
            int original = GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH);
            int skipRows = GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS);
            try {
                GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
                Screenshot.takeScreenshot(client.getMainRenderTarget(), image -> image.close());
                System.out.println("Vanilla screenshot GL_PACK_ROW_LENGTH before=0 after="
                        + GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH));
                if (Boolean.getBoolean("waterbucket_liminal.legacy_capture_probe")) {
                    GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 1);
                    try {
                        Screenshot.takeScreenshot(client.getMainRenderTarget(), image -> image.close());
                    } catch (IllegalStateException reproduced) {
                        if (reproduced.getMessage() == null || !reproduced.getMessage().contains("GL error 1282")) {
                            throw reproduced;
                        }
                        System.out.println("Vanilla capture with non-default pack state reproduced: " + reproduced.getMessage());
                    }
                }
            } finally {
                GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, original);
                GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, skipRows);
            }
        });

        context.runOnClient(client -> {
            int originalRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int originalDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int originalPack = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
            int originalRow = GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH);
            int originalSkip = GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS);
            int read = GL30.glGenFramebuffers();
            int pack = GL15.glGenBuffers();
            try {
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pack);
                GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 37);
                GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 1);
                FrameCapture.request(client.gameDirectory.toPath().resolve("capture-state-test"), "state.png",
                        path -> {}, failure -> { throw new AssertionError(failure); });
                FrameCapture.captureCompletedFrame(client.getMainRenderTarget());
                if (GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING) != read
                        || GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) != originalDraw
                        || GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING) != pack
                        || GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH) != 37
                        || GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS) != 1
                        || GL11.glGetError() != GL11.GL_NO_ERROR) {
                    throw new AssertionError("Screenshot changed OpenGL framebuffer or pack state");
                }
            } finally {
                GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, originalRow);
                GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, originalSkip);
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, originalPack);
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, originalRead);
                GL15.glDeleteBuffers(pack);
                GL30.glDeleteFramebuffers(read);
            }
        });

        for (int preset = 0; preset < 4; preset++) {
            nativeScreenshot(context, 2);
            context.getInput().pressKey(GLFW.GLFW_KEY_K);
            context.waitTicks(8);
        }
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.waitTicks(10);
        nativeScreenshot(context, 3);
        context.runOnClient(client -> client.getWindow().setWindowed(960, 540));
        context.waitTicks(15);
        syncTestFramebuffer(context);
        context.waitFor(client -> client.getMainRenderTarget().width == 960
                && client.getMainRenderTarget().height == 540, 240);
        nativeScreenshot(context, 2);
        context.getInput().pressKey(GLFW.GLFW_KEY_F11);
        context.waitFor(client -> client.getWindow().isFullscreen()
                && GLFW.glfwGetWindowMonitor(client.getWindow().getWindow()) != 0, 300);
        syncTestFramebuffer(context);
        context.waitTicks(12);
        nativeScreenshot(context, 2);
        context.getInput().pressKey(GLFW.GLFW_KEY_F11);
        context.waitFor(client -> !client.getWindow().isFullscreen()
                && GLFW.glfwGetWindowMonitor(client.getWindow().getWindow()) == 0, 300);
        syncTestFramebuffer(context);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.waitTicks(10);
    }

    private static void syncTestFramebuffer(ClientGameTestContext context) {
        context.runOnClient(client -> {
            // Fabric's test input controls can suppress native resize callbacks. Forward the actual GLFW size.
            var window = client.getWindow();
            int[] width = new int[1];
            int[] height = new int[1];
            GLFW.glfwGetFramebufferSize(window.getWindow(), width, height);
            if (width[0] <= 0 || height[0] <= 0) throw new AssertionError("Window has no framebuffer");
            window.setWidth(width[0]);
            window.setHeight(height[0]);
            client.resizeDisplay();
            System.out.println("Screenshot test framebuffer " + width[0] + "x" + height[0]
                    + ", fullscreen=" + window.isFullscreen());
        });
    }

    static void nativeScreenshot(ClientGameTestContext context, int count) {
        boolean hidden = context.computeOnClient(client -> client.options.hideGui);
        context.runOnClient(client -> client.options.hideGui = false);
        try {
            context.waitTicks(3);
            Path directory = context.computeOnClient(client -> client.gameDirectory.toPath().resolve("screenshots"));
            Set<Path> before = pngFiles(directory);
            int width = context.computeOnClient(client -> client.getMainRenderTarget().width);
            int height = context.computeOnClient(client -> client.getMainRenderTarget().height);
            for (int capture = 0; capture < count; capture++) context.getInput().pressKey(GLFW.GLFW_KEY_F2);
            for (int tick = 0; tick < 500; tick++) {
                long valid = pngFiles(directory).stream().filter(path -> !before.contains(path))
                        .filter(path -> validPng(path, width, height)).count();
                if (valid >= count) return;
                context.waitTick();
            }
            throw new AssertionError("F2 did not save " + count + " complete " + width + "x" + height + " PNG files");
        } finally {
            context.runOnClient(client -> client.options.hideGui = hidden);
        }
    }

    private static Set<Path> pngFiles(Path directory) {
        if (!Files.isDirectory(directory)) return Set.of();
        try (var files = Files.list(directory)) {
            return files.filter(path -> path.toString().endsWith(".png")).collect(Collectors.toSet());
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }

    private static boolean validPng(Path file, int width, int height) {
        try {
            var image = ImageIO.read(file.toFile());
            if (image == null || image.getWidth() != width || image.getHeight() != height) return false;
            int first = image.getRGB(0, 0);
            for (int y = 0; y < height; y += 16) {
                for (int x = 0; x < width; x += 16) {
                    if (image.getRGB(x, y) != first) return true;
                }
            }
            throw new AssertionError("Screenshot has no visible frame variation: " + file.getFileName());
        } catch (IOException incomplete) {
            return false;
        }
    }

    private static void move(ClientGameTestContext context, TestSingleplayerContext session,
                             double x, double z, int yaw, int pitch) {
        move(context, session, x, Pocket.BASE_Y + 1, z, yaw, pitch);
    }

    private static void move(ClientGameTestContext context, TestSingleplayerContext session,
                             double x, int y, double z, int yaw, int pitch) {
        session.getServer().runCommand(String.format(Locale.ROOT,
                "execute as @a in waterbucket_liminal:complex run tp @s %.2f %d %.2f %d %d",
                x, y, z, yaw, pitch));
        context.waitFor(client -> client.player != null && Math.abs(client.player.getX() - x) < .25
                && Math.abs(client.player.getZ() - z) < .25 && client.screen == null, 1200);
        context.waitTicks(32);
        session.getClientWorld().waitForChunksRender(false, 1200);
    }

    private static void arrival(ClientGameTestContext context) {
        context.waitFor(client -> client.player != null && client.level != null
                && client.level.dimension().equals(ComplexDimension.KEY) && client.player.getX() > 1024
                && client.level.getBlockState(client.player.blockPosition().below())
                    .is(LiminalBlocks.state(Surface.ARRIVAL).getBlock()), 1600);
    }
}
