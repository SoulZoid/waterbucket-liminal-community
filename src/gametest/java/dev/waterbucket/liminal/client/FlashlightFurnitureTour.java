package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.client.rendering.FlashlightLight;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.generation.Facing;
import dev.waterbucket.liminal.generation.RoomTemplate;
import dev.waterbucket.liminal.generation.Surface;
import dev.waterbucket.liminal.server.OfficeTestInspection;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Camera;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

final class FlashlightFurnitureTour {
    private FlashlightFurnitureTour() {}

    static void play(ClientGameTestContext context) {
        boolean benchmark = Boolean.getBoolean("waterbucket_liminal.flashlight_furniture_benchmark");
        context.getInput().resizeWindow(960, 540);
        try (var session = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && Atmosphere.status().depth() == 0
                    && FieldEquipment.floorView().contains(client.player.getX(), client.player.getZ())
                    && (!benchmark || FieldEquipment.floorView().seed() == 719), 1_200);
            var server = session.getServer();
            var room = server.computeOnServer(OfficeTestInspection::floor).rooms().stream()
                    .filter(candidate -> candidate.template() == RoomTemplate.RECEPTION).findFirst().orElseThrow();
            var view = context.computeOnClient(client -> FieldEquipment.floorView());
            int x = view.originX() + room.left() + 4;
            int z = view.originZ() + room.north();
            int y = Pocket.BASE_Y + 1;
            var desk = new BlockPos(x, y, z + 2);
            var chair = new BlockPos(x + 1, y, z + 2);
            server.runOnServer(instance -> {
                var player = instance.getPlayerList().getPlayers().getFirst();
                var world = player.serverLevel();
                OfficeTestInspection.darken(instance);
                for (int dx = -1; dx <= 4; dx++) for (int dz = 1; dz <= 8; dz++) {
                    var pos = new BlockPos(x + dx, y, z + dz);
                    world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                    world.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
                }
                for (int dx = -1; dx <= 0; dx++) {
                    world.setBlockAndUpdate(desk.east(dx), LiminalBlocks.state(Surface.RECEPTION, Facing.SOUTH));
                }
                world.setBlockAndUpdate(chair, LiminalBlocks.state(Surface.OFFICE_CHAIR, Facing.NORTH));
                player.teleportTo(x + .73, y, z + 7.8);
            });
            context.waitFor(client -> Atmosphere.status().mainsOffline() && client.player.getZ() < z + 8
                    && client.player.getZ() > z + 7 && client.level.getBlockState(desk)
                            .is(LiminalBlocks.state(Surface.RECEPTION).getBlock()), 1_200);
            session.getClientWorld().waitForChunksRender(1_200);
            if (benchmark) context.getInput().resizeWindow(1920, 1009);
            context.runOnClient(client -> {
                client.options.bobView().set(false);
                client.options.fov().set(65);
                if (benchmark) {
                    client.options.enableVsync().set(false);
                    client.options.framerateLimit().set(260);
                }
                client.player.lookAt(EntityAnchorArgument.Anchor.EYES, new Vec3(x + .73, y + .76, z + 2.75));
            });
            context.waitTicks(15);
            if (benchmark) FurnitureRenderBenchmark.sample(context, "off");
            Path off = context.takeScreenshot("flashlight-furniture-off");
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            context.waitFor(client -> Atmosphere.status().beam(), 100);
            context.waitTicks(18);
            if (benchmark) FurnitureRenderBenchmark.sample(context, "on");
            Path on = context.takeScreenshot("flashlight-furniture-on");
            var deskFace = new Vec3(x + .45, y + .74, z + 2.91);
            var chairFace = new Vec3(x + 1.52, y + .78, z + 2.84);
            var viewSample = context.computeOnClient(client -> {
                Camera camera = client.gameRenderer.getMainCamera();
                return new View(camera.getPosition(), new Vec3(camera.getLookVector()),
                        new Vec3(camera.getUpVector()), new Vec3(camera.getLeftVector()));
            });
            requireBrightened(off, on, viewSample, deskFace, chairFace);
            Vec3 lens = context.computeOnClient(client -> FlashlightLight.eye());
            Vec3 deskWall = wallPoint(lens, deskFace, z);
            Vec3 chairWall = wallPoint(lens, chairFace, z);
            // Both opaque shapes must interrupt a ray that would otherwise reach the same wall.
            double deskBlocked = context.computeOnClient(client -> FlashlightLight.detailedSurface(deskWall));
            double chairBlocked = context.computeOnClient(client -> FlashlightLight.detailedSurface(chairWall));
            if (deskBlocked > .001 || chairBlocked > .001) {
                throw new AssertionError("Desk or chair transmitted light to the wall: " + deskBlocked + " / " + chairBlocked);
            }
            server.runOnServer(instance -> {
                var level = instance.getPlayerList().getPlayers().getFirst().serverLevel();
                level.setBlockAndUpdate(desk, Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(chair, Blocks.AIR.defaultBlockState());
            });
            context.waitFor(client -> client.level.isEmptyBlock(desk) && client.level.isEmptyBlock(chair), 100);
            context.waitTicks(10);
            context.runOnClient(client -> System.out.println("FURNITURE_EXPOSED lens=" + FlashlightLight.eye()
                    + " energy=" + FlashlightLight.surfaceEnergy(deskWall) + "/" + FlashlightLight.surfaceEnergy(chairWall)
                    + " visibility=" + FlashlightLight.detailedVisibility(deskWall) + "/" + FlashlightLight.detailedVisibility(chairWall)
                    + " limited=" + FlashlightLight.raysLimited()));
            context.waitFor(client -> FlashlightLight.detailedSurface(deskWall) > .05
                    && FlashlightLight.detailedSurface(chairWall) > .05, 100);
            double deskClear = context.computeOnClient(client -> FlashlightLight.detailedSurface(deskWall));
            double chairClear = context.computeOnClient(client -> FlashlightLight.detailedSurface(chairWall));
            context.waitTicks(10);
            context.takeScreenshot("flashlight-furniture-wall-exposed");
            System.out.printf(java.util.Locale.ROOT,
                    "Furniture wall samples desk %.3f / %.3f and chair %.3f / %.3f (blocked / exposed)%n",
                    deskBlocked, deskClear, chairBlocked, chairClear);
        }
    }

