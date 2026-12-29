package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.client.equipment.Camcorder;
import dev.waterbucket.liminal.client.equipment.PhysicalScreen;
import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.corruption.Corruption;
import dev.waterbucket.liminal.generation.Architect;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.generation.FloorPlan;
import dev.waterbucket.liminal.generation.RoomTemplate;
import dev.waterbucket.liminal.generation.Blueprint;
import dev.waterbucket.liminal.generation.Surface;
import dev.waterbucket.liminal.generation.OfficeObjective;
import dev.waterbucket.liminal.server.OfficeTestInspection;
import dev.waterbucket.liminal.survival.CameraMode;
import java.nio.file.Files;
import java.util.Properties;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Walks a public expedition and uses the normal Minecraft mouse and keyboard inputs. */
final class OfficeTour {
    private OfficeTour() {}

    static void play(ClientGameTestContext context) {
        if (Boolean.getBoolean("waterbucket_liminal.flashlight_motion")) {
            context.getInput().resizeWindow(960, 540);
            try (var session = context.worldBuilder().create()) {
                context.waitFor(client -> client.player != null && Atmosphere.status().depth() == 0
                        && !Atmosphere.status().mainsOffline()
                        && client.player.getX() >= 1024 && client.player.getY() >= Pocket.BASE_Y, 1_200);
                session.getClientWorld().waitForChunksRender(1_200);
                captureFlashlightMotion(context);
            }
            return;
        }
        var properties = new Properties();
        properties.setProperty("server-ip", "127.0.0.1");
        properties.setProperty("server-port", "25585");
        properties.setProperty("level-name", "office-tour-world");
        try (var server = context.worldBuilder().createServer(properties); var session = server.connect()) {
            context.getInput().resizeWindow(960, 540);
            context.waitFor(client -> client.player != null && Atmosphere.status().depth() == 0
                    && !Atmosphere.status().mainsOffline()
                    && client.player.getX() >= 1024 && client.player.getY() >= Pocket.BASE_Y, 1_200);
            session.getClientWorld().waitForChunksRender(1_200);
            var plan = server.computeOnServer(OfficeTestInspection::floor);
            var origin = context.computeOnClient(client -> client.player.blockPosition());
            System.out.println("Office seed " + plan.seed() + ", electrical room " + plan.objective().electrical());
            int x = origin.getX() - plan.rooms().get(plan.entry()).x();
            int z = origin.getZ() - plan.rooms().get(plan.entry()).z();
            var fixture = Blueprint.of(plan).occupied().stream()
                    .filter(voxel -> voxel.surface() == Surface.OFFICE_FIXTURE
                            && voxel.x() > plan.rooms().get(plan.objective().electrical()).left()
                            && voxel.x() < plan.rooms().get(plan.objective().electrical()).right()
                            && voxel.z() == plan.rooms().get(plan.objective().electrical()).z())
                    .findFirst().orElseThrow();
            var light = world(new OfficeObjective.Point(fixture.x(), fixture.y(), fixture.z()), x, z);
            context.runOnClient(client -> client.getToastManager().clear());
            context.waitTicks(12);
            context.takeScreenshot("office-powered-entry");
            context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            try {
                context.waitFor(client -> Atmosphere.status().beam(), 120);
                context.waitTicks(12);
                if (!context.computeOnClient(client -> Atmosphere.status().beam())) {
                    throw new AssertionError("Holding use repeated the flashlight toggle");
                }
            } finally {
                context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            }
            context.waitTicks(8);
            context.takeScreenshot("office-flashlight");
            ExpeditionClientTest.measureFrameTime(context, "Office flashlight");
            System.out.printf(java.util.Locale.ROOT, "Office entry average server tick %.2f ms%n",
                    server.computeOnServer(net.minecraft.server.MinecraftServer::getAverageTickTimeNanos) / 1_000_000.0);
            context.getInput().pressKey(GLFW.GLFW_KEY_E);
            context.waitFor(client -> client.screen instanceof PhysicalScreen, 30);
            context.waitTicks(24);
            context.takeScreenshot("office-equipment");
            context.getInput().pressKey(GLFW.GLFW_KEY_E);
            context.waitFor(client -> client.screen == null, 30);
            context.getInput().pressKey(GLFW.GLFW_KEY_2);
            context.waitFor(client -> Atmosphere.status().selectedSlot() == 1, 120);
            context.waitTicks(8);
            context.takeScreenshot("office-camcorder-rest");
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            context.waitFor(Camcorder::throughLens, 60);
            context.waitTicks(8);
            if (context.computeOnClient(Camcorder::lensZoom) < 1.15f) {
                throw new AssertionError("Raised camcorder did not reach its optical magnification");
            }
            context.takeScreenshot("office-camcorder-viewfinder");
            ExpeditionClientTest.cycleSensor(context);
            context.waitFor(client -> Atmosphere.status().cameraMode() == CameraMode.LOW_LIGHT, 120);
            ExpeditionClientTest.cycleSensor(context);
            context.waitFor(client -> Atmosphere.status().cameraMode() == CameraMode.INFRARED, 120);
            context.takeScreenshot("office-night-vision");
            context.getInput().pressKey(GLFW.GLFW_KEY_R);
            var frame = context.computeOnClient(client -> client.gameDirectory.toPath()
                    .resolve("camcorder/latest/002.png"));
            context.waitFor(client -> Files.isRegularFile(frame), 120);
            context.takeScreenshot("office-camcorder-recording");
            var lastFrame = frame.resolveSibling("024.png");
            context.waitFor(client -> Files.isRegularFile(lastFrame), 700);
            context.waitTicks(12);
            verifyClip(lastFrame);
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            context.waitFor(client -> !Camcorder.viewfinder(client)
                    && Atmosphere.status().cameraMode() == CameraMode.STANDARD, 120);
            context.waitFor(client -> Camcorder.lensZoom(client) == 1 && !Camcorder.hidesHands(client), 30);
            context.getInput().pressKey(GLFW.GLFW_KEY_1);
            context.waitFor(client -> Atmosphere.status().selectedSlot() == 0, 120);
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            context.waitFor(client -> Atmosphere.status().beam(), 120);

            for (int key : new int[]{GLFW.GLFW_KEY_2, GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_2, GLFW.GLFW_KEY_1}) {
                context.getInput().pressKey(key);
                context.waitTicks(2);
            }
            context.waitFor(client -> Atmosphere.status().selectedSlot() == 0, 60);
            if (!context.computeOnClient(client -> Atmosphere.status().beam())) {
                context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                context.waitFor(client -> Atmosphere.status().beam(), 120);
            }
            context.getInput().holdKey(GLFW.GLFW_KEY_LEFT_CONTROL);
            context.getInput().holdKey(GLFW.GLFW_KEY_W);
            try {
                context.waitFor(client -> client.player.isSprinting(), 20);
                context.waitTicks(5);
            } finally {
                context.getInput().releaseKey(GLFW.GLFW_KEY_W);
                context.getInput().releaseKey(GLFW.GLFW_KEY_LEFT_CONTROL);
            }
            context.getInput().holdKey(GLFW.GLFW_KEY_LEFT_SHIFT);
            try {
                context.waitFor(client -> client.player.isCrouching(), 30);
                context.waitTicks(8);
                context.takeScreenshot("office-flashlight-crouched");
            } finally {
                context.getInput().releaseKey(GLFW.GLFW_KEY_LEFT_SHIFT);
            }

            follow(context, plan, plan.entry(), plan.objective().electrical(), x, z);
            var breaker = plan.objective().control(plan, OfficeObjective.Control.BREAKER);
            var electrical = plan.rooms().get(plan.objective().electrical());
            walk(context, x + breaker.x() + .5, z + electrical.z() + .5);
            walk(context, x + breaker.x() + .5, z + breaker.z() + 2.3);
            context.waitFor(client -> client.level.getBlockState(light).hasProperty(BlockStateProperties.LIT)
                    && client.level.getBlockState(light).getValue(BlockStateProperties.LIT), 120);
            boolean beamBeforeBreaker = context.computeOnClient(client -> Atmosphere.status().beam());
            click(context, breaker, x, z);
            context.waitFor(client -> !Atmosphere.status().mainsOffline()
                    && client.level.getBlockState(light).getValue(BlockStateProperties.LIT), 120);
            context.waitTicks(12);
            if (beamBeforeBreaker != context.computeOnClient(client -> Atmosphere.status().beam())) {
                throw new AssertionError("Breaker interaction also toggled the flashlight");
            }
            context.takeScreenshot("office-breaker-powered");
            ExpeditionClientTest.measureFrameTime(context, "Office mains online");
            System.out.printf(java.util.Locale.ROOT, "Office mains average server tick %.2f ms%n",
                    server.computeOnServer(net.minecraft.server.MinecraftServer::getAverageTickTimeNanos) / 1_000_000.0);
            walk(context, x + breaker.x() + .5, z + electrical.z() + .5);
            walk(context, x + electrical.x() + .5, z + electrical.z() + .5);

            int currentRoom = electrical.id();
            for (var template : java.util.List.of(
                    RoomTemplate.RECEPTION,
                    RoomTemplate.OPEN_OFFICE,
                    RoomTemplate.CONFERENCE,
                    RoomTemplate.SERVICE_HALL)) {
                var room = plan.rooms().stream().filter(candidate -> candidate.template() == template)
                        .findFirst().orElseThrow();
                follow(context, plan, currentRoom, room.id(), x, z);
                int lookX = template == RoomTemplate.RECEPTION || template == RoomTemplate.SERVICE_HALL ? -4 : 5;
                int lookZ = template == RoomTemplate.CONFERENCE || template == RoomTemplate.SERVICE_HALL ? 4 : -4;
                context.runOnClient(client -> client.player.lookAt(EntityAnchorArgument.Anchor.EYES,
                        new Vec3(x + room.x() + lookX, Pocket.BASE_Y + 1.5, z + room.z() + lookZ)));
                context.waitTicks(12);
                context.takeScreenshot("office-furnished-" + template.name().toLowerCase(java.util.Locale.ROOT));
                currentRoom = room.id();
            }
            follow(context, plan, currentRoom, plan.exit(), x, z);
            var lobby = plan.rooms().get(plan.exit());
            walk(context, x + lobby.x() + 4.5, z + lobby.z() + .5);
            walk(context, x + lobby.x() + 4.5, z + lobby.z() + 1.2);
            click(context, plan.objective().control(plan, OfficeObjective.Control.CALL), x, z);
            var gate = plan.objective().doors(plan).getFirst();
            context.waitFor(client -> client.level.isEmptyBlock(world(gate, x, z)), 120);
            walk(context, x + lobby.x() + 4.5, z + lobby.z() + 4.5);
            var travel = plan.objective().control(plan, OfficeObjective.Control.TRAVEL);
            context.takeScreenshot("office-freight-cabin");
            click(context, travel, x, z);
            context.waitFor(client -> Atmosphere.status().depth() == 1 && !Atmosphere.status().mainsOffline(), 2_400);
            var entry = plan.rooms().get(plan.entry());
            var arrivalGate = OfficeObjective.doors(entry).getFirst();
            context.waitFor(client -> client.player.getZ() > z + 1024
                    && client.level.isEmptyBlock(world(arrivalGate, x, z + 1024)), 1_200);
            session.getClientWorld().waitForChunksRender(1_200);
            context.takeScreenshot("office-lift-arrival");
            walk(context, x + entry.x() + 4.5, z + 1024 + entry.z() + .5);
            System.out.println("Office expedition traversed through ordinary input; breaker, lift and destination verified.");
        }
    }

