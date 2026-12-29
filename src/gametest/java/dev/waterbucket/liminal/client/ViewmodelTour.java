package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.benchmark.Benchmark;
import dev.waterbucket.liminal.client.equipment.ViewmodelLab;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;

final class ViewmodelTour {
    private static final String IN_LAB = "execute in waterbucket_liminal:benchmark run ";

    private ViewmodelTour() {}

    static void capture(ClientGameTestContext context) {
        context.getInput().resizeWindow(960, 540);
        try (var session = context.worldBuilder().create()) {
            var server = session.getServer();
            context.waitFor(client -> client.player != null && client.player.getX() > 1024, 1_200);
            server.runCommand("execute as @a run liminal dev benchmark 4");
            context.waitFor(client -> client.level != null && client.level.dimension().equals(Benchmark.KEY), 300);
            server.runCommand(IN_LAB + "forceload add 104 104 120 120");
            context.waitTicks(20);
            server.runCommand(IN_LAB + "fill 104 64 104 116 64 120 smooth_stone");
            server.runCommand(IN_LAB + "fill 104 65 120 116 70 120 gray_concrete");
            server.runCommand(IN_LAB + "fill 116 65 105 116 70 119 gray_concrete");
            server.runCommand(IN_LAB + "fill 104 65 105 104 70 119 light_gray_concrete");
            server.runCommand(IN_LAB + "fill 104 70 104 116 70 120 gray_concrete");
            server.runCommand(IN_LAB + "fill 104 65 104 116 70 104 gray_concrete");
            server.runCommand(IN_LAB + "setblock 116 66 116 lever[face=wall,facing=west]");
            server.runCommand(IN_LAB + "setblock 114 65 120 iron_door[facing=north,half=lower]");
            server.runCommand(IN_LAB + "setblock 114 66 120 iron_door[facing=north,half=upper]");
            server.runCommand(IN_LAB + "fill 106 65 115 108 65 115 smooth_stone_slab[type=top]");
            server.runCommand(IN_LAB + "summon item_display 106.5 66.07 115.5 {item:{id:\"waterbucket_liminal:field_flashlight\",count:1},item_display:\"fixed\"}");
            server.runCommand(IN_LAB + "summon item_display 108.5 66.07 115.5 {item:{id:\"waterbucket_liminal:field_camera\",count:1},item_display:\"fixed\"}");
            server.runCommand(IN_LAB + "fill 107 69 108 113 69 114 sea_lantern");
            server.runCommand(IN_LAB + "tp @a 110.5 65 111.5 0 0");
            context.waitFor(client -> client.player.getX() > 109 && client.player.getX() < 112, 300);
            session.getClientWorld().waitForChunksRender(600);
            context.waitFor(client -> client.level.getBlockState(new BlockPos(110, 64, 111)).is(Blocks.SMOOTH_STONE)
                    && client.level.getBlockState(new BlockPos(110, 69, 111)).is(Blocks.SEA_LANTERN), 200);
            context.runOnClient(client -> {
                client.gui.getChat().clearMessages(false);
                client.getToastManager().clear();
            });
            if (Boolean.getBoolean("waterbucket_liminal.flashlight_tour")) {
                captureFlashlight(context);
                return;
            }
            turntable(context, -1, "empty");
            if (!Boolean.getBoolean("waterbucket_liminal.viewmodel_empty")) {
                turntable(context, 0, "flashlight");
                turntable(context, 1, "camcorder");
                context.runOnClient(client -> ViewmodelLab.inspect(1, 0, 0, .77f));
                context.waitTicks(8);
                context.takeScreenshot("rig-camcorder-raised");
                context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                context.runOnClient(client -> ViewmodelLab.inspect(0, 0, 0, 1));
                context.waitTicks(8);
                context.takeScreenshot("rig-flashlight-active");
                context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                profile(context, -2, "Lab without viewmodel");
                profile(context, -1, "Lab empty hand");
                profile(context, 0, "Lab flashlight");
                profile(context, 1, "Lab camcorder");
                context.runOnClient(client -> {
                    ViewmodelLab.skin(PlayerSkin.Model.WIDE);
                    client.options.fov().set(55);
                });
                view(context, 0, 0, 0, "standard-skin-narrow-fov");
                context.runOnClient(client -> {
                    ViewmodelLab.skin(PlayerSkin.Model.SLIM);
                    client.options.fov().set(95);
                });
                context.getInput().resizeWindow(1200, 500);
                view(context, 0, 0, 0, "slim-skin-wide-fov");
                server.runCommand(IN_LAB + "fill 107 69 108 113 69 114 air");
                server.runCommand(IN_LAB + "setblock 112 69 113 redstone_torch");
                context.waitTicks(30);
                view(context, 0, 0, 0, "dim");
                server.runCommand(IN_LAB + "setblock 112 69 113 air");
                context.waitTicks(30);
                view(context, 1, 0, 0, "dark");
                context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                context.runOnClient(client -> ViewmodelLab.inspect(0, 0, 0, 1));
                context.waitTicks(8);
                context.takeScreenshot("rig-dark-beam");
            }
        }
    }

    private static void profile(ClientGameTestContext context, int slot, String label) {
        context.runOnClient(client -> ViewmodelLab.inspect(slot, 0, 0));
        context.waitTicks(15);
        ExpeditionClientTest.measureFrameTime(context, label);
        System.out.println(label + " CPU time: " + context.computeOnClient(client -> ViewmodelLab.timings()));
    }

    private static void turntable(ClientGameTestContext context, int slot, String name) {
        view(context, slot, 0, 0, name + "-first-person");
        view(context, slot, 75, -14, name + "-side");
        view(context, slot, 155, 10, name + "-front");
        view(context, slot, 8, 72, name + "-palm");
    }

    private static void view(ClientGameTestContext context, int slot, float yaw, float pitch, String name) {
        context.runOnClient(client -> ViewmodelLab.inspect(slot, yaw, pitch));
        context.waitTicks(8);
        context.takeScreenshot("rig-" + name);
    }

    private static void captureFlashlight(ClientGameTestContext context) {
        context.runOnClient(client -> {
            ViewmodelLab.skin(PlayerSkin.Model.WIDE, "alex");
            client.options.fov().set(70);
        });
        view(context, -1, 0, 0, 0, "empty");
        view(context, 0, 0, 0, -1, "wide-low");
        view(context, 0, 0, 0, 0, "wide-exploration");
        view(context, 0, 0, 0, 1, "wide-compact");
        view(context, 0, 65, -18, 0, "wide-side");
        view(context, 0, -75, 24, 0, "wide-inside");
        view(context, 0, 155, 12, 0, "wide-front");
        context.runOnClient(client -> ViewmodelLab.skin(PlayerSkin.Model.SLIM, "efe"));
        view(context, 0, 0, 0, 0, "slim-exploration");
        view(context, 0, -75, 24, 0, "slim-inside");
    }

    private static void view(ClientGameTestContext context, int slot, float yaw, float pitch,
                             float carry, String name) {
        context.runOnClient(client -> ViewmodelLab.inspectCarry(slot, yaw, pitch, carry));
        context.waitTicks(8);
        context.takeScreenshot("grip-" + name);
    }
}
