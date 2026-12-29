package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.foundation.FurnitureInstance;
import dev.waterbucket.liminal.foundation.LiftFurniture;
import dev.waterbucket.liminal.foundation.OfficeDoor;
import dev.waterbucket.liminal.foundation.SharedFurniture;
import dev.waterbucket.liminal.generation.LiftLayout;
import dev.waterbucket.liminal.generation.OfficeObjective;
import dev.waterbucket.liminal.server.OfficeTestInspection;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
import java.util.Locale;

final class LiftVisualTour {
    static final boolean ACCEPTANCE = Boolean.getBoolean("waterbucket_liminal.office_acceptance");

    // Stay on the normal route and use the player's sight line. Never query
    // the director or turn the camera toward an unseen entity.
    private static void observeHall(ClientGameTestContext context, double print, double reception, double spine, double doorZ, double aisleZ) {
        long started = context.computeOnClient(client -> client.level.getGameTime());
        double turn = print + Math.copySign(Math.min(20, Math.abs(reception - print)), reception - print);
        double x = print;
        System.out.println("ENCOUNTER_WALK start=" + started);
        for (int leg = 0; leg < 180; leg++) {
            if (context.computeOnClient(client -> client.level.getGameTime()) - started >= 7200) break;
            // A straight public hall exposes nearly every entrance. Revisit the
            // Print aisle so the normal director can use occluded doorways.
            if (x == print) {
                // Approach squarely, clear of the open leaf on the right.
                double lane = print - .07;
                if (leg != 0) OfficeTour.walk(context, lane, doorZ + 1.75);
                for (int pass = 0; pass < 4; pass++) {
                    OfficeTour.walk(context, lane, doorZ - 2);
                    OfficeTour.walk(context, lane, aisleZ);
                }
                OfficeTour.walk(context, lane, doorZ - 2);
                OfficeTour.walk(context, lane, spine);
            }
            x = x == print ? turn : print;
            CommercialOfficeTour.walkHall(context, x, spine);
            context.waitTicks(6);
            if (context.computeOnClient(client -> client.level.getEntitiesOfClass(
                    dev.waterbucket.liminal.server.Stalker.class, client.player.getBoundingBox().inflate(32))
                    .stream().anyMatch(entity -> client.player.hasLineOfSight(entity)
                            && client.player.getLookAngle().dot(entity.getEyePosition()
                            .subtract(client.player.getEyePosition()).normalize()) > .85))) {
                context.takeScreenshot("resident-in-hall");
                System.out.println("ENCOUNTER_VISIBLE tick=" + context.computeOnClient(client -> client.level.getGameTime()));
                context.waitTicks(30);
                return;
            }
        }
        throw new AssertionError("No natural resident seen during the six-minute hall observation");
    }

