package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.foundation.OfficeFurniture;
import dev.waterbucket.liminal.generation.Blueprint;
import java.nio.file.Path;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.impl.client.gametest.world.TestWorldSaveImpl;
import net.minecraft.core.BlockPos;
import dev.waterbucket.liminal.generation.RoomTemplate;
import dev.waterbucket.liminal.generation.RoomAssembly;
import dev.waterbucket.liminal.server.OfficeTestInspection;
import dev.waterbucket.liminal.foundation.SharedFurniture;
import dev.waterbucket.liminal.foundation.FurnitureInstance;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Walks the actual seeded expedition with normal movement and flashlight inputs. */
final class CommercialOfficeTour {
    private CommercialOfficeTour() {}

    static void play(ClientGameTestContext context) {
        long seed = Long.getLong("waterbucket_liminal.commercial_office_seed", 719L);
        boolean dark = Boolean.getBoolean("waterbucket_liminal.commercial_office_dark");
        context.getInput().resizeWindow(1280, 720);
        context.runOnClient(client -> client.options.renderDistance().set(8));
        TestWorldSave save;
        BlockPos furnitureCell;
        UUID furnitureId;
        BlockPos persistedDoorCell = null;
        UUID persistedDoorId = null;
        String saved = System.getProperty("waterbucket_liminal.commercial_office_resume");
        String visit;
        try (var session = saved == null ? context.worldBuilder().create()
                     : new TestWorldSaveImpl(context, Path.of(saved)).open()) {
            // Only the active arrival section has to render before a moving tour.
            context.waitFor(client -> client.player != null && FieldEquipment.floorView().seed() == seed
                    && client.levelRenderer.isSectionCompiled(client.player.blockPosition()), 1200);
            context.waitTicks(12);
            var floor = session.getServer().computeOnServer(OfficeTestInspection::floor);
            if (floor.seed() != seed || floor.architecture() == null) throw new AssertionError("Wrong office floor");
            var view = context.computeOnClient(client -> FieldEquipment.floorView());
            int x0 = view.originX(), z0 = view.originZ();
            var spine = floor.architecture().halls().getFirst();
            double spineZ = z0 + (spine.north() + spine.south()) / 2.0 + .5;
            context.runOnClient(client -> client.getToastManager().clear());
            if (Boolean.getBoolean("waterbucket_liminal.review_rooms")) {
                // Architectural review only. Isolated from the continuous gameplay harness.
                String family = System.getProperty("waterbucket_liminal.review_family", "");
                boolean previous = family.equals("stores");
                boolean serviceReview = previous || family.equals("maintenance");
                if (serviceReview) {
                    if (floor.architecture().revision() != (previous ? 14 : dev.waterbucket.liminal.generation.OfficeArchitecture.VERSION))
                        throw new AssertionError("Incorrect review footprint " + floor.architecture().revision());
                    var hall = floor.architecture().halls().get(1);
                    int cartX = x0 + dev.waterbucket.liminal.generation.ServiceCorridor.plan(floor).alcove();
                    int north = z0 + hall.north();
                    var stand = new Vec3(cartX-4.5, Pocket.BASE_Y+1, north+2.35);
                    session.getServer().runCommand("execute in waterbucket_liminal:complex run tp @a "
                            + stand.x + " " + stand.y + " " + stand.z);
                    context.waitFor(c -> c.player.position().distanceToSqr(stand) < .15
                            && c.levelRenderer.isSectionCompiled(BlockPos.containing(stand)), 900);
                    LiftVisualTour.look(context, new Vec3(cartX+2, stand.y+1.45, north+.25));
                    var cart = new BlockPos(cartX, Pocket.BASE_Y+1, north-2);
                    var fixtures = session.getServer().computeOnServer(server -> {
                        var level = server.getPlayerList().getPlayers().getFirst().serverLevel();
                        var lights = new java.util.HashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
                        for (int x = cartX-12; x <= cartX+24; x++) {
                            var pos = new BlockPos(x, Pocket.BASE_Y+3, north+2);
                            var state = level.getBlockState(pos);
                            if (!state.is(net.minecraft.world.level.block.Blocks.LIGHT)) continue;
                            lights.put(pos, state);
                            level.setBlockAndUpdate(pos, state.setValue(net.minecraft.world.level.block.LightBlock.LEVEL, 15));
                        }
                        if (lights.isEmpty()) throw new AssertionError("No service corridor lighting");
                        return lights;
                    });
                    context.waitTicks(32);
                    String name = "corridor-" + seed;
                    context.takeScreenshot(name + (previous ? "-before" : "-furnished"));
                    if (!previous) {
                        var cartState = session.getServer().computeOnServer(server -> {
                            var level = server.getPlayerList().getPlayers().getFirst().serverLevel();
                            var state = level.getBlockState(cart);
                            if (state.isAir()) throw new AssertionError("Missing service cart");
                            level.setBlockAndUpdate(cart, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                            return state;
                        });
                        context.waitTicks(24);
                        context.takeScreenshot(name + "-shell");
                        session.getServer().runOnServer(server -> {
                            var level = server.getPlayerList().getPlayers().getFirst().serverLevel();
                            level.setBlockAndUpdate(cart, cartState);
                            fixtures.forEach(level::setBlockAndUpdate);
                        });
                        if (!context.computeOnClient(c -> Atmosphere.status().beam())) {
                            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                            context.waitFor(c -> Atmosphere.status().beam(), 120);
                        }
                        context.waitTicks(24);
                        context.takeScreenshot(name + "-gameplay");
                        OfficeTour.walk(context, cartX+4.5, north+2.35);
                    }
                }
                RoomTemplate requested = switch (family) {
                    case "server" -> RoomTemplate.SERVER_ROOM;
                    case "maintenance", "stores" -> RoomTemplate.STORAGE;
                    case "electrical" -> RoomTemplate.ELECTRICAL;
                    case "print" -> RoomTemplate.PRINT_ROOM;
                    default -> null;
                };
                for (var room : floor.rooms()) {
                    if (serviceReview && room.template() != RoomTemplate.RESTROOM
                            && room.template() != RoomTemplate.STORAGE && room.template() != RoomTemplate.CONFERENCE) continue;
                    RoomTemplate review = serviceReview ? room.template() : requested;
                    if (review != null && room.template() != review) continue;
                    if (serviceReview && context.computeOnClient(c -> Atmosphere.status().beam())) {
                        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                        context.waitFor(c -> !Atmosphere.status().beam(), 120);
                    }
                    var port = floor.architecture().primary(room.id());
                    int sign = room.z() < port.z() ? -1 : 1;
                    var entry = new Vec3(x0 + port.x() + 1, Pocket.BASE_Y + 1, z0 + port.z() + .5 + sign * 1.7);
                    session.getServer().runCommand("execute in waterbucket_liminal:complex run tp @a "
                            + entry.x + " " + entry.y + " " + entry.z);
                    context.waitFor(client -> client.player.position().distanceToSqr(entry) < .15, 400);
                    LiftVisualTour.look(context, new Vec3(x0 + room.x() + .5, entry.y + 1.35, z0 + room.z() + .5));
                    context.waitFor(client -> client.levelRenderer.isSectionCompiled(BlockPos.containing(entry))
                            && client.levelRenderer.isSectionCompiled(BlockPos.containing(x0 + room.x(), entry.y, z0 + room.z())), 900);
                    context.waitTicks(24);
                    if (review != null) {
                        String name = switch (review) {
                            case RESTROOM -> "restroom";
                            case CONFERENCE -> "conference";
                            default -> family;
                        } + "-" + seed;
                        if (floor.architecture().revision() != (previous ? 14 : dev.waterbucket.liminal.generation.OfficeArchitecture.VERSION))
                            throw new AssertionError("Diagnostic used stale geometry " + floor.architecture().revision());
                        System.out.println("REVIEW_POSE " + entry + " " + room);
                        // Preserve the actual circuit state, including an unpowered arrival.
                        var lighting = session.getServer().computeOnServer(server -> {
                            var level = server.getPlayerList().getPlayers().getFirst().serverLevel();
                            var savedLights = new java.util.HashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
                            for (var cell : Blueprint.of(floor).occupied()) {
                                if (cell.surface() != dev.waterbucket.liminal.generation.Surface.OFFICE_LIGHT_SOURCE
                                        || cell.x() <= room.left() || cell.x() >= room.right()
                                        || cell.z() <= room.north() || cell.z() >= room.south()) continue;
                                var pos = new BlockPos(x0 + cell.x(), Pocket.BASE_Y + cell.y(), z0 + cell.z());
                                var state = level.getBlockState(pos);
                                if (!state.is(net.minecraft.world.level.block.Blocks.LIGHT)) throw new AssertionError("Missing troffer " + pos);
                                savedLights.put(pos, state);
                                level.setBlockAndUpdate(pos, state.setValue(net.minecraft.world.level.block.LightBlock.LEVEL, 15));
                            }
                            if (savedLights.isEmpty()) throw new AssertionError("No inspection circuits");
                            return savedLights;
                        });
                        if (previous) {
                            context.waitTicks(32);
                            context.takeScreenshot(name + "-before");
                            continue;
                        }
                        var removableCells = new java.util.HashMap<BlockPos, java.util.List<FurnitureInstance>>();
                        var original = session.getServer().computeOnServer(server -> {
                            var level = server.getPlayerList().getPlayers().getFirst().serverLevel();
                            var states = new java.util.LinkedHashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
                            var assembly = java.util.Objects.requireNonNull(RoomAssembly.plan(floor, room));
                            var fixed = new java.util.HashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
                            for (var part : assembly.components(RoomAssembly.SHELL)) {
                                var pos = new BlockPos(x0 + part.x(), Pocket.BASE_Y + part.y(), z0 + part.z());
                                fixed.put(pos, dev.waterbucket.liminal.dimension.PlantBlocks.state(part.model(),
                                        net.minecraft.core.Direction.valueOf(part.face().name())));
                            }
                            for (var part : assembly.components(RoomAssembly.COMPLETE)) {
                                var pos = new BlockPos(x0 + part.x(), Pocket.BASE_Y + part.y(), z0 + part.z());
                                var state = level.getBlockState(pos);
                                if (state.isAir()) throw new AssertionError("Missing installed part " + pos);
                                if (state == fixed.get(pos)) continue;
                                states.put(pos, state);
                                level.setBlockAndUpdate(pos, fixed.getOrDefault(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
                            }
                            if (review == RoomTemplate.STORAGE || review == RoomTemplate.CONFERENCE || review == RoomTemplate.PRINT_ROOM) {
                                for (var cell : BlockPos.betweenClosed(x0 + room.left()+1, Pocket.BASE_Y+1, z0 + room.north()+1,
                                        x0 + room.right()-1, Pocket.BASE_Y+3, z0 + room.south()-1)) {
                                    var members = SharedFurniture.at(level, cell);
                                    var kept = members.stream().filter(m -> switch (review) {
                                        case STORAGE -> !m.model().asset().id().equals("meridian_l210_locker");
                                        case CONFERENCE -> !m.model().asset().id().equals("meridian_task_210_chair_optimized");
                                        case PRINT_ROOM -> SharedFurniture.isOfficeDoor(m)
                                                || m.model().asset().id().equals(dev.waterbucket.liminal.generation.MeridianArchitecture.FIXTURE);
                                        default -> true;
                                    }).toList();
                                    if (kept.size() == members.size()) continue;
                                    removableCells.put(cell.immutable(), java.util.List.copyOf(members));
                                    if (kept.isEmpty()) level.setBlockAndUpdate(cell, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                                    else SharedFurniture.writeGeneratedCell(level, cell, kept);
                                }
                                if (removableCells.isEmpty()) throw new AssertionError("Missing " + review + " furniture");
                            }
                            return states;
                        });
                        context.waitTicks(32);
                        context.takeScreenshot(name + "-shell");
                        session.getServer().runOnServer(server -> {
                            var level = server.getPlayerList().getPlayers().getFirst().serverLevel();
                            original.forEach(level::setBlockAndUpdate);
                            removableCells.forEach((cell, members) -> SharedFurniture.writeGeneratedCell(level, cell, members));
                        });
                        context.waitTicks(32);
                        context.takeScreenshot(name + "-furnished");
                        ExpeditionClientTest.measureFrameTime(context, name + "-furnished");
                        session.getServer().runOnServer(server -> {
                            var level = server.getPlayerList().getPlayers().getFirst().serverLevel();
                            lighting.forEach(level::setBlockAndUpdate);
                        });
                        if (!context.computeOnClient(c -> Atmosphere.status().beam())) {
                            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                            context.waitFor(c -> Atmosphere.status().beam(), 120);
                        }
                        context.waitTicks(20);
                        context.takeScreenshot(name + "-gameplay");
                        ExpeditionClientTest.measureFrameTime(context, name + "-gameplay");
                        if (review == RoomTemplate.CONFERENCE) {
                            OfficeTour.walk(context, x0 + room.x()+3.5, z0 + room.z()-2.5);
                            OfficeTour.walk(context, x0 + room.x()+3.5, z0 + room.z()+3.5);
                            continue;
                        }
                        if (review == RoomTemplate.RESTROOM) {
                            OfficeTour.walk(context, x0 + room.x() + .5, z0 + room.z() + .5);
                            continue;
                        }
                        if (review == RoomTemplate.STORAGE) {
                            OfficeTour.walk(context, x0 + room.x() + .5, z0 + room.north() + 2.1);
                        } else OfficeTour.walk(context, x0 + room.x() + .5, z0 + room.z() + 5.5);
                        OfficeTour.walk(context, x0 + room.x() + .5, z0 + room.z() - 1.5);
                        LiftVisualTour.look(context, new Vec3(x0 + room.x() + 4, entry.y + 1.4, z0 + room.z() - 2));
                        context.waitTicks(20);
                        context.takeScreenshot(name + "-aisle");
                        if (serviceReview) continue;
                        return;
                    }
                    context.takeScreenshot("review-" + seed + "-" + room.template());
                    if (room.template() == dev.waterbucket.liminal.generation.RoomTemplate.EXECUTIVE_OFFICE) {
                        var phone = dev.waterbucket.liminal.generation.OfficeFixtures.extension(room);
                        var handset = new Vec3(x0 + phone.x() + .5, Pocket.BASE_Y + 2.1, z0 + phone.z() + .5);
                        var stand = new Vec3(handset.x, Pocket.BASE_Y + 1, handset.z - 1.65);
                        session.getServer().runCommand("execute in waterbucket_liminal:complex run tp @a "
                                + stand.x + " " + stand.y + " " + stand.z);
                        context.waitFor(client -> client.player.position().distanceToSqr(stand) < .15, 400);
                        LiftVisualTour.look(context, handset);
                        context.waitTicks(18);
                        context.takeScreenshot("executive-extension-" + seed);
                    }
                }
                return;
            }
            if (dark) {
                session.getServer().runOnServer(OfficeTestInspection::darken);
                context.waitFor(client -> Atmosphere.status().mainsOffline(), 120);
                context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                context.waitFor(client -> Atmosphere.status().beam(), 120);
            }
            var openOffice = floor.rooms().stream().filter(room -> room.template() == RoomTemplate.OPEN_OFFICE)
                    .findFirst().orElseThrow();
            var privateOffice = floor.rooms().stream().filter(room -> room.template() == RoomTemplate.PRIVATE_OFFICES)
                    .findFirst().orElseThrow();
            if (Boolean.getBoolean("waterbucket_liminal.office_beam_comparison")) {
                var pocket = new Pocket(x0 / 1024 - 1, z0 / 1024 - 1);
                var desk = OfficeFurniture.plan(floor, Blueprint.of(floor), pocket).values().stream()
                        .flatMap(java.util.Collection::stream)
                        .filter(piece -> piece.model().asset().id().equals("meridian_series_140_desk_optimized")
                                && piece.turn() == 0 && piece.position().x > x0 + openOffice.left()
                                && piece.position().x < x0 + openOffice.right()
                                && piece.position().z > z0 + openOffice.north()
                                && piece.position().z < z0 + openOffice.south())
                        .min(java.util.Comparator.comparingDouble(piece -> piece.position().distanceToSqr(
                                x0 + openOffice.x() + 6, Pocket.BASE_Y + 1, z0 + openOffice.z())))
                        .orElseThrow();
                Vec3 camera = comparisonCamera(desk.position().add(.6, 0, 2.2));
                session.getServer().runCommand("execute in waterbucket_liminal:complex run tp @a "
                        + camera.x + " " + camera.y + " " + camera.z + " 180 18");
                context.waitFor(client -> client.player != null && client.player.position().distanceToSqr(camera) < .04
                        && client.levelRenderer.isSectionCompiled(client.player.blockPosition()), 600);
                if (!Atmosphere.status().mainsOffline()) session.getServer().runOnServer(OfficeTestInspection::darken);
                context.waitTicks(45);
                if (Atmosphere.status().beam()) {
                    context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                    context.waitFor(client -> !Atmosphere.status().beam(), 120);
                }
                context.takeScreenshot("office-comparison-off");
                ExpeditionClientTest.measureFrameTime(context, "Office comparison beam off");
                context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                context.waitFor(client -> Atmosphere.status().beam(), 120);
                context.waitTicks(10);
                context.takeScreenshot("office-comparison-on");
                ExpeditionClientTest.measureFrameTime(context, "Office comparison beam on");
                System.out.println("OFFICE_COMPARISON_CAMERA " + camera + " yaw=180 pitch=18");
                if (floor.architecture().refinedVisuals()) {
                    var side = camera.add(1.1, 0, 1.8);
                    session.getServer().runCommand("execute in waterbucket_liminal:complex run tp @a "
                            + side.x + " " + side.y + " " + side.z);
                    context.waitFor(client -> client.player.position().distanceToSqr(side) < .04, 300);
                    context.runOnClient(client -> client.player.lookAt(EntityAnchorArgument.Anchor.EYES,
                            desk.position().add(.66, .78, .43)));
                    context.waitTicks(30);
                    context.takeScreenshot("office-comparison-side");
                    var port = floor.architecture().primary(openOffice.id());
                    var doorway = new Vec3(x0 + port.x() + 1, Pocket.BASE_Y + 1, spineZ);
                    session.getServer().runCommand("execute in waterbucket_liminal:complex run tp @a "
                            + doorway.x + " " + doorway.y + " " + doorway.z);
                    context.waitFor(client -> client.player.position().distanceToSqr(doorway) < .04, 300);
                    look(context, doorway.x - .48, z0 + port.z() + .5, -.25);
                    context.waitTicks(30);
                    context.takeScreenshot("office-comparison-jamb");
                }
                return;
            }
            var openPort = floor.architecture().primary(openOffice.id());
            var privatePort = floor.architecture().primary(privateOffice.id());
            double openX = x0 + openPort.x() + 1;
            double privateX = x0 + privatePort.x() + 1;
            session.getServer().runCommand("execute in waterbucket_liminal:complex run tp @a "
                    + openX + " " + (Pocket.BASE_Y + 1) + " " + spineZ);
            context.waitFor(client -> client.player != null && Math.abs(client.player.getX() - openX) < .15
                    && Math.abs(client.player.getZ() - spineZ) < .15
                    && client.levelRenderer.isSectionCompiled(client.player.blockPosition()), 600);
            context.waitTicks(20);
            marker("START", seed, dark);
            if (floor.architecture().finishedOpenings()) {
                double hallApproach = z0 + openPort.z() + 1.75;
                OfficeTour.walk(context, openX, hallApproach);
                var pocket = new Pocket(x0 / 1024 - 1, z0 / 1024 - 1);
                var door = OfficeFurniture.plan(floor, Blueprint.of(floor), pocket).values().stream()
                        .flatMap(java.util.Collection::stream)
                        .filter(SharedFurniture::isOperableOfficeDoor)
                        .filter(piece -> Math.abs(piece.components().getDoubleOr("frame_z", 0)
                                - (z0 + openPort.z() + .5)) < .01
                                && Math.abs(piece.renderBounds().getCenter().x - openX) < .25)
                        .findFirst().orElseThrow();
                operate(context, door, false);
                context.takeScreenshot("commercial-" + seed + "-closed-door");
                operate(context, door, true);
            }
            double openZ = z0 + openOffice.z() + .5;
            OfficeTour.walk(context, openX, openZ);
            look(context, x0 + openOffice.right() - 5, openZ - 2, -.35);
            context.waitTicks(32);
            context.takeScreenshot("commercial-" + seed + "-open-office");
            OfficeTour.walk(context, openX, spineZ);
            double lead = Math.copySign(Math.min(12, Math.abs(privateX - openX) / 2), privateX - openX);
            walkHall(context, openX + lead, spineZ);
            look(context, privateX, spineZ, 0);
            context.waitTicks(20);
            context.takeScreenshot("commercial-" + seed + "-hallway");
            walkHall(context, privateX, spineZ);
            look(context, openX, spineZ, 0);
            context.waitTicks(20);
            context.takeScreenshot("commercial-" + seed + "-hallway-return");
            OfficeTour.walk(context, privateX, z0 + privateOffice.z() + .5);
            double privateCenter = x0 + privateOffice.x() + .5;
            OfficeTour.walk(context, privateCenter, z0 + privateOffice.z() + .5);
            if (floor.architecture().benchmarkFitOut()) {
                double rearWall = z0 + privateOffice.south();
                OfficeTour.walk(context, privateCenter - 1.65, z0 + privateOffice.z() + .5);
                look(context, privateCenter + .25, rearWall - 2, -.5);
            } else {
                double nearBackWall = z0 + privateOffice.south() - 1.05;
                OfficeTour.walk(context, privateCenter, nearBackWall);
                int variant = Math.floorMod(seed + privateOffice.id(), 3);
                look(context, x0 + (variant == 0 ? privateOffice.left() + 4.5 : privateOffice.right() - 4.5),
                        z0 + privateOffice.south() - 3, -.55);
            }
            context.waitTicks(32);
            context.takeScreenshot("commercial-" + seed + "-private-office");
            if (floor.architecture().finishedOpenings()) {
                double roomCenterZ = z0 + privateOffice.z() + .5;
                OfficeTour.walk(context, privateCenter, roomCenterZ);
                OfficeTour.walk(context, privateX, roomCenterZ);
                OfficeTour.walk(context, privateX, z0 + privatePort.z() + 2.15);
                var planned = OfficeFurniture.plan(floor, Blueprint.of(floor), new Pocket(x0 / 1024 - 1, z0 / 1024 - 1));
                var door = planned.values().stream().flatMap(java.util.Collection::stream)
                        .filter(SharedFurniture::isOperableOfficeDoor)
                        .filter(piece -> Math.abs(piece.components().getDoubleOr("frame_z", 0) - (z0 + privatePort.z() + .5)) < .01
                                && Math.abs(piece.renderBounds().getCenter().x - privateX) < .25)
                        .findFirst().orElseThrow();
                operate(context, door, false);
                persistedDoorCell = BlockPos.containing(privateX, Pocket.BASE_Y + 2, z0 + privatePort.z() + .5);
                persistedDoorId = door.id();
                context.takeScreenshot("commercial-" + seed + "-door-closed-from-room");
            }
            marker("END", seed, dark);
            var pocket = new Pocket(x0 / 1024 - 1, z0 / 1024 - 1);
            var expected = OfficeFurniture.plan(floor, Blueprint.of(floor), pocket).entrySet().stream()
                    .filter(cell -> cell.getValue().stream().anyMatch(instance ->
                            instance.model().asset().id().equals("meridian_m17_crt_optimized")))
                    .min(java.util.Comparator.comparingDouble(cell -> Math.hypot(
                            cell.getKey().getX() - privateCenter, cell.getKey().getZ() - z0 - privateOffice.z())))
                    .orElseThrow();
            furnitureCell = expected.getKey();
            furnitureId = expected.getValue().stream()
                    .filter(instance -> instance.model().asset().id().equals("meridian_m17_crt_optimized"))
                    .findFirst().orElseThrow().id();
            visit = "execute in waterbucket_liminal:complex run tp @a " + privateX
                    + " " + (Pocket.BASE_Y + 1) + " " + (z0 + privateOffice.z() + .5);
            session.getServer().runCommand(visit);
            awaitFurniture(context, furnitureCell, furnitureId);
            save = session.getWorldSave();
        }
        try (var reopened = save.open()) {
            context.waitFor(client -> client.player != null && FieldEquipment.floorView().seed() == seed, 1200);
            reopened.getServer().runCommand(visit);
            awaitFurniture(context, furnitureCell, furnitureId);
            if (persistedDoorCell != null) {
                var doorCell = persistedDoorCell;
                var doorId = persistedDoorId;
                boolean closed = reopened.getServer().computeOnServer(server -> {
                    var level = server.getLevel(dev.waterbucket.liminal.dimension.ComplexDimension.KEY);
                    level.getChunkAt(doorCell);
                    return SharedFurniture.at(level, doorCell).stream().anyMatch(member ->
                            member.id().equals(doorId) && !SharedFurniture.isOpenOfficeDoor(member)
                                    && !dev.waterbucket.liminal.foundation.OfficeDoor.intermediate(member));
                });
                if (!closed) throw new AssertionError("Closed doorway did not survive server restart");
                System.out.println("OFFICE_DOOR_RELOAD id=" + doorId + " state=closed");
            }
            System.out.println("OFFICE_RELOAD seed=" + seed + " shared instance survived save reopen");
        }
    }

    static void operate(ClientGameTestContext context,
                                dev.waterbucket.liminal.foundation.FurnitureInstance original, boolean open) {
        var cell = BlockPos.containing(original.renderBounds().getCenter().x, original.position().y + 1,
                original.components().getDoubleOr("frame_z", 0));
        var current = context.computeOnClient(client -> SharedFurniture.at(client.level, cell).stream()
                .filter(piece -> piece.id().equals(original.id())).findFirst().orElseThrow());
        boolean aimed = context.computeOnClient(client -> {
            for (var box : current.model().asset().collision()) {
                var aim = current.transform((box[0] + box[3]) / 2, (box[1] + box[4]) / 2, (box[2] + box[5]) / 2);
                client.player.lookAt(EntityAnchorArgument.Anchor.EYES, aim);
                var target = dev.waterbucket.liminal.interaction.FieldTarget.resolve(client.player, null);
                if (target == null) continue;
                var door = dev.waterbucket.liminal.interaction.FieldTarget.furnitureDoor(client.player, target.block());
                if (door != null && door.id().equals(original.id())) return true;
            }
            return false;
        });
        if (!aimed) throw new AssertionError("Could not aim at the office door");
        context.waitTicks(8);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.waitFor(client -> SharedFurniture.at(client.level, cell).stream()
                .anyMatch(piece -> piece.id().equals(original.id())
                        && dev.waterbucket.liminal.foundation.OfficeDoor.intermediate(piece)), 60);
        context.waitFor(client -> SharedFurniture.at(client.level, cell).stream()
                .anyMatch(piece -> piece.id().equals(original.id()) && !dev.waterbucket.liminal.foundation.OfficeDoor.intermediate(piece)
                        && SharedFurniture.isOpenOfficeDoor(piece) == open), 120);
        context.waitTicks(12);
    }

    private static Vec3 comparisonCamera(Vec3 fallback) {
        String coordinates = System.getProperty("waterbucket_liminal.office_comparison_camera");
        if (coordinates == null) return fallback;
        var axes = coordinates.split(",");
        if (axes.length != 3) throw new IllegalArgumentException("Expected three comma-separated camera coordinates");
        return new Vec3(Double.parseDouble(axes[0]), Double.parseDouble(axes[1]), Double.parseDouble(axes[2]));
    }

    static void walkHall(ClientGameTestContext context, double targetX, double z) {
        double x = context.computeOnClient(client -> client.player.getX());
        while (Math.abs(targetX - x) > 12) {
            x += Math.copySign(12, targetX - x);
            awaitHallSection(context, x, z);
            OfficeTour.walk(context, x, z);
        }
        awaitHallSection(context, targetX, z);
        OfficeTour.walk(context, targetX, z);
    }

    private static void awaitHallSection(ClientGameTestContext context, double x, double z) {
        var floor = BlockPos.containing(x, Pocket.BASE_Y, z);
        if (LiftVisualTour.ACCEPTANCE) {
            look(context, x, z, 0);
            context.waitTicks(4);
            System.out.println("HALL " + floor + context.computeOnClient(client ->
                    " loaded=" + client.level.hasChunkAt(floor)
                    + " floor=" + client.level.getBlockState(floor)
                    + " compiled=" + client.levelRenderer.isSectionCompiled(floor.above())));
        }
        context.waitFor(client -> client.level != null && client.level.hasChunkAt(floor)
                && !client.level.getBlockState(floor).isAir(), 600);
    }

    private static void awaitFurniture(ClientGameTestContext context, BlockPos cell, UUID id) {
        context.waitFor(client -> client.level != null && SharedFurniture.at(client.level, cell).stream()
                .anyMatch(instance -> instance.id().equals(id)), 1200);
    }

    private static void look(ClientGameTestContext context, double x, double z, double heightOffset) {
        context.runOnClient(client -> client.player.lookAt(EntityAnchorArgument.Anchor.EYES,
                new Vec3(x, client.player.getEyeY() + heightOffset, z)));
    }

    private static void marker(String phase, long seed, boolean dark) {
        System.out.printf("OFFICE_WALK_%s seed=%d dark=%b epoch=%d%n", phase, seed, dark, System.currentTimeMillis());
    }
}