    private static void captureFlashlightMotion(ClientGameTestContext context) {
        context.runOnClient(client -> {
            client.options.fov().set(70);
            client.gui.getChat().clearMessages(false);
            client.getToastManager().clear();
        });
        context.waitFor(client -> Atmosphere.status().selectedSlot() == 0, 120);
        context.waitTicks(12);
        System.out.println("FLASHLIGHT_CAPTURE_START " + System.currentTimeMillis());
        context.takeScreenshot("flashlight-idle");
        context.waitTicks(35);
        var start = context.computeOnClient(client -> client.player.position());
        context.getInput().holdKey(GLFW.GLFW_KEY_W);
        try {
            context.waitFor(client -> client.player.position().distanceToSqr(start) > .16, 60);
            context.takeScreenshot("flashlight-walking");
            context.waitTicks(20);
        } finally {
            context.getInput().releaseKey(GLFW.GLFW_KEY_W);
        }
        context.waitTicks(12);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.waitFor(client -> Atmosphere.status().beam(), 120);
        context.waitTicks(16);
        context.takeScreenshot("flashlight-in-use");
        context.waitTicks(40);
        System.out.println("FLASHLIGHT_CAPTURE_END " + System.currentTimeMillis());
    }

    private static void verifyClip(java.nio.file.Path lastFrame) {
        try (var frames = Files.list(lastFrame.getParent())) {
            var capture = javax.imageio.ImageIO.read(lastFrame.toFile());
            var files = frames.filter(path -> path.getFileName().toString().endsWith(".png")).toList();
            if (capture == null || capture.getWidth() > 320 || capture.getHeight() > 180 || files.size() != 24) {
                throw new AssertionError("Camcorder frame sequence has the wrong size or resolution");
            }
            long bytes = 0;
            for (var file : files) bytes += Files.size(file);
            System.out.println("Camcorder saved " + files.size() + " frames, " + bytes + " bytes total.");
        } catch (java.io.IOException failure) {
            throw new AssertionError("Could not inspect the captured clip", failure);
        }
    }