    private static void exerciseDoorPressure(ClientGameTestContext context, FurnitureInstance door, double x, double plane) {
        var cell = BlockPos.containing(x, door.position().y + 1, plane);
        int swingSide = door.turn() == 0 ? 1 : -1;
        double approach = plane - swingSide * 1.75;
        OfficeTour.walk(context, x, approach);
        CommercialOfficeTour.operate(context, door, false);

        var eye = context.computeOnClient(client -> client.player.getEyePosition());
        look(context, new Vec3(x, eye.y, plane));
        context.waitTicks(3);
        context.getInput().holdKey(GLFW.GLFW_KEY_W);
        try {
            context.waitTicks(26);
        } finally {
            context.getInput().releaseKey(GLFW.GLFW_KEY_W);
        }
        if (context.computeOnClient(client -> SharedFurniture.at(client.level, cell).stream().noneMatch(
                piece -> piece.id().equals(door.id()) && !OfficeDoor.intermediate(piece)
                        && !SharedFurniture.isOpenOfficeDoor(piece))
                || swingSide * (client.player.getZ() - plane) >= 0)) {
            throw new AssertionError("Walking bypassed the closed leaf");
        }
        context.takeScreenshot("door-walk-blocked");
        System.out.println("DOOR_WALK_BLOCKED");

        OfficeTour.walk(context, x, approach);
        look(context, new Vec3(x, eye.y, plane));
        context.waitTicks(3);
        context.getInput().holdKey(GLFW.GLFW_KEY_LEFT_CONTROL);
        context.getInput().holdKey(GLFW.GLFW_KEY_W);
        try {
            context.waitFor(client -> swingSide * (client.player.getZ() - plane) > 1.45, 100);
        } finally {
            context.getInput().releaseKey(GLFW.GLFW_KEY_W);
            context.getInput().releaseKey(GLFW.GLFW_KEY_LEFT_CONTROL);
        }
        context.takeScreenshot("door-sprint-crossed");
        System.out.println("DOOR_SPRINT_CROSSED");

        var open = context.computeOnClient(client -> SharedFurniture.at(client.level, cell).stream()
                .filter(piece -> piece.id().equals(door.id()) && SharedFurniture.isOpenOfficeDoor(piece))
                .findFirst().orElseThrow());
        var parts = open.model().asset().collision();
        var tip = parts[parts.length - 1];
        var tipCenter = open.transform((tip[0] + tip[3]) / 2, 0, (tip[2] + tip[5]) / 2);
        double pressX = tipCenter.x - swingSide * .75;
        double pressZ = tipCenter.z + swingSide * .18;
        double beyondTip = plane + swingSide * 1.75;
        // Get around the distal end. The clear passage faces the opening side
        // of the leaf, so pressure from that lane meets the open stop.
        OfficeTour.walk(context, x, beyondTip);
        OfficeTour.walk(context, pressX, beyondTip);
        OfficeTour.walk(context, pressX, pressZ);
        look(context, new Vec3(tipCenter.x, eye.y, pressZ));
        context.waitTicks(3);
        context.getInput().holdKey(GLFW.GLFW_KEY_W);
        try {
            context.waitFor(client -> SharedFurniture.at(client.level, cell).stream()
                    .anyMatch(piece -> piece.id().equals(door.id()) && OfficeDoor.intermediate(piece)), 60);
        } finally {
            context.getInput().releaseKey(GLFW.GLFW_KEY_W);
        }
        context.waitTicks(5);
        var resting = context.computeOnClient(client -> SharedFurniture.at(client.level, cell).stream()
                .filter(piece -> piece.id().equals(door.id())).findFirst().orElseThrow());
        context.waitTicks(8);
        if (context.computeOnClient(client -> !SharedFurniture.at(client.level, cell).contains(resting))) {
            throw new AssertionError("The leaf kept moving after walking input stopped");
        }
        context.takeScreenshot("door-pressed-resting");
        System.out.println("DOOR_WALK_PRESS_AND_REST");
        // Clear the sweep before operating the handle again.
        OfficeTour.walk(context, pressX, beyondTip);
        OfficeTour.walk(context, x, beyondTip);
        if (!SharedFurniture.isOpenOfficeDoor(resting)) {
            CommercialOfficeTour.operate(context, resting, false);
            CommercialOfficeTour.operate(context, resting, true);
        }
        OfficeTour.walk(context, x, plane + 1.75);
    }

    // One bearing per crossing. No steering corrections inside the doorway.
    private static void crossPrint(ClientGameTestContext context, double x, double plane) {
        for (int modifier : new int[]{0, GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_LEFT_SHIFT}) {
            for (int direction : new int[]{-1, 1}) {
                var eye = context.computeOnClient(client -> client.player.getEyePosition());
                double drift = modifier == 0 ? 0 : direction * .12;
                look(context, new Vec3(x + drift, eye.y, plane));
                context.waitTicks(3);
                if (modifier != 0) context.getInput().holdKey(modifier);
                context.getInput().holdKey(GLFW.GLFW_KEY_W);
                try {
                    context.waitFor(client -> direction * (client.player.getZ() - plane) > 1.8, 120);
                } finally {
                    context.getInput().releaseKey(GLFW.GLFW_KEY_W);
                    if (modifier != 0) context.getInput().releaseKey(modifier);
                }
                context.waitTicks(10);
                System.out.println("PRINT_CROSS direction=" + direction + " modifier=" + modifier);
            }
        }
    }

    private LiftVisualTour() {}

    private static void walkMaintenance(ClientGameTestContext context,
                                        dev.waterbucket.liminal.generation.FloorPlan floor,
                                        Pocket pocket, double spine, boolean enter) {
        var room = floor.rooms().stream().filter(r -> r.template() ==
                dev.waterbucket.liminal.generation.RoomTemplate.STORAGE).findFirst().orElseThrow();
        var door = floor.architecture().primary(room.id());
        double threshold = pocket.x() + door.x() + 1;
        double apron = pocket.z() + door.z() + 2.1;
        double aisle = pocket.x() + room.x() + .5;
        double cross = pocket.z() + room.z() + 2.3;
        double[][] route = {{threshold, spine}, {threshold, apron}, {aisle, apron},
                {aisle, cross}, {pocket.x()+room.right()-1.5, cross}};
        for (int i = 0; i < route.length; i++) {
            var point = route[enter ? i : route.length-1-i];
            OfficeTour.walk(context, point[0], point[1]);
        }
    }

