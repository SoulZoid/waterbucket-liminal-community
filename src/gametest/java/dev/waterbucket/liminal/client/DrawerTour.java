package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.equipment.PhysicalClient;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.foundation.Drawer;
import dev.waterbucket.liminal.foundation.DrawerLoot;
import dev.waterbucket.liminal.foundation.Interactive;
import dev.waterbucket.liminal.foundation.FurnitureInstance;
import dev.waterbucket.liminal.foundation.SharedFurniture;
import dev.waterbucket.liminal.generation.FloorPlan;
import dev.waterbucket.liminal.generation.RoomTemplate;
import dev.waterbucket.liminal.interaction.FieldTarget;
import dev.waterbucket.liminal.survival.PhysicalKit;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

final class DrawerTour {
    private DrawerTour() {}

    private static FurnitureInstance cabinet(Minecraft client, BlockPos pos) {
        return SharedFurniture.at(client.level, pos).stream().filter(piece -> Drawer.count(piece) == 2)
                .findFirst().orElse(null);
    }

    private static void verifyWheel(ClientGameTestContext context,
            dev.waterbucket.liminal.client.equipment.PhysicalTestInspection before) {
        var after = context.computeOnClient(client ->
                dev.waterbucket.liminal.client.equipment.PhysicalTestInspection.read(client.player.getId()));
        if (!java.util.Arrays.equals(before.ids(), after.ids()))
            throw new AssertionError("Wheel changed physical slot ownership");
    }

    private static long cells(Minecraft client) {
        return java.util.Arrays.stream(PhysicalClient.slots(client.player.getId())).filter(t -> t == PhysicalKit.CELL).count();
    }

    static BlockPos play(ClientGameTestContext context, TestServerContext server, FloorPlan floor, Pocket pocket) {
        var print = floor.rooms().stream().filter(room -> room.template() == RoomTemplate.PRINT_ROOM).findFirst().orElseThrow();
        var anchor = new BlockPos(pocket.x() + print.left() + 4, Pocket.BASE_Y + 1, pocket.z() + print.north() + 2);
        var loaded = server.computeOnServer(mc -> {
            var level = mc.getLevel(dev.waterbucket.liminal.dimension.ComplexDimension.KEY);
            for (int i = 0; i < 3; i++) {
                var pos = anchor.east(i);
                if (!LiftVisualTour.ACCEPTANCE) level.getChunkAt(pos);
                for (var cabinet : SharedFurniture.at(level, pos)) {
                    if (Drawer.count(cabinet)==2 && (DrawerLoot.present(cabinet, 1) || DrawerLoot.present(cabinet, 2))) return cabinet;
                }
            }
            throw new AssertionError("No stocked Print tray");
        });
        int row = DrawerLoot.present(loaded, 1) ? 1 : 2;
        var pos = loaded.anchor();
        var stand = loaded.transform(.23, 0, 1.55);
        if (LiftVisualTour.ACCEPTANCE) {
            var door = floor.architecture().primary(print.id());
            double aisle = pocket.x() + door.x() + 1;
            OfficeTour.walk(context, aisle, stand.z + .55);
            OfficeTour.walk(context, stand.x, stand.z + .55);
            OfficeTour.walk(context, stand.x, stand.z);
            context.waitFor(client -> client.levelRenderer.isSectionCompiled(pos) && cabinet(client, pos) != null, 900);
        } else {
            server.runCommand("execute in waterbucket_liminal:complex run tp @a " + stand.x + " " + stand.y + " " + stand.z);
            context.waitFor(client -> client.player.position().distanceToSqr(stand) < .03
                    && client.levelRenderer.isSectionCompiled(pos) && cabinet(client, pos) != null, 900);
        }
        var pull = loaded.transform(.23, Drawer.base(loaded, row) + .173, .687);
        LiftVisualTour.look(context, pull);
        context.waitTicks(24);
        context.takeScreenshot("cabinet-shut");
        LiftVisualTour.click(context, pos, pull);
        context.waitFor(client -> {
            var piece = cabinet(client, pos);
            return piece != null && Drawer.row(piece) == row && !Drawer.moving(piece) && Drawer.extension(piece) > .44;
        }, 200);
        var open = context.computeOnClient(client -> cabinet(client, pos));
        LiftVisualTour.look(context, DrawerLoot.center(open, row));
        context.waitTicks(26);
        context.takeScreenshot("tray-open");
        context.waitFor(client -> FieldEquipment.target(client) != null
                && FieldEquipment.target(client).kind() == FieldTarget.Kind.CELL, 120);
        long before = context.computeOnClient(DrawerTour::cells);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.waitFor(client -> cells(client) == before + 1 && !DrawerLoot.present(cabinet(client, pos), row), 180);
        context.waitTicks(25);
        context.takeScreenshot("tray-collected");
        System.out.println("DRAWER_CARRY_OK row=" + row + " cellsBefore=" + before);
        if (LiftVisualTour.ACCEPTANCE) {
            LiftVisualTour.look(context, stand.add(0, 1.45, -2));
            context.waitTicks(10);
            context.getInput().pressKey(GLFW.GLFW_KEY_E);
            context.waitFor(client -> client.screen instanceof dev.waterbucket.liminal.client.equipment.PhysicalScreen, 80);
            context.waitTicks(24);
            context.takeScreenshot("carry-loot");
            var wheelBefore = context.computeOnClient(client ->
                    dev.waterbucket.liminal.client.equipment.PhysicalTestInspection.read(client.player.getId()));
            context.getInput().scroll(1);
            context.waitTicks(6);
            verifyWheel(context, wheelBefore);
            int cell = context.computeOnClient(client -> {
                int[] slots = PhysicalClient.slots(client.player.getId());
                for (int i = 0; i < PhysicalKit.CARGO; i++) if (slots[i] == PhysicalKit.CELL) return i;
                throw new AssertionError("No accessible cell");
            });
            PhysicalTour.cursorAt(context, cell);
            context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
            try {
                context.waitTicks(4);
                context.getInput().moveCursor(90, -40);
                context.waitTicks(10);
                context.takeScreenshot("carry-cell-drag");
            } finally {
                context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
            }
            context.waitTicks(8);
            if (context.computeOnClient(DrawerTour::cells) != before + 1)
                throw new AssertionError("Lost cell during Carry inspection");
            context.getInput().pressKey(GLFW.GLFW_KEY_E);
            context.waitFor(client -> client.screen == null, 80);
            var closing = context.computeOnClient(client ->
                    dev.waterbucket.liminal.client.equipment.PhysicalTestInspection.read(client.player.getId()));
            context.getInput().scroll(-1);
            context.waitTicks(12);
            verifyWheel(context, closing);
            System.out.println("CARRY_WHEEL_OK");
            OfficeTour.walk(context, pocket.x() + floor.architecture().primary(print.id()).x() + 1, stand.z + .55);
        } else if (Interactive.CATALOG.containsKey("cabinet")) exchange(context,server,anchor,before+1);
        return pos;
    }