    static void playGroup(ClientGameTestContext context, boolean leader, String peer, String reconnectAddress) {
        var view = context.computeOnClient(client -> FieldEquipment.floorView());
        int x = view.originX(), z = view.originZ();
        var plan = new Architect(Corruption.DEFAULT, AnomalyPolicy.DEFAULT).office(view.seed(), view.depth(), null, null);
        var objective = plan.objective();
        var lobby = plan.rooms().get(plan.exit());
        var gate = world(objective.doors(plan).getFirst(), x, z);
        var travel = objective.control(plan, OfficeObjective.Control.TRAVEL);
        double lobbyX = x + lobby.x(), lobbyZ = z + lobby.z();
        int selected = context.computeOnClient(client -> Atmosphere.status().selectedSlot());
        if (leader) {
            follow(context, plan, plan.entry(), plan.exit(), x, z);
            walk(context, lobbyX + 4.5, lobbyZ + .5);
            walk(context, lobbyX + 4.5, lobbyZ + 1.2);
            click(context, objective.control(plan, OfficeObjective.Control.CALL), x, z);
            context.waitFor(client -> client.level.isEmptyBlock(gate), 120);
            walk(context, lobbyX + 4.5, lobbyZ + 4.5);
            click(context, travel, x, z);
            context.waitTicks(15);
            assertDoorsOpen(context, gate, "The lift departed before the guest boarded");
            context.waitFor(client -> teammateInCabin(client, peer, plan, x, z), 1_200);
            context.waitFor(client -> !teammateInCabin(client, peer, plan, x, z), 200);
            click(context, travel, x, z);
            context.waitTicks(15);
            assertDoorsOpen(context, gate, "The lift departed after the guest got out");
            // Keep the second rider clear of the leader's sightline to the panel.
            context.waitFor(client -> client.level.players().stream().anyMatch(rider ->
                    rider.getGameProfile().getName().equals(peer) && rider.getZ() > lobbyZ + 5.25
                            && objective.inCabin(plan, rider.getX() - x, rider.getY() - Pocket.BASE_Y, rider.getZ() - z)), 300);
            context.runOnClient(client -> client.level.players().stream()
                    .filter(rider -> rider.getGameProfile().getName().equals(peer)).findFirst()
                    .ifPresent(rider -> client.player.lookAt(EntityAnchorArgument.Anchor.EYES, rider.getEyePosition())));
            context.waitTicks(3);
            context.takeScreenshot("office-two-riders");
            context.waitTicks(30);
            for (int attempt = 0; attempt < 3; attempt++) {
                if (!context.computeOnClient(client -> client.level.isEmptyBlock(gate))) break;
                click(context, travel, x, z);
                context.waitTicks(12);
            }
            if (context.computeOnClient(client -> Atmosphere.status().depth() == 0 && client.level.isEmptyBlock(gate))) {
                throw new AssertionError("The freight lift did not depart with both riders aboard");
            }
            System.out.println("Lift held for a late rider and for a rider who stepped out.");
        } else {
            context.waitFor(client -> !Atmosphere.status().mainsOffline(), 120);
            var entry = plan.rooms().get(plan.entry());
            walk(context, x + entry.x() + .5, z + entry.z() + .5);
            follow(context, plan, plan.entry(), plan.exit(), x, z);
            walk(context, lobbyX + 5.5, lobbyZ + .5);
            walk(context, lobbyX + 5.5, lobbyZ + 1.2);
            context.waitFor(client -> teammateInCabin(client, peer, plan, x, z), 400);
            context.waitTicks(120);
            walk(context, lobbyX + 5.5, lobbyZ + 4.5);
            context.waitTicks(30);
            walk(context, lobbyX + 5.5, lobbyZ + 1.2);
            context.waitTicks(120);
            walk(context, lobbyX + 5.5, lobbyZ + 5.8);
            if (reconnectAddress != null) {
                context.waitFor(client -> Atmosphere.status().depth() == 0 && !client.level.isEmptyBlock(gate), 300);
                context.runOnClient(client -> client.disconnect(new TitleScreen()));
                context.waitFor(client -> client.level == null && client.getConnection() == null);
                ExpeditionClientTest.connect(context, reconnectAddress);
                System.out.println("Guest disconnected after the old cabin doors had closed.");
            }
        }
        context.waitFor(client -> Atmosphere.status().depth() == 1 && !Atmosphere.status().liftArrival()
                && client.level.players().stream().anyMatch(player -> player.getGameProfile().getName().equals(peer)), 2_400);
        if (context.computeOnClient(client -> Atmosphere.status().selectedSlot()) != selected) {
            throw new AssertionError("Field selection changed during freight travel");
        }
        context.takeScreenshot("office-two-rider-arrival");
        System.out.println("Both riders and their selected equipment reached depth one.");
        context.waitTicks(30);
    }