    private static void dispatch(ClientGameTestContext context, dev.waterbucket.liminal.generation.FloorPlan floor,
                                 Pocket pocket, double spine, double fx, double front, String route) {
        var stations = dev.waterbucket.liminal.generation.DispatchStation.layout(floor);
        var sequence = switch (route) {
            case "administrative" -> java.util.List.of("manifest","endorse","priority");
            case "maintenance" -> java.util.List.of("prime","isolate","service");
            default -> throw new IllegalArgumentException(route);
        };
        int x = pocket.x(), z = pocket.z();
        for (String id : sequence) {
            var target = stations.stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow();
            var pos = new BlockPos(x + target.x(), Pocket.BASE_Y + 2, z + target.z());
            var face = net.minecraft.core.Direction.valueOf(target.facing().name());
            boolean inBay = id.equals("isolate") && floor.architecture().maintenance();
            if (inBay) {
                walkMaintenance(context, floor, pocket, spine, true);
            } else if (id.equals(sequence.getLast())) {
                OfficeTour.walk(context, fx, spine);
                OfficeTour.walk(context, fx, front - 5);
                OfficeTour.walk(context, pos.getX() + .5, front - 2.5);
            } else {
                OfficeTour.walk(context, pos.getX() + .5, spine);
            }
            click(context, pos, Vec3.atCenterOf(pos).add(0, -.16, -.32 * face.getStepZ()));
            context.waitFor(client -> client.level.getBlockState(pos) ==
                    dev.waterbucket.liminal.dimension.PlantBlocks.state(id + "_set", face), 160);
            if (inBay) walkMaintenance(context, floor, pocket, spine, false);
            System.out.println("DISPATCH_LATCH " + id);
        }
        var lift = LiftLayout.at(floor, floor.exit());
        var meter = new BlockPos(x + lift.x() - 4, Pocket.BASE_Y + 2, z + lift.z() - 1);
        if (!device(context, meter, "meter_zero")) throw new AssertionError("Electrical branch should be cold");
        OfficeTour.walk(context, x + lift.x() - 2.3, front - 3.5);
        var call = floor.objective().control(floor, OfficeObjective.Control.CALL);
        click(context, new BlockPos(x + call.x(), Pocket.BASE_Y + call.y(), z + call.z()),
                new Vec3(x + call.x() + .5, Pocket.BASE_Y + call.y() + .224, z + call.z() + .95));
        context.waitFor(client -> LiftFurniture.open(client.level, floor, pocket, floor.exit()), 240);
        OfficeTour.walk(context, x + lift.x() + 1, front - 2);
        OfficeTour.walk(context, x + lift.x() + 1, front + 2);
        pressTravel(context, floor, pocket);
        context.waitFor(client -> Atmosphere.status().depth() == 1 && !Atmosphere.status().liftArrival(), 2400);
        System.out.println("DISPATCH_ANNEX " + route);
    }

