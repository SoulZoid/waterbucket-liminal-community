package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.corruption.Corruption;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.foundation.FurnitureInstance;
import dev.waterbucket.liminal.foundation.OfficeFurniture;
import dev.waterbucket.liminal.foundation.SharedFurniture;
import dev.waterbucket.liminal.generation.Architect;
import dev.waterbucket.liminal.generation.Blueprint;
import dev.waterbucket.liminal.generation.OfficeArchitecture;
import dev.waterbucket.liminal.generation.RoomTemplate;
import dev.waterbucket.liminal.generation.Surface;
import java.util.Comparator;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.world.phys.Vec3;

/** Joins a fresh dedicated server and captures its ordinary join-generated expedition. */
final class StandardMeridianCapture {
    private static final String DESK = "meridian_series_140_desk_optimized";
    private static final Set<String> WORKSTATION = Set.of(DESK, "meridian_m17_crt_optimized",
            "meridian_task_210_chair_optimized", "meridian_m420_tower", "meridian_k104_keyboard",
            "meridian_m2_mouse", "meridian_p140_panel_150", "meridian_p140_panel_120",
            "meridian_p140_corner_post", "meridian_crt_power_cable", "meridian_tower_power_cable");

    private StandardMeridianCapture() {}

    static void verifyReceptionSync(ClientGameTestContext context, String role) {
        var view = context.computeOnClient(client -> FieldEquipment.floorView());
        if (view.geometry() != OfficeArchitecture.VERSION) throw new AssertionError("Expected a current office floor");
        var floor = new Architect(Corruption.DEFAULT, AnomalyPolicy.DEFAULT)
                .commercialOffice(view.seed(), view.depth(), null, null);
        var pocket = new Pocket(view.originX() / 1024 - 1, view.originZ() / 1024 - 1);
        var entry = floor.rooms().get(floor.entry());
        var predicted = OfficeFurniture.plan(floor, Blueprint.of(floor), pocket);
        var desk = predicted.values().stream().flatMap(java.util.Collection::stream).distinct()
                .filter(member -> member.model().asset().id().equals(DESK)
                        && member.position().x > view.originX() + entry.left()
                        && member.position().x < view.originX() + entry.right()
                        && member.position().z > view.originZ() + entry.north()
                        && member.position().z < view.originZ() + entry.south())
                .findFirst().orElseThrow();
        var cell = predicted.get(desk.anchor());
        context.waitFor(client -> client.level != null && SharedFurniture.at(client.level, desk.anchor()).equals(cell), 900);
        System.out.printf("OFFICE_SYNC role=%s expedition=%s seed=%d desk=%s position=%s turn=%d cellMembers=%d%n",
                role, view.expedition(), view.seed(), desk.id(), desk.position(), desk.turn(), cell.size());
        if (Boolean.getBoolean("waterbucket_liminal.office_door_sync_probe")) {
            var openOffice = floor.rooms().stream().filter(room -> room.template() == RoomTemplate.OPEN_OFFICE)
                    .findFirst().orElseThrow();
            var port = floor.architecture().primary(openOffice.id());
            double x = view.originX() + port.x() + 1;
            double z = view.originZ() + port.z() + .5;
            int y = Pocket.BASE_Y + 1;
            var door = predicted.values().stream().flatMap(java.util.Collection::stream)
                    .filter(SharedFurniture::isOperableOfficeDoor)
                    .filter(piece -> Math.abs(piece.components().getDoubleOr("frame_z", 0) - z) < .01
                            && Math.abs(piece.renderBounds().getCenter().x - x) < .25)
                    .findFirst().orElseThrow();
            var doorCell = net.minecraft.core.BlockPos.containing(x, y + 1, z);
            System.out.printf(java.util.Locale.ROOT, "OFFICE_DOOR_SYNC_TARGET %s %.2f %d %.2f%n", role, x, y,
                    z + (role.equals("Leader") ? 1.35 : 3.25));
            context.waitFor(client -> Math.abs(client.player.getX() - x) < .45
                    && Math.abs(client.player.getZ() - z) < 4
                    && SharedFurniture.at(client.level, doorCell).stream().anyMatch(member -> member.id().equals(door.id())), 1200);
            if (role.equals("Leader")) {
                context.waitTicks(30);
                CommercialOfficeTour.operate(context, door, false);
                context.waitTicks(45);
                CommercialOfficeTour.operate(context, door, true);
            } else {
                context.waitFor(client -> SharedFurniture.at(client.level, doorCell).stream()
                        .anyMatch(member -> member.id().equals(door.id()) && !SharedFurniture.isOpenOfficeDoor(member)
                                && !dev.waterbucket.liminal.foundation.OfficeDoor.intermediate(member)), 600);
                context.waitFor(client -> SharedFurniture.at(client.level, doorCell).stream()
                        .anyMatch(member -> member.id().equals(door.id()) && SharedFurniture.isOpenOfficeDoor(member)), 600);
            }
            System.out.printf("OFFICE_DOOR_SYNC role=%s door=%s observed=closed,open%n", role, door.id());
        }
    }