    /** Diagnostic positioning only. Transfers use the normal input and server ray. */
    private static void exchange(ClientGameTestContext context, TestServerContext server, BlockPos anchor, long count) {
        var leaf = server.computeOnServer(mc -> {
            var level = mc.getLevel(dev.waterbucket.liminal.dimension.ComplexDimension.KEY);
            for (int i=0;i<3;i++) {
                for (var member : SharedFurniture.at(level,anchor.east(i))) {
                    if (Interactive.tray(member) && !DrawerLoot.present(member,1)) return member;
                }
            }
            throw new AssertionError("Missing empty Foundry tray");
        });
        var pos = leaf.anchor();
        var stand = leaf.position().add(.23,0,1.35);
        server.runCommand("execute in waterbucket_liminal:complex run tp @a "+stand.x+" "+stand.y+" "+stand.z);
        java.util.function.Function<Minecraft,FurnitureInstance> current = client ->
                SharedFurniture.at(client.level,pos).stream().filter(m -> m.id().equals(leaf.id())).findFirst().orElse(null);
        context.waitFor(client -> client.player.position().distanceToSqr(stand)<.03 && current.apply(client)!=null,400);
        var pull = Interactive.anchor(leaf,"storage").add(0,.038,.283);
        LiftVisualTour.click(context,pos,pull);
        context.waitFor(client -> current.apply(client)!=null && Interactive.openTray(current.apply(client)),180);
        var open = context.computeOnClient(current::apply);
        LiftVisualTour.look(context,Interactive.anchor(open,"storage"));
        context.waitTicks(15);
        context.waitFor(client -> FieldEquipment.target(client)!=null
                && FieldEquipment.target(client).kind()==FieldTarget.Kind.TRAY,100);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.waitFor(client -> cells(client)==count-1 && DrawerLoot.present(current.apply(client),1),180);
        LiftVisualTour.look(context,DrawerLoot.center(open,1));
        context.waitTicks(24);
        context.takeScreenshot("foundry-returned-cell");
        context.waitFor(client -> FieldEquipment.target(client)!=null
                && FieldEquipment.target(client).kind()==FieldTarget.Kind.CELL,100);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.waitFor(client -> cells(client)==count && !DrawerLoot.present(current.apply(client),1),180);
        context.waitTicks(15);
        LiftVisualTour.click(context,pos,Interactive.anchor(open,"storage").add(0,.038,.283));
        context.waitFor(client -> Interactive.anchor(current.apply(client),"storage")
                .distanceToSqr(Interactive.anchor(leaf,"storage"))<1e-9,180);
        System.out.println("FOUNDRY_CARRY_RETURN_AND_RECLAIM_OK");
    }

    static void verify(ClientGameTestContext context, TestServerContext server, BlockPos pos) {
        server.runCommand("execute in waterbucket_liminal:complex run tp @a " + (pos.getX() + .23)
                + " " + pos.getY() + " " + (pos.getZ() + 1.55));
        context.waitFor(client -> client.player.position().distanceToSqr(pos.getX() + .23, pos.getY(), pos.getZ() + 1.55) < .1, 200);
        LiftVisualTour.look(context, Vec3.atCenterOf(pos));
        context.waitFor(client -> cabinet(client, pos) != null, 600);
        context.waitFor(client -> client.levelRenderer.isSectionCompiled(pos), 600);
        var piece = context.computeOnClient(client -> cabinet(client, pos));
        int row = Drawer.row(piece);
        if (row == 0 || DrawerLoot.present(piece, row)) throw new AssertionError("Tray did not survive reload");
        var pull = piece.transform(.23, Drawer.base(piece, row) + .173, .687 + Drawer.extension(piece));
        LiftVisualTour.click(context, BlockPos.containing(pull), pull);
        context.waitFor(client -> Drawer.row(cabinet(client, pos)) == 0, 200);
        System.out.println("DRAWER_RELOAD_AND_CLOSE_OK");
    }
}