    private record View(Vec3 eye, Vec3 forward, Vec3 up, Vec3 left) {}

    private static void requireBrightened(Path off, Path on, View view, Vec3 desk, Vec3 chair) {
        try {
            var dark = ImageIO.read(off.toFile());
            var lit = ImageIO.read(on.toFile());
            for (var face : new Vec3[]{desk, chair}) {
                Vec3 offset = face.subtract(view.eye());
                double pixels = dark.getHeight() / (2 * Math.tan(Math.toRadians(65) / 2) * offset.dot(view.forward()));
                int x = (int) Math.round(dark.getWidth() * .5 - offset.dot(view.left()) * pixels);
                int y = (int) Math.round(dark.getHeight() * .5 - offset.dot(view.up()) * pixels);
                double before = luminance(dark, x, y), after = luminance(lit, x, y);
                System.out.printf(java.util.Locale.ROOT, "Furniture pixels (%d, %d) %.1f off / %.1f on%n", x, y, before, after);
                if (after < before + 8) throw new AssertionError("Furniture did not visibly brighten at " + x + ", " + y);
            }
        } catch (IOException failure) {
            throw new AssertionError("Could not compare the flashlight screenshots", failure);
        }
    }

    private static double luminance(BufferedImage image, int x, int y) {
        int sum = 0;
        for (int dx = -5; dx <= 5; dx++) for (int dy = -5; dy <= 5; dy++) {
            int pixel = image.getRGB(x + dx, y + dy);
            sum += 3 * (pixel >> 16 & 255) + 6 * (pixel >> 8 & 255) + (pixel & 255);
        }
        return sum / 1210.0;
    }

    private static Vec3 wallPoint(Vec3 eye, Vec3 furniturePoint, int wallZ) {
        return eye.lerp(furniturePoint, (wallZ + 1.02 - eye.z) / (furniturePoint.z - eye.z));
    }
}