    static void play(ClientGameTestContext context, String address) {
        context.getInput().resizeWindow(1280, 720);
        ExpeditionClientTest.connect(context, address);
        context.waitFor(client -> client.player != null && client.level != null
                && FieldEquipment.floorView().geometry() == OfficeArchitecture.VERSION
                && client.level.getBlockState(client.player.blockPosition().below())
                    .equals(LiminalBlocks.state(Surface.ARRIVAL)), 2400);
        var view = context.computeOnClient(client -> FieldEquipment.floorView());
        var floor = new Architect(Corruption.DEFAULT, AnomalyPolicy.DEFAULT)
                .commercialOffice(view.seed(), view.depth(), null, null);
        var office = floor.rooms().stream().filter(room -> room.template() == RoomTemplate.OPEN_OFFICE)
                .findFirst().orElseThrow();
        var arrival = floor.rooms().get(floor.entry());
        var entryPort = floor.architecture().primary(arrival.id());
        var port = floor.architecture().primary(office.id());
        int x0 = view.originX(), z0 = view.originZ();
        var pocket = new Pocket(x0 / 1024 - 1, z0 / 1024 - 1);
        var main = floor.architecture().halls().getFirst();
        double spineZ = z0 + (main.north() + main.south()) / 2.0 + .5;
        double aisleX = x0 + port.x() + 1;
        double doorwayZ = z0 + port.z() - 1.6;

        OfficeTour.walk(context, x0 + entryPort.x() + 1, z0 + arrival.z() + .5);
        OfficeTour.walk(context, x0 + entryPort.x() + 1, spineZ);
        double x = x0 + entryPort.x() + 1;
        while (Math.abs(aisleX - x) > 20) {
            x += Math.copySign(16, aisleX - x);
            OfficeTour.walk(context, x, spineZ);
        }
        OfficeTour.walk(context, aisleX, spineZ);
        OfficeTour.walk(context, aisleX, doorwayZ);

        var predicted = OfficeFurniture.plan(floor, Blueprint.of(floor), pocket);
        var desks = predicted.values().stream().flatMap(java.util.Collection::stream).distinct()
                .filter(member -> member.model().asset().id().equals(DESK) && member.turn() == 0
                        && member.position().x > x0 + office.left() && member.position().x < x0 + office.right()
                        && member.position().z > z0 + office.north() && member.position().z < z0 + office.south())
                .sorted(Comparator.comparingDouble((FurnitureInstance member) -> Math.abs(member.position().x - aisleX)
                        + Math.abs(member.position().z - doorwayZ) * .12)).toList();
        if (desks.size() < 2) throw new AssertionError("The procedure did not plan multiple Meridian workstations");
        var desk = desks.getFirst();
        double cameraZ = Math.min(doorwayZ, desk.position().z + 3.1);
        OfficeTour.walk(context, aisleX, cameraZ);
        context.waitFor(client -> SharedFurniture.at(client.level, desk.anchor()).stream()
                .anyMatch(member -> member.id().equals(desk.id())), 900);
        long deskCount = context.computeOnClient(client -> desks.stream().filter(member -> SharedFurniture.at(client.level,
                member.anchor()).stream().anyMatch(actual -> actual.id().equals(member.id()))).count());
        var modelIds = context.computeOnClient(client -> predicted.keySet().stream()
                .filter(cell -> Math.abs(cell.getX() - aisleX) < 22 && Math.abs(cell.getZ() - cameraZ) < 14)
                .flatMap(cell -> SharedFurniture.at(client.level, cell).stream())
                .map(member -> member.model().asset().id()).collect(java.util.stream.Collectors.toSet()));
        if (deskCount < 2 || !modelIds.containsAll(WORKSTATION)) {
            throw new AssertionError("Incomplete normal expedition furniture snapshot: " + modelIds);
        }
        context.runOnClient(client -> {
            client.getToastManager().clear();
            client.player.lookAt(EntityAnchorArgument.Anchor.EYES,
                    new Vec3(desk.position().x + .3, desk.position().y + .8, desk.position().z + .25));
        });
        context.waitTicks(30);
        context.takeScreenshot("standard-meridian-office");
        System.out.printf("STANDARD_MERIDIAN seed=%d geometry=%d loaded_desks=%d models=%s%n",
                view.seed(), view.geometry(), deskCount, modelIds);
        context.runOnClient(client -> client.disconnect(new TitleScreen()));
    }
}