    static void play(ClientGameTestContext context) {
        if (ACCEPTANCE && System.getProperty("waterbucket_liminal.threat_interval") != null)
            throw new AssertionError("Acceptance requires normal threat timing");
        context.getInput().resizeWindow(ACCEPTANCE ? 960 : 1280, ACCEPTANCE ? 540 : 720);
        context.runOnClient(client -> client.options.renderDistance().set(ACCEPTANCE ? 10 : 8));
        net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave save;
        BlockPos savedBus;
        BlockPos savedTray;
        java.util.UUID[] equipment;
        long started;
        try (var session = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && FieldEquipment.floorView().geometry() >= 12
                    && Atmosphere.status().depth() == 0, 1200);
            if (ACCEPTANCE) context.waitFor(client -> client.levelRenderer.isSectionCompiled(client.player.blockPosition()), 600);
            var view = context.computeOnClient(client -> FieldEquipment.floorView());
            var floor = session.getServer().computeOnServer(OfficeTestInspection::floor);
            var lift = LiftLayout.at(floor, floor.exit());
            int x = view.originX(), z = view.originZ(), y = Pocket.BASE_Y + 1;
            var pocket = new Pocket(x / 1024 - 1, z / 1024 - 1);
            if (!Atmosphere.status().beam()) {
                look(context, context.computeOnClient(client -> client.player.getEyePosition().add(0, -1, 0)));
                context.waitTicks(8);
                context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                context.waitFor(client -> Atmosphere.status().beam(), 120);
            }
            started = System.nanoTime();
            System.out.println("START_WALK seed=" + floor.seed() + " " + context.computeOnClient(c -> c.player.position()));
            context.waitTicks(20);
            String route = System.getProperty("waterbucket_liminal.dispatch_route");
            var architecture = floor.architecture();
            var hall = architecture.halls().getFirst();
            double spine = z + (hall.north() + hall.south()) * .5 + .5;
            var reception = architecture.primary(floor.entry());
            var print = floor.rooms().stream().filter(room ->
                    room.template() == dev.waterbucket.liminal.generation.RoomTemplate.PRINT_ROOM).findFirst().orElseThrow();
            var printDoor = architecture.primary(print.id());
            var freightDoor = architecture.primary(floor.exit());
            double rx = x + reception.x() + 1, px = x + printDoor.x() + 1, fx = x + freightDoor.x() + 1;
            double front = z + lift.z();
            if (ACCEPTANCE) {
                if (!context.computeOnClient(client -> client.gameMode.getPlayerMode()
                        == net.minecraft.world.level.GameType.ADVENTURE))
                    throw new AssertionError("Expected normal expedition mode");
                look(context, new Vec3(rx, y + 1.45, z + reception.z() + .5));
                context.waitTicks(16);
            }
            if (route == null) context.takeScreenshot("reception");
            OfficeTour.walk(context, rx, z + reception.z() + 2);
            OfficeTour.walk(context, rx, spine);
            System.out.println("RECEPTION_EXIT_OK");
            if (ACCEPTANCE && Boolean.getBoolean("waterbucket_liminal.architecture_walk")) {
                var suite = floor.rooms().stream().filter(room -> room.template()
                        == dev.waterbucket.liminal.generation.RoomTemplate.SERVER_ROOM).findFirst().orElseThrow();
                var door = architecture.primary(suite.id());
                double doorX = x + door.x() + 1, cross = z + suite.z() + 5.5;
                double lane = x + suite.x() + .5, aisle = z + suite.z() - 1.5;
                CommercialOfficeTour.walkHall(context, doorX, spine);
                OfficeTour.walk(context, doorX, cross);
                OfficeTour.walk(context, lane, cross);
                look(context, new Vec3(lane, y + 1.35, z + suite.z()));
                context.waitTicks(14);
                context.takeScreenshot("server-entry");
                OfficeTour.walk(context, lane, aisle);
                look(context, new Vec3(lane + 4, y + 1.4, aisle));
                context.waitTicks(12);
                OfficeTour.walk(context, lane + 3.5, aisle);
                look(context, new Vec3(lane + 3.5, y + 1.25, aisle + 2));
                context.waitTicks(16);
                context.takeScreenshot("server-service");
                OfficeTour.walk(context, lane, aisle);
                OfficeTour.walk(context, lane, cross);
                OfficeTour.walk(context, doorX, cross);
                OfficeTour.walk(context, doorX, spine);
                System.out.println("SERVER_SUITE_RETURN_OK");
                if (architecture.switchgear()) {
                    var electrical = floor.rooms().get(floor.objective().electrical());
                    var port = architecture.primary(electrical.id());
                    var breaker = floor.objective().control(floor, OfficeObjective.Control.BREAKER);
                    double entry = x + port.x() + 1, centre = x + electrical.x() + .5;
                    double approach = z + port.z() - 1.5;
                    CommercialOfficeTour.walkHall(context, entry, spine);
                    OfficeTour.walk(context, entry, approach);
                    OfficeTour.walk(context, centre, approach);
                    OfficeTour.walk(context, centre, z + breaker.z() + 2.5);
                    look(context, new Vec3(x + breaker.x() + .5, y + .7, z + breaker.z() + .15));
                    context.waitTicks(16);
                    context.takeScreenshot("switchgear-breaker");
                    OfficeTour.walk(context, centre, approach);
                    OfficeTour.walk(context, entry, approach);
                    OfficeTour.walk(context, entry, spine);
                    System.out.println("SWITCH_ROOM_RETURN_OK");
                }
                if (architecture.maintenance()) {
                    walkMaintenance(context, floor, pocket, spine, true);
                    var isolation = dev.waterbucket.liminal.generation.DispatchStation.layout(floor).stream()
                            .filter(station -> station.id().equals("isolate")).findFirst().orElseThrow();
                    look(context, new Vec3(x + isolation.x()+.5, Pocket.BASE_Y + 2.5, z + isolation.z()+.8));
                    context.waitTicks(20);
                    context.takeScreenshot("maintenance-isolation");
                    walkMaintenance(context, floor, pocket, spine, false);
                    System.out.println("MAINTENANCE_RETURN_OK");
                }
            }
            if (route != null) {
                dispatch(context, floor, pocket, spine, fx, front, route);
                return;
            }
            boolean doorWalk = Boolean.getBoolean("waterbucket_liminal.door_walk");
            if (ACCEPTANCE && doorWalk) CommercialOfficeTour.walkHall(context, px, spine);
            else OfficeTour.walk(context, px, spine);
            if (ACCEPTANCE && architecture.finishedOpenings()) {
                int doorZ = z + printDoor.z();
                OfficeTour.walk(context, px, doorZ + 1.75);
                var frame = BlockPos.containing(px, y + 1, doorZ);
                var leaf = context.computeOnClient(client -> SharedFurniture.at(client.level, frame).stream()
                        .filter(SharedFurniture::isOperableOfficeDoor).findFirst().orElseThrow());
                CommercialOfficeTour.operate(context, leaf, false);
                context.takeScreenshot("print-closed");
                CommercialOfficeTour.operate(context, leaf, true);
                System.out.println("PRINT_DOOR_CYCLE_OK");
                if (doorWalk) {
                    exerciseDoorPressure(context, leaf, px, doorZ + .5);
                    crossPrint(context, px, doorZ + .5);
                }
            }
            OfficeTour.walk(context, px, z + printDoor.z() - 2);
            System.out.println("PRINT_ENTRY_OK");
            savedTray = DrawerTour.play(context, session.getServer(), floor, pocket);
            OfficeTour.walk(context, px, z + printDoor.z() - 2);
            if (ACCEPTANCE && Boolean.getBoolean("waterbucket_liminal.encounter_walk"))
                observeHall(context, px, rx, spine, z + printDoor.z(), z + print.north() + 5);
            else OfficeTour.walk(context, px, spine);
            if (ACCEPTANCE) CommercialOfficeTour.walkHall(context, fx, spine);
            else OfficeTour.walk(context, fx, spine);
            OfficeTour.walk(context, fx, z + freightDoor.z() + 2);
            OfficeTour.walk(context, fx, front - 5);
            var origin = new BlockPos(x + lift.x(), y + 1, z + lift.z() - 1);
            savedBus = origin.west(5);
            look(context, Vec3.atCenterOf(origin).add(0, .84, 0));
            context.waitTicks(24);
            context.takeScreenshot("conduit");
            OfficeTour.walk(context, origin.getX() + 5.5, front - 2.45);
            var breaker = origin.east(5);
            look(context, Vec3.atCenterOf(breaker).add(0, .42, .35));
            context.waitTicks(18);
            context.takeScreenshot("distribution");
            click(context, breaker, Vec3.atCenterOf(breaker).add(0, 0, .33));
            context.waitTicks(14);
            context.takeScreenshot("breaker-moved");
            OfficeTour.walk(context, origin.getX() + 3.5, front - 2.8);
            look(context, Vec3.atCenterOf(origin.east(3).above()).add(0, .375, 0));
            context.waitTicks(22);
            context.takeScreenshot("feeder-inspection");
            OfficeTour.walk(context, origin.getX() - 4, front - 2.35);
            look(context, Vec3.atCenterOf(savedBus).add(.5, 0, .34));
            context.waitTicks(25);
            context.takeScreenshot("empty-receiver");
            var aim = Vec3.atCenterOf(savedBus).add(0, 0, .34);
            if (device(context, savedBus, "socket_dead")) {
                click(context, savedBus, aim);
                context.waitTicks(16);
            }
            click(context, savedBus, aim);
            context.waitFor(client -> client.level.getBlockState(savedBus) ==
                    dev.waterbucket.liminal.dimension.PlantBlocks.state("socket_charged", net.minecraft.core.Direction.NORTH), 120);
            context.waitTicks(18);
            if (!device(context, savedBus.east(), "meter_live")) throw new AssertionError("Relay not live");
            look(context, Vec3.atCenterOf(savedBus).add(.5, 0, .34));
            context.waitTicks(20);
            context.takeScreenshot("receiver-live");
            equipment = context.computeOnClient(client ->
                    dev.waterbucket.liminal.client.equipment.PhysicalTestInspection.read(client.player.getId()).ids());
            if (equipment[dev.waterbucket.liminal.survival.PhysicalKit.BACK] == null)
                throw new AssertionError("Missing initial backpack");
            System.out.printf(Locale.ROOT, "RELAY_LIVE seconds=%.1f%n", (System.nanoTime() - started) / 1e9);
            OfficeTour.walk(context, origin.getX() - 2.3, front - 3.5);
            var center = new Vec3(x + lift.x() + 1, y + 1.45, z + lift.z() + .47);
            look(context, center);
            context.waitTicks(35);
            context.takeScreenshot("lift-lobby-closed");
            var call = floor.objective().control(floor, OfficeObjective.Control.CALL);
            click(context, new BlockPos(x + call.x(), Pocket.BASE_Y + call.y(), z + call.z()),
                    new Vec3(x + call.x() + .5, Pocket.BASE_Y + call.y() + .224, z + call.z() + .95));
            context.waitFor(client -> LiftFurniture.open(client.level, floor, pocket, floor.exit()), 240);
            OfficeTour.walk(context, center.x, z + lift.z() - 2);
            look(context, center);
            context.waitTicks(20);
            context.takeScreenshot("lift-lobby-open");
            OfficeTour.walk(context, center.x, z + lift.z() + 2);
            look(context, new Vec3(x + lift.x() + 2.6, y + 1.55, z + lift.z() + 1.5));
            context.waitTicks(20);
            context.takeScreenshot("lift-cabin");
            var travel = floor.objective().control(floor, OfficeObjective.Control.TRAVEL);
            click(context, new BlockPos(x + travel.x(), Pocket.BASE_Y + travel.y(), z + travel.z()),
                    new Vec3(x + travel.x() + .94, Pocket.BASE_Y + travel.y() + .35, z + travel.z() + .5));
            context.waitFor(client -> Atmosphere.status().depth() == 1 && !Atmosphere.status().liftArrival(), 2400);
            context.waitTicks(25);
            var newView = context.computeOnClient(client -> FieldEquipment.floorView());
            var arrived = new dev.waterbucket.liminal.generation.Architect(
                    dev.waterbucket.liminal.corruption.Corruption.DEFAULT, dev.waterbucket.liminal.anomaly.AnomalyPolicy.DEFAULT)
                    .commercialOffice(newView.seed(), newView.depth(), null, null, newView.geometry());
            var arrivalPocket = new Pocket(newView.originX() / 1024 - 1, newView.originZ() / 1024 - 1);
            context.waitFor(client -> LiftFurniture.open(client.level, arrived, arrivalPocket, arrived.entry()), 240);
            var arrival = LiftLayout.at(arrived, arrived.entry());
            look(context, new Vec3(newView.originX() + arrival.x() + 1, y + 1.45, newView.originZ() + arrival.z() - 3));
            context.waitTicks(20);
            verifyEquipment(context, equipment);
            context.takeScreenshot("lift-arrival-depth-one");
            System.out.printf(Locale.ROOT, "WALK_COMPLETE seconds=%.1f%n", (System.nanoTime() - started) / 1e9);
            System.out.println("REFINED_LIFT_OK used call button, boarded, selected travel and reached depth one");
            if (ACCEPTANCE) context.waitTicks(36);
            pressTravel(context, arrived, arrivalPocket);
            context.waitFor(client -> Atmosphere.status().depth() == 0 && !Atmosphere.status().liftArrival()
                    && LiftFurniture.open(client.level, floor, pocket, floor.exit()), 1000);
            verifyEquipment(context, equipment);
            context.takeScreenshot("lift-return");
            save = session.getWorldSave();
        }
        try (var reopened = save.open()) {
            context.waitFor(client -> client.player != null && FieldEquipment.floorView().geometry() >= 12
                    && Atmosphere.status().depth() == 0, 1200);
            context.waitFor(client -> client.level.getBlockState(savedBus.east()) ==
                    dev.waterbucket.liminal.dimension.PlantBlocks.state("meter_live", net.minecraft.core.Direction.NORTH), 600);
            verifyEquipment(context, equipment);
            System.out.println("FREIGHT_RETURN_AND_RELOAD_OK");
            if (!ACCEPTANCE) DrawerTour.verify(context, reopened.getServer(), savedTray);
        }
    }

    private static void verifyEquipment(ClientGameTestContext context, java.util.UUID[] expected) {
        context.waitFor(client -> dev.waterbucket.liminal.client.equipment.PhysicalClient.slots(client.player.getId()) != null, 200);
        var actual = context.computeOnClient(client ->
                dev.waterbucket.liminal.client.equipment.PhysicalTestInspection.read(client.player.getId()).ids());
        if (!java.util.Arrays.equals(expected, actual)) throw new AssertionError("Carry identity changed during freight or reload");
        System.out.println("CARRY_IDENTITIES_OK");
    }

    private static boolean device(ClientGameTestContext context, BlockPos pos, String id) {
        return context.computeOnClient(client -> client.level.getBlockState(pos)
                == dev.waterbucket.liminal.dimension.PlantBlocks.state(id, net.minecraft.core.Direction.NORTH));
    }

    static void group(ClientGameTestContext context, String role, String peer) {
        boolean leader = role.equals("Leader");
        var view = context.computeOnClient(client -> FieldEquipment.floorView());
        var floor = new dev.waterbucket.liminal.generation.Architect(
                dev.waterbucket.liminal.corruption.Corruption.DEFAULT, dev.waterbucket.liminal.anomaly.AnomalyPolicy.DEFAULT)
                .commercialOffice(view.seed(), view.depth(), null, null, view.geometry());
        int x = view.originX(), z = view.originZ(), y = Pocket.BASE_Y + 1;
        var pocket = new Pocket(x / 1024 - 1, z / 1024 - 1);
        var lift = LiftLayout.at(floor, floor.exit());
        double center = x + lift.x() + 1;
        double lane = center + (leader ? -.47 : .47);
        double front = z + lift.z();
        boolean disconnect = Boolean.getBoolean("waterbucket_liminal.disconnect_during_lift");
        boolean captureRide = Boolean.getBoolean("waterbucket_liminal.capture_lift_ride");
        // Give the guest test thread time to observe the joined party before moving to Electrical.
        if (leader) context.waitTicks(100);
        if (leader && context.computeOnClient(client -> Atmosphere.status().mainsOffline())) {
            var breaker = floor.objective().control(floor, OfficeObjective.Control.BREAKER);
            var stand = new Vec3(x + breaker.x() + .5, y, z + breaker.z() + 2.5);
            System.out.printf(java.util.Locale.ROOT, "FREIGHT_BREAKER_TARGET %.2f %d %.2f%n", stand.x, y, stand.z);
            context.waitFor(client -> client.player.position().distanceToSqr(stand) < .08
                    && client.levelRenderer.isSectionCompiled(client.player.blockPosition()), 2400);
            var block = new BlockPos(x + breaker.x(), Pocket.BASE_Y + breaker.y(), z + breaker.z());
            click(context, block, Vec3.atCenterOf(block).add(0, 0, -.46));
            context.waitFor(client -> !Atmosphere.status().mainsOffline(), 240);
            System.out.println("FREIGHT_BREAKER_OK");
        }
        var stand = new Vec3(leader ? x + lift.x() - 1.5 : lane, y, front - 2.3);
        System.out.printf(java.util.Locale.ROOT, "REFINED_LIFT_TARGET %s %.2f %d %.2f%n", role, stand.x, y, stand.z);
        context.waitFor(client -> client.player.position().distanceToSqr(stand) < .08
                && client.levelRenderer.isSectionCompiled(client.player.blockPosition()), 2400);
        int expectedSlot = leader ? 0 : 1;
        if (!leader) {
            context.getInput().pressKey(GLFW.GLFW_KEY_2);
            context.waitFor(client -> Atmosphere.status().selectedSlot() == expectedSlot, 120);
        }
        if (leader) {
            var call = floor.objective().control(floor, OfficeObjective.Control.CALL);
            click(context, new BlockPos(x + call.x(), Pocket.BASE_Y + call.y(), z + call.z()),
                    new Vec3(x + call.x() + .5, Pocket.BASE_Y + call.y() + .224, z + call.z() + .95));
        }
        context.waitFor(client -> LiftFurniture.open(client.level, floor, pocket, floor.exit()), 480);
        if (Boolean.getBoolean("waterbucket_liminal.shared_lift_split")) {
            SharedLiftTour.split(context, leader, peer, floor, pocket);
            return;
        }
        boolean obstruct = Boolean.getBoolean("waterbucket_liminal.shared_lift_obstruct");
        OfficeTour.walk(context, lane, front - 1.65);
        OfficeTour.walk(context, lane, front + (leader ? 1.9 : obstruct ? .52 : 3.0));
        if (obstruct) {
            if (leader) {
                context.waitFor(client -> client.level.players().stream().anyMatch(player ->
                        player.getName().getString().equals(peer) && Math.abs(player.getZ() - front - .52) < .28), 600);
                pressTravel(context, floor, pocket);
            }
            context.waitFor(client -> {
                double opening = LiftFurniture.opening(client.level, floor, pocket, floor.exit());
                return opening > 0 && opening < 1;
            }, 240);
            context.waitFor(client -> LiftFurniture.open(client.level, floor, pocket, floor.exit()), 240);
            if (context.computeOnClient(client -> Atmosphere.status().depth()) != 0) {
                throw new AssertionError("Obstructed cab left the landing");
            }
            System.out.println("SHARED_LIFT_OBSTRUCTION_OK " + role);
            if (!leader) OfficeTour.walk(context, lane, front + 3);
        }
        if (leader) {
            context.waitFor(client -> client.level.players().stream()
                    .anyMatch(player -> player.getName().getString().equals(peer)
                            && player.getZ() > front + 2.85 && player.getZ() < front + 3.8), 600);
            System.out.println("FREIGHT_CAPTURE_START " + System.currentTimeMillis());
            context.waitTicks(85);
            var travel = floor.objective().control(floor, OfficeObjective.Control.TRAVEL);
            click(context, new BlockPos(x + travel.x(), Pocket.BASE_Y + travel.y(), z + travel.z()),
                    new Vec3(x + travel.x() + .94, Pocket.BASE_Y + travel.y() + .35, z + travel.z() + .5));
        }
        if (captureRide) {
            look(context, new Vec3(center, y + 1.45, front + .5));
        }
        context.waitFor(client -> LiftFurniture.opening(client.level, floor, pocket, floor.exit()) == 0, 360);
        if (!captureRide) {
            context.runOnClient(client -> client.level.players().stream()
                    .filter(player -> player.getName().getString().equals(peer))
                    .findFirst().ifPresent(player -> client.player.lookAt(
                            EntityAnchorArgument.Anchor.EYES, player.getEyePosition())));
        }
        float facing = context.computeOnClient(client -> client.player.getYRot());
        float health = context.computeOnClient(client -> client.player.getHealth());
        boolean slowness = context.computeOnClient(client -> client.player.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS));
        if (!leader && disconnect) {
            context.waitTicks(65);
            System.out.println("FREIGHT_DISCONNECT_MID_TRIP depth=" + context.computeOnClient(client -> Atmosphere.status().depth()));
            context.runOnClient(client -> client.disconnect(new net.minecraft.client.gui.screens.TitleScreen()));
            return;
        }
        context.waitFor(client -> Atmosphere.status().depth() == 1 && Atmosphere.status().liftArrival()
                && (disconnect || client.level.players().stream().anyMatch(player -> player.getName().getString().equals(peer))),
                2400);
        if (context.computeOnClient(client -> Math.abs(net.minecraft.util.Mth.wrapDegrees(
                client.player.getYRot() - facing)) > 2 || client.player.getHealth() != health
                || client.player.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS) != slowness)) {
            throw new AssertionError("Lift altered the rider's view or injury state");
        }
        if (leader && (health >= 20 || !slowness)) throw new AssertionError("Injury test fixture was not applied");
        System.out.println("FREIGHT_VIEW_INJURY_OK " + role + " health=" + health + " slowness=" + slowness);
        var newView = context.computeOnClient(client -> FieldEquipment.floorView());
        var destination = new dev.waterbucket.liminal.generation.Architect(
                dev.waterbucket.liminal.corruption.Corruption.DEFAULT, dev.waterbucket.liminal.anomaly.AnomalyPolicy.DEFAULT)
                .commercialOffice(newView.seed(), newView.depth(), null, null, newView.geometry());
        var arrival = LiftLayout.at(destination, destination.entry());
        var arrivalPocket = new Pocket(newView.originX() / 1024 - 1, newView.originZ() / 1024 - 1);
        double ax = newView.originX() + arrival.x();
        double az = newView.originZ() + arrival.z();
        if (!disconnect && !captureRide) {
            double before = context.computeOnClient(client -> client.player.getX());
            OfficeTour.walk(context, before + (leader ? -.58 : .58),
                    context.computeOnClient(client -> client.player.getZ()));
            if (Math.abs(context.computeOnClient(client -> client.player.getX()) - before) < .30) {
                throw new AssertionError("Rider could not move during the readiness wait");
            }
            if (context.computeOnClient(client -> LiftFurniture.open(client.level, destination, arrivalPocket, destination.entry())
                    || client.level.players().stream().noneMatch(player -> player.getName().getString().equals(peer)
                    && Math.abs(player.getX() - ax) < 3 && player.getZ() > az && player.getZ() < az + 4))) {
                throw new AssertionError("Party separated or arrival opened during the readiness wait");
            }
            System.out.println("FREIGHT_WAIT_MOVEMENT_OK " + role);
        }
        if (!captureRide) look(context, new Vec3(ax + 1, y + 1.45, az - 2));
        context.waitFor(client -> !Atmosphere.status().liftArrival()
                && LiftFurniture.open(client.level, destination, arrivalPocket, destination.entry()), 2400);
        if (context.computeOnClient(client -> Atmosphere.status().selectedSlot()) != expectedSlot) {
            throw new AssertionError("Lift changed the selected field item");
        }
        if (captureRide) {
            context.waitTicks(30);
            System.out.println("FREIGHT_ARRIVAL_CAPTURE_END " + System.currentTimeMillis());
        }
        OfficeTour.walk(context, ax + 1 + (leader ? -.33 : .33), az + 1.35);
        OfficeTour.walk(context, ax + 1 + (leader ? -.33 : .33), az - 1.65);
        context.takeScreenshot("lift-multiplayer-" + role.toLowerCase(java.util.Locale.ROOT));
        System.out.printf("REFINED_LIFT_GROUP_OK %s depth=1 selection=%d%n", role, expectedSlot);
        context.waitTicks(85);
        System.out.println("FREIGHT_CAPTURE_END " + System.currentTimeMillis());
    }

    static void pressTravel(ClientGameTestContext context, dev.waterbucket.liminal.generation.FloorPlan floor, Pocket pocket) {
        var travel = floor.objective().landingControl(floor, OfficeObjective.Control.TRAVEL);
        var panel = new BlockPos(pocket.x() + travel.x(), Pocket.BASE_Y + travel.y(), pocket.z() + travel.z());
        click(context, panel, new Vec3(panel.getX() + .94, panel.getY() + .35, panel.getZ() + .5));
    }

    static void look(ClientGameTestContext context, Vec3 target) {
        context.runOnClient(client -> client.player.lookAt(EntityAnchorArgument.Anchor.EYES, target));
    }

    static void click(ClientGameTestContext context, BlockPos control, Vec3 aim) {
        look(context, aim);
        // The dedicated server must receive this facing before it revalidates the input ray.
        context.waitTicks(12);
        context.waitFor(client -> FieldEquipment.target(client) != null
                && control.equals(FieldEquipment.target(client).block()), 120);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
    }
}