    private static boolean teammateInCabin(net.minecraft.client.Minecraft client, String peer,
                                           FloorPlan plan, int x, int z) {
        return client.level.players().stream().anyMatch(player -> player.getGameProfile().getName().equals(peer)
                && plan.objective().inCabin(plan, player.getX() - x, player.getY() - Pocket.BASE_Y, player.getZ() - z));
    }

    private static void assertDoorsOpen(ClientGameTestContext context, BlockPos gate, String failure) {
        if (!context.computeOnClient(client -> client.level.isEmptyBlock(gate))) throw new AssertionError(failure);
    }

    private static void follow(ClientGameTestContext context, FloorPlan plan, int from, int to, int x, int z) {
        while (from != to) {
            var start = plan.rooms().get(from);
            int edge = switch (plan.objective().direction(plan, from, to)) {
                case "NORTH" -> -4;
                case "SOUTH" -> 4;
                case "WEST" -> -1;
                case "EAST" -> 1;
                default -> throw new AssertionError("Invalid route");
            };
            from += edge;
            var destination = plan.rooms().get(from);
            // Frames occupy two blocks across the opening, starting at the room axis.
            double offsetX = Math.abs(edge) == 4 ? 1 : .5;
            double offsetZ = Math.abs(edge) == 1 ? 1 : .5;
            walk(context, x + start.x() + offsetX, z + start.z() + offsetZ);
            walk(context, x + destination.x() + offsetX, z + destination.z() + offsetZ);
        }
    }

    static void walk(ClientGameTestContext context, double x, double z) {
        context.getInput().holdKey(GLFW.GLFW_KEY_W);
        try {
            for (int elapsed = 0; elapsed < 960;) {
                double distance = context.computeOnClient(client ->
                        Math.hypot(client.player.getX() - x, client.player.getZ() - z));
                if (distance < .22) return;
                context.runOnClient(client -> client.player.lookAt(EntityAnchorArgument.Anchor.EYES,
                        new Vec3(x, client.player.getEyeY(), z)));
                int step = distance > 2 ? 8 : 1;
                context.waitTicks(step);
                elapsed += step;
            }
            var pos = context.computeOnClient(client -> client.player.position());
            throw new AssertionError("Could not walk from " + pos + " to " + x + ", " + z);
        } finally {
            context.getInput().releaseKey(GLFW.GLFW_KEY_W);
            context.waitTicks(4);
        }
    }

    private static void click(ClientGameTestContext context, OfficeObjective.Point control, int x, int z) {
        BlockPos pos = world(control, x, z);
        context.runOnClient(client -> client.player.lookAt(EntityAnchorArgument.Anchor.EYES,
                new Vec3(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .04)));
        context.waitFor(client -> FieldEquipment.target(client) != null && pos.equals(FieldEquipment.target(client).block()), 30);
        context.waitTicks(5);
        context.takeScreenshot("office-panel-" + control.x() + "-" + control.z());
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
    }

    private static BlockPos world(OfficeObjective.Point point, int x, int z) {
        return new BlockPos(x + point.x(), Pocket.BASE_Y + point.y(), z + point.z());
    }
}
