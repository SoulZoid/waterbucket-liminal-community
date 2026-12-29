package dev.waterbucket.liminal.server;

import com.mojang.authlib.GameProfile;
import dev.waterbucket.liminal.audio.AcousticGraph;
import dev.waterbucket.liminal.audio.ExpeditionAcoustics;
import dev.waterbucket.liminal.audio.NoiseHistory;
import dev.waterbucket.liminal.dimension.ComplexDimension;
import dev.waterbucket.liminal.anomaly.Anomaly;
import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.corruption.Corruption;
import dev.waterbucket.liminal.generation.Facing;
import dev.waterbucket.liminal.generation.NativeRoom;
import dev.waterbucket.liminal.server.ExpeditionStore.Footprint;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.expedition.ExpeditionRoster;
import dev.waterbucket.liminal.expedition.Expeditions.Run;
import dev.waterbucket.liminal.generation.Surface;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import dev.waterbucket.liminal.foundation.Interactive;
import dev.waterbucket.liminal.foundation.OfficeDoor;
import dev.waterbucket.liminal.foundation.SharedFurniture;
import dev.waterbucket.liminal.foundation.DrawerLoot;
import dev.waterbucket.liminal.foundation.FoundationCatalog;
import dev.waterbucket.liminal.foundation.FurnitureInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;

public final class ExpeditionGameTest {
    @GameTest
    public void residentLosesSightAcrossSolidWall(GameTestHelper helper) {
        var level = helper.getLevel().getServer().getLevel(ComplexDimension.KEY);
        var player = new ServerPlayer(level.getServer(), level,
                new GameProfile(UUID.randomUUID(), "SightFixture"), ClientInformation.createDefault());
        var resident = Stalker.TYPE.create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
        // Stay clear of the test framework barrier shell and the active office footprints.
        var base = new BlockPos(10, Pocket.BASE_Y + 40, 10);
        level.getChunkAt(base);
        var origin = net.minecraft.world.phys.Vec3.atBottomCenterOf(base);
        resident.snapTo(origin);
        player.setPos(origin.add(0, 0, 3));
        var party = java.util.List.of(player);
        helper.assertTrue(resident.hasLineOfSight(player), Component.literal("Fixture obstructed " + resident.position() + " to " + player.position()));
        for (int i = 0; i < 6; i++) resident.watch(level, party, java.util.List.of());
        helper.assertTrue(resident.pursuing(), Component.literal("Clear view failed to trigger pursuit"));
        var wall = base.south();
        var old = level.getBlockState(wall.above());
        var upper = level.getBlockState(wall.above(2));
        try {
            level.setBlock(wall.above(), Blocks.STONE.defaultBlockState(), 2);
            level.setBlock(wall.above(2), Blocks.STONE.defaultBlockState(), 2);
            player.setPos(origin.add(0, 0, 2));
            float health = player.getHealth();
            resident.watch(level, party, java.util.List.of());
            helper.assertFalse(resident.pursuing(), Component.literal("Pursuit retained vision through wall"));
            helper.assertTrue(player.getHealth() == health, Component.literal("A wall prevents melee at striking distance"));
        } finally {
            level.setBlock(wall.above(), old, 2);
            level.setBlock(wall.above(2), upper, 2);
            resident.discard();
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 110)
    public void residentOperatesUnlockedDoorAtHeardArrival(GameTestHelper helper) {
        var model = dev.waterbucket.liminal.foundation.FoundationCatalog.get("meridian_d_solid");
        if (model == null) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var fixture = helper.absolutePos(new BlockPos(0, 355, 0));
        // Keep the entire crossing in the structure's ticking chunk regardless
        // of where the test runner places the structure relative to chunk edges.
        var chunk = new ChunkPos(fixture);
        var base = new BlockPos(chunk.getMiddleBlockX(), fixture.getY(), chunk.getMiddleBlockZ());
        var origin = Vec3.atLowerCornerOf(base).add(0, 0, .4);
        for (var pos : BlockPos.betweenClosed(base.offset(-1, -1, -3), base.offset(2, -1, 4))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        var state = new CompoundTag();
        double z = origin.z + .103;
        state.putDouble("frame_z", z);
        state.putDouble("width", 1.39);
        state.putDouble("height", 1.18);
        // Scale the initial footprint and collision together, as generation does.
        var door = new FurnitureInstance(UUID.randomUUID(), model, origin, 0, state);
        for (var pos : BlockPos.betweenClosed(base, base.offset(1, 2, 0))) {
            SharedFurniture.writeGeneratedCell(level, pos, java.util.List.of(door));
        }
        UUID doorId = door.id();
        var closed = currentDoor(level, doorId, base);
        var resident = Stalker.TYPE.create(level, EntitySpawnReason.EVENT);
        resident.snapTo(origin.x + 1, origin.y, z - 1.55, 0, 0);
        helper.assertTrue(level.addFreshEntity(resident), Component.literal("Resident is ticked by the server"));
        var arrival = new Vec3(origin.x + 1, origin.y, z + 2);
        var heard = new AcousticGraph.Perception(arrival, .8f, .7f, 5, null, true);
        var lockedNoise = new ExpeditionAcoustics.HeardNoise(NoiseHistory.Category.DOOR, level.getGameTime(), heard);

        helper.assertTrue(OfficeDoor.setLocked(level, closed, true), Component.literal("Secure the doorway"));
        resident.watch(level, java.util.List.of(), java.util.List.of(lockedNoise));
        var locked = currentDoor(level, doorId, base);
        helper.assertTrue(OfficeDoor.locked(locked) && !OfficeDoor.moving(locked),
                Component.literal("Resident cannot operate a locked leaf"));
        helper.assertTrue(OfficeDoor.setLocked(level, locked, false), Component.literal("Release the lock"));
        var blocker = EntityType.ARMOR_STAND.create(level, EntitySpawnReason.EVENT);
        blocker.setNoGravity(true);
        blocker.snapTo(origin.x + 1, origin.y, z + .21, 0, 0);
        helper.assertTrue(level.addFreshEntity(blocker), Component.literal("Temporary obstruction is tracked"));
        var newNoise = new ExpeditionAcoustics.HeardNoise(NoiseHistory.Category.DOOR, level.getGameTime() + 1, heard);
        resident.watch(level, java.util.List.of(), java.util.List.of(newNoise));
        helper.assertTrue(!OfficeDoor.moving(currentDoor(level, doorId, base)) && !resident.pursuing(),
                Component.literal("Obstruction prevents initial latch motion and noise does not grant sight"));
        helper.runAfterDelay(8, () -> {
            helper.assertTrue(resident.getZ() < z, Component.literal("Resident waits on its original side"));
            blocker.discard();
        });
        helper.runAfterDelay(65, () -> {
            var open = currentDoor(level, doorId, base);
            helper.assertTrue(SharedFurniture.isOpenOfficeDoor(open) && resident.getZ() > z + 1.3,
                    Component.literal("Resident retries the latch and crosses when the sweep clears"
                            + " (pose " + open.model().asset().id() + ", ticks " + resident.tickCount
                            + ", distance through " + (resident.getZ() - z) + ")"));
            SharedFurniture.remove(level, open.anchor(), open.id());
            resident.discard();
            for (var pos : BlockPos.betweenClosed(base.offset(-1, -1, -3), base.offset(2, -1, 4))) {
                level.removeBlock(pos, false);
            }
            helper.succeed();
        });
    }

    @GameTest
    public void freightConnectorRequiresIsolationBeforeReseating(GameTestHelper helper) {
        var level = helper.getLevel().getServer().getLevel(ComplexDimension.KEY);
        var pocket = new Pocket(0, 36);
        var plan = new dev.waterbucket.liminal.generation.Architect(Corruption.DEFAULT, AnomalyPolicy.DEFAULT)
                .commercialOffice(3, 0, null, null);
        var feed = new FreightFeed(pocket, plan);
        var bay = feed.initial();
        for (var cell : feed.cells()) level.getChunkAt(cell);
        feed.install(level, bay);
        try {
            var open = feed.read(level, true, bay);
            helper.assertTrue(bay.coilDisconnected && open.busVolts() >= 20 && !open.powered(),
                    Component.literal("A loose relay plug leaves the bus energized but locks the lift"));
            helper.assertTrue(!feed.seatCoil(level, bay, open), Component.literal("Live bus blocks repair"));
            bay.closed = false;
            feed.controls(level, bay);
            helper.assertTrue(feed.seatCoil(level, bay, feed.read(level, true, bay)),
                    Component.literal("Isolated connector can be seated"));
            helper.assertFalse(feed.seatCoil(level, bay, feed.read(level, true, bay)),
                    Component.literal("Repeat input cannot disconnect or duplicate the repair"));
            var gson = new com.google.gson.Gson();
            var restored = gson.fromJson(gson.toJson(bay), FreightFeed.Bay.class);
            restored.closed = true;
            feed.install(level, restored);
            helper.assertTrue(feed.read(level, true, restored).powered(),
                    Component.literal("Saved connector repair restores relay when the breaker is closed"));
        } finally {
            for (var cell : feed.cells()) level.removeBlock(cell, false);
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 2600)
    public void commercialOfficeFurnitureBuildsAndClears(GameTestHelper helper) {
        if (!dev.waterbucket.liminal.foundation.OfficeFurniture.completeCatalog()) {
            try {
                dev.waterbucket.liminal.foundation.OfficeFurniture.requireCatalog();
                helper.assertTrue(false, Component.literal("Ordinary offices must reject an incomplete Meridian catalog"));
            } catch (IllegalStateException checked) {
                helper.assertTrue(checked.getMessage().contains("Meridian office catalog"),
                        Component.literal("The missing-catalog error tells the player how to recover"));
            }
            helper.succeed();
            return;
        }
        var level = helper.getLevel().getServer().getLevel(ComplexDimension.KEY);
        var workshop = new FloorWorkshop(level);
        validateOffice(helper, level, workshop, new long[]{42, 719, 2087, 5719, 8128}, 0);
    }

    private static void validateOffice(GameTestHelper helper, net.minecraft.server.level.ServerLevel level,
                                       FloorWorkshop workshop, long[] seeds, int index) {
        if (index == seeds.length) {
            helper.succeed();
            return;
        }
        var pocket = new Pocket(Pocket.SLOTS - 1, 0);
        var footprint = new Footprint(pocket, seeds[index], 0, null, null,
                Corruption.DEFAULT, AnomalyPolicy.DEFAULT,
                dev.waterbucket.liminal.generation.OfficeArchitecture.VERSION, true);
        var plan = FloorWorkshop.plan(footprint);
        var shell = dev.waterbucket.liminal.generation.Blueprint.of(plan);
        helper.assertTrue(shell.occupied().stream().noneMatch(voxel -> voxel.surface() == Surface.OFFICE_DIRECTORY
                        || voxel.surface() == Surface.DEPARTURE),
                Component.literal("No freestanding navigation or departure arrows in a fresh office"));
        helper.assertTrue(shell.occupied().stream().noneMatch(voxel -> switch (voxel.surface()) {
            case RECEPTION, LOUNGE_CHAIR, SIDE_TABLE, MEETING_TABLE, WATER_COOLER, COPIER, SHELF -> true;
            default -> false;
        }), Component.literal("Fresh commercial rooms contain no legacy placeholder furniture"));
        long started = System.nanoTime();
        var furniture = dev.waterbucket.liminal.foundation.OfficeFurniture.plan(plan, shell, pocket);
        double furnishingMs = (System.nanoTime() - started) / 1_000_000.0;
        var ids = furniture.values().stream().flatMap(java.util.Collection::stream)
                .map(dev.waterbucket.liminal.foundation.FurnitureInstance::id).collect(java.util.stream.Collectors.toSet());
        var leaves = furniture.values().stream().flatMap(java.util.Collection::stream).distinct()
                .filter(Interactive::tray).toList();
        if (Interactive.CATALOG.containsKey("cabinet")) {
            helper.assertTrue(leaves.size()==3,Component.literal("Print room needs three independently operable trays"));
            long stock = leaves.stream().filter(leaf -> DrawerLoot.present(leaf,1)).count();
            helper.assertTrue(stock<=1,Component.literal("Additional print stock must be scarce"));
            System.out.println("Interactive print seed="+footprint.seed()+" drawers="+leaves.size()+" cells="+stock);
        }
        var repeated = dev.waterbucket.liminal.foundation.OfficeFurniture.plan(plan, shell, pocket);
        helper.assertTrue(furniture.equals(repeated), Component.literal("Furniture positions and UUIDs reproduce"));
        if (dev.waterbucket.liminal.foundation.MeridianWorkstation.installed()) {
            helper.assertTrue(ids.size() >= 200, Component.literal("A private office floor contains at least 200 Meridian instances"));
            var assets = furniture.values().stream().flatMap(java.util.Collection::stream)
                    .map(member -> member.model().asset().id()).collect(java.util.stream.Collectors.toSet());
            for (String asset : java.util.List.of("meridian_series_140_desk_optimized", "meridian_tower_power_cable",
                    "meridian_d_solid_open", "meridian_w270_observation", "meridian_l210_locker", "f120_recessed_fixture")) {
                helper.assertTrue(assets.contains(asset), Component.literal("Missing generated Meridian model " + asset));
            }
        }
        var stores = plan.rooms().stream().filter(room -> room.template()
                == dev.waterbucket.liminal.generation.RoomTemplate.STORAGE).findFirst().orElseThrow();
        var lockers = furniture.values().stream().flatMap(java.util.Collection::stream).distinct()
                .filter(member -> member.model().asset().id().equals("meridian_l210_locker"))
                .filter(member -> member.position().x - pocket.x() > stores.left()
                        && member.position().x - pocket.x() < stores.right()
                        && member.position().z - pocket.z() > stores.north()
                        && member.position().z - pocket.z() < stores.south()).toList();
        helper.assertTrue(lockers.size() == 3 && lockers.stream().allMatch(locker ->
                locker.renderBounds().minZ >= pocket.z() + stores.north() + 4),
                Component.literal("Three lockers must clear the Stores approach"));
        var privateOffice = plan.rooms().stream().filter(room -> room.template()
                == dev.waterbucket.liminal.generation.RoomTemplate.PRIVATE_OFFICES).findFirst().orElseThrow();
        var privateAssets = furniture.entrySet().stream().filter(entry -> {
            int x = entry.getKey().getX() - pocket.x();
            int z = entry.getKey().getZ() - pocket.z();
            return x > privateOffice.left() && x < privateOffice.right()
                    && z > privateOffice.north() && z < privateOffice.south();
        }).flatMap(entry -> entry.getValue().stream()).map(member -> member.model().asset().id())
                .collect(java.util.stream.Collectors.toSet());
        for (String asset : java.util.List.of("meridian_series_140_desk_optimized", "meridian_m17_crt_optimized",
                "meridian_m420_tower", "meridian_k104_keyboard", "meridian_m2_mouse",
                "meridian_task_210_chair_optimized", "meridian_crt_power_cable", "meridian_tower_power_cable",
                "meridian_p140_panel_150", "meridian_f400_filing_cabinet")) {
            helper.assertTrue(privateAssets.contains(asset), Component.literal("Private office is missing " + asset));
        }
        var completed = new AtomicBoolean();
        long tick = level.getGameTime();
        long build = System.nanoTime();
        workshop.write(footprint, false, () -> completed.set(true));
        tickLegacyClear(helper, workshop, completed, () -> {
            double buildMs = (System.nanoTime() - build) / 1_000_000.0;
            var feed = new FreightFeed(pocket, plan);
            var bay = feed.initial();
            for (var cell : feed.cells()) {
                helper.assertTrue(level.getBlockState(cell).isAir(), Component.literal("Plant overlaps shell " + cell));
            }
            feed.install(level, bay);
            var routes = dev.waterbucket.liminal.expedition.ObjectiveRoutes.load("office_routes",
                    dev.waterbucket.liminal.expedition.EnvironmentRegistry.builtIn().get("meridian_office").objectives());
            feed.display(level, java.util.Map.of(), routes);
            helper.assertTrue(feed.stationPosition(level, "manifest", false) != null
                            && feed.stationPosition(level, "isolate", false) != null
                            && feed.stationPosition(level, "prime", true) == null,
                    Component.literal("Idle machinery sources must match installed controls"));
            var complete = new java.util.HashMap<String,String>();
            for (var cell : feed.cells()) {
                String key = feed.station(cell);
                if (key == null) continue;
                helper.assertTrue(dev.waterbucket.liminal.dimension.PlantBlocks.isControl(level.getBlockState(cell))
                                == java.util.Set.of("manifest", "isolate", "prime").contains(key),
                        Component.literal("Wrong initial interlock " + key));
                complete.put(key, "online");
            }
            helper.assertTrue(complete.size() == 6, Component.literal("Missing dispatch panel"));
            feed.display(level, java.util.Map.of("manifest", "online", "isolate", "online", "prime", "online"), routes);
            for (var cell : feed.cells()) if (feed.station(cell) != null) {
                helper.assertTrue(dev.waterbucket.liminal.dimension.PlantBlocks.isControl(level.getBlockState(cell))
                                == java.util.Set.of("endorse", "service").contains(feed.station(cell)),
                        Component.literal("Wrong intermediate interlock"));
            }
            helper.assertTrue(feed.stationPosition(level, "manifest", false) == null
                            && feed.stationPosition(level, "isolate", false) == null
                            && feed.stationPosition(level, "prime", true) != null,
                    Component.literal("Silence printer and drain after use, locate the active compressor"));
            feed.display(level, complete, routes);
            for (var cell : feed.cells()) if (feed.station(cell) != null) {
                helper.assertTrue(!dev.waterbucket.liminal.dimension.PlantBlocks.isControl(level.getBlockState(cell)),
                        Component.literal("Latched control still interactive " + cell));
            }
            helper.assertTrue(!feed.read(level, true, bay).powered(), Component.literal("Landing must begin cold"));
            var owner = dev.waterbucket.liminal.survival.PhysicalKit.migrate(0, 420, 1, 0);
            if (bay.battery != null) helper.assertTrue(bay.exchange(owner), Component.literal("Empty reserve ejects"));
            helper.assertTrue(bay.exchange(owner), Component.literal("Compatible spare fits"));
            feed.controls(level, bay);
            var reading = feed.read(level, true, bay);
            helper.assertTrue(reading.powered() && reading.onBattery(), Component.literal("Reserve must power relay"));
            feed.indicate(level, true);
            var online = java.util.Map.of("main_power", "online", "control_bus", "online", "freight_feed", "online");
            feed.diagnose(level, bay, false, DispatchPower.select(false, reading, routes, online));
            helper.assertTrue(level.getBlockState(feed.at(FreightFeed.SOCKET - 1))
                    == dev.waterbucket.liminal.dimension.PlantBlocks.state("fault_main", net.minecraft.core.Direction.NORTH),
                    Component.literal("A control battery cannot run the traction motor"));
            feed.diagnose(level, bay, true, DispatchPower.select(true, reading, routes, online));
            helper.assertTrue(level.getBlockState(feed.at(FreightFeed.SOCKET - 1))
                    == dev.waterbucket.liminal.dimension.PlantBlocks.state("fault_reserve", net.minecraft.core.Direction.NORTH),
                    Component.literal("Annunciator reports reserve power"));
            var coil = feed.at(FreightFeed.COIL).above();
            var old = level.getBlockState(coil);
            level.setBlock(coil, Blocks.AIR.defaultBlockState(), 2);
            helper.assertTrue(!feed.read(level, true, bay).powered(), Component.literal("Missing connector cuts both sources"));
            level.setBlock(coil, old, 2);
            var gson = new com.google.gson.Gson();
            var restoredFeed = gson.fromJson(gson.toJson(bay), FreightFeed.Bay.class);
            feed.install(level, restoredFeed);
            helper.assertTrue(reading.equals(feed.read(level, true, restoredFeed)), Component.literal("Reading changed after load"));
            for (var cell : feed.cells()) {
                var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(cell).getBlock());
                helper.assertTrue(id.getNamespace().equals("waterbucket_liminal"), Component.literal("Foreign device " + id));
            }
            for (var port : plan.architecture().ports()) {
                double x = pocket.x() + port.x() + 1, z = pocket.z() + port.z() + .5;
                int y = Pocket.BASE_Y + 1;
                helper.assertTrue(level.noCollision(null, new net.minecraft.world.phys.AABB(
                                x - .3, y, z - .3, x + .3, y + 1.8, z + .3)),
                        Component.literal("Player collision clearance at " + port));
            }
            var spine = plan.architecture().halls().getFirst();
            int middle = (spine.north() + spine.south()) / 2;
            double spineZ = pocket.z() + middle + .5;
            int y = Pocket.BASE_Y + 1;
            for (int x = spine.left(); x <= spine.right(); x++) {
                var floorCell = new BlockPos(pocket.x() + x, y - 1, pocket.z() + middle);
                level.getChunkAt(floorCell);
                helper.assertTrue(level.getBlockState(floorCell).is(LiminalBlocks.state(Surface.OFFICE_CARPET).getBlock()),
                        Component.literal("Continuous carpet at " + floorCell.toShortString()));
                double worldX = floorCell.getX() + .5;
                helper.assertTrue(level.noCollision(null, new net.minecraft.world.phys.AABB(
                                worldX - .5, y, spineZ - .6, worldX + .5, y + 1.8, spineZ + .6)),
                        Component.literal("Clear hallway at " + floorCell.toShortString()));
            }
            for (int wallZ : new int[]{spine.north() - 1, spine.south() + 1}) {
                for (int x = spine.left(); x <= spine.right(); x++) {
                    for (int wallY = 1; wallY <= 3; wallY++) {
                        if (shell.get(x, wallY, wallZ) != Surface.OFFICE_PAINT) continue;
                        var wallCell = new BlockPos(pocket.x() + x, Pocket.BASE_Y + wallY, pocket.z() + wallZ);
                        level.getChunkAt(wallCell);
                        helper.assertTrue(level.getBlockState(wallCell).is(LiminalBlocks.state(Surface.OFFICE_PAINT).getBlock()),
                                Component.literal("Generated hallway wall at " + wallCell.toShortString()));
                    }
                }
            }
            var hallLight = shell.occupied().stream().filter(voxel -> voxel.surface() == Surface.OFFICE_LIGHT_SOURCE
                    && voxel.z() >= plan.architecture().halls().getFirst().north()
                    && voxel.z() <= plan.architecture().halls().getFirst().south()).findFirst().orElseThrow();
            var lightPos = new BlockPos(pocket.x() + hallLight.x(), Pocket.BASE_Y + hallLight.y(), pocket.z() + hallLight.z());
            helper.assertTrue(level.getBlockState(lightPos).getLightEmission() == 15,
                    Component.literal("The commercial hallway fixture is powered"));
            for (var cell : furniture.entrySet()) {
                level.getChunkAt(cell.getKey());
                var placed = dev.waterbucket.liminal.foundation.SharedFurniture.at(level, cell.getKey());
                helper.assertTrue(cell.getValue().equals(placed), Component.literal("Furniture differs at " + cell.getKey().toShortString()
                                + " on seed " + footprint.seed() + ": expected " + cell.getValue() + ", got " + placed
                                + " in " + level.getBlockState(cell.getKey())));
            }
            var lift = dev.waterbucket.liminal.generation.LiftLayout.at(plan, plan.exit());
            double liftX = pocket.x() + lift.x() + 1;
            double liftZ = pocket.z() + lift.z() + .54;
            var liftLane = new net.minecraft.world.phys.AABB(liftX - .3, y + .04, liftZ - .1,
                    liftX + .3, y + 1.8, liftZ + .1);
            helper.assertTrue(!level.noCollision(null, liftLane), Component.literal("Closed lift leaves block the center"));
            helper.assertTrue(dev.waterbucket.liminal.foundation.LiftFurniture.step(level, plan, pocket, plan.exit(), 0, .5)
                            && dev.waterbucket.liminal.foundation.LiftFurniture.step(level, plan, pocket, plan.exit(), .5, 1)
                            && dev.waterbucket.liminal.foundation.LiftFurniture.open(level, plan, pocket, plan.exit())
                            && level.noCollision(null, liftLane),
                    Component.literal("Sliding leaves clear the center and remain indexed in their pockets"));
            helper.assertTrue(dev.waterbucket.liminal.foundation.LiftFurniture.step(level, plan, pocket, plan.exit(), 1, 0)
                            && !level.noCollision(null, liftLane),
                    Component.literal("Lift collision follows the closed pose"));
            var openDoors = furniture.values().stream().flatMap(java.util.Collection::stream).distinct()
                    .filter(dev.waterbucket.liminal.foundation.SharedFurniture::isOperableOfficeDoor).toList();
            helper.assertTrue(!openDoors.isEmpty(), Component.literal("The floor has operable doors"));
            var restored = dev.waterbucket.liminal.foundation.OfficeFurniture.plan(plan, shell, pocket);
            var persisted = openDoors.getFirst();
            dev.waterbucket.liminal.foundation.OfficeFurniture.restoreClosedDoors(restored, java.util.Set.of(persisted.id()));
            helper.assertTrue(restored.values().stream().flatMap(java.util.Collection::stream)
                    .filter(piece -> piece.id().equals(persisted.id()))
                    .allMatch(piece -> !dev.waterbucket.liminal.foundation.SharedFurniture.isOpenOfficeDoor(piece)),
                    Component.literal("A closed door is rebuilt in its saved pose"));
            var animateCell = BlockPos.containing(persisted.renderBounds().getCenter().x, persisted.position().y + 1,
                    persisted.components().getDoubleOr("frame_z", 0));
            startDoorSwing(helper, level, persisted, animateCell);
            tickWorkshopDoor(helper, level, persisted.id(), animateCell);
            helper.runAfterDelay(14, () -> {
                var swung = currentDoor(level, persisted.id(), animateCell);
                helper.assertTrue(!SharedFurniture.isOpenOfficeDoor(swung) && !OfficeDoor.intermediate(swung),
                        Component.literal("The server advances the door to its closed pose"));
                startDoorSwing(helper, level, swung, animateCell);
                tickWorkshopDoor(helper, level, swung.id(), animateCell);
                helper.runAfterDelay(14, () -> {
                    var reopenedDoor = currentDoor(level, persisted.id(), animateCell);
                    helper.assertTrue(SharedFurniture.isOpenOfficeDoor(reopenedDoor),
                            Component.literal("The server advances the door back to its open pose"));
                    for (var door : openDoors) {
                        double mid = Math.rint(door.renderBounds().getCenter().x);
                        double plane = door.components().getDoubleOr("frame_z", 0);
                        double base = door.position().y;
                        for (double offset : new double[]{-.15, 0, .15}) {
                            var passage = new net.minecraft.world.phys.AABB(mid + offset - .3, base + .001, plane - 1.3,
                                    mid + offset + .3, base + 2.45, plane + 1.3);
                            helper.assertTrue(level.noCollision(null, passage),
                                    Component.literal("Doorway accommodates player and resident at " + offset + " turn " + door.turn()));
                        }
                    }
                    System.out.printf(java.util.Locale.ROOT,
                            "OFFICE_METRIC seed=%d instances=%d cells=%d furniture_ms=%.2f workshop_ms=%.2f workshop_ticks=%d avg_tick_ms=%.3f%n",
                            footprint.seed(), ids.size(), furniture.size(), furnishingMs, buildMs, level.getGameTime() - tick,
                            level.getServer().getAverageTickTimeNanos() / 1_000_000.0);
                    for (var leaf : leaves) {
                        helper.assertTrue(Interactive.toggle(level,leaf) && !Interactive.toggle(level,leaf),
                                Component.literal("Generated tray failed to reject a second claim"));
                    }
                    var pusher = new ServerPlayer(level.getServer(), level,
                            new GameProfile(UUID.randomUUID(), "DoorFixture"), ClientInformation.createDefault());
                    pusher.setLastClientInput(new net.minecraft.world.entity.player.Input(true, false, false, false, false, false, false));
                    var samples = openDoors.stream().filter(d -> !d.id().equals(persisted.id())).toList();
                    for (var door : samples) {
                        var pose = pressLeaf(level, pusher, door, true);
                        helper.assertTrue(OfficeDoor.intermediate(pose) && !OfficeDoor.moving(pose),
                                Component.literal("Forward pressure must displace an open leaf one step, turn " + door.turn()));
                        helper.assertTrue(pressLeaf(level, pusher, pose, false).equals(pose),
                                Component.literal("Opposed pressure cannot reverse twice in a tick"));
                    }
                    helper.runAfterDelay(1, () -> {
                        for (var door : samples) {
                            var pose = currentDoor(level, door.id(), door.anchor());
                            var reopened = pressLeaf(level, pusher, pose, false);
                            helper.assertTrue(SharedFurniture.isOpenOfficeDoor(reopened),
                                    Component.literal("Pressure from the other side reopens the leaf, turn " + door.turn()));
                        }
                        var cleared = new AtomicBoolean();
                        workshop.write(footprint, true, () -> cleared.set(true));
                        helper.runAfterDelay(1, () -> tickLegacyClear(helper, workshop, cleared, () -> {
                            for (var cell : feed.cells()) {
                                helper.assertTrue(level.getBlockState(cell).isAir(), Component.literal("Feed left after retirement"));
                            }
                            for (var cell : furniture.keySet()) {
                                helper.assertTrue(level.getBlockState(cell).isAir(), Component.literal("Retirement cleared a furniture cell"));
                            }
                            helper.runAfterDelay(1, () -> validateOffice(helper, level, workshop, seeds, index + 1));
                        }));
                    });
                });
            });
        });
    }

    @GameTest
    public void doorImpactRespectsLocksAndObstruction(GameTestHelper helper) {
        var model = dev.waterbucket.liminal.foundation.FoundationCatalog.get("meridian_d_solid");
        if (model == null) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var base = helper.absolutePos(new BlockPos(0, 360, 0));
        var player = new ServerPlayer(level.getServer(), level,
                new GameProfile(UUID.randomUUID(), "ImpactFixture"), ClientInformation.createDefault());
        var rival = new ServerPlayer(level.getServer(), level,
                new GameProfile(UUID.randomUUID(), "ImpactRival"), ClientInformation.createDefault());
        var doors = new java.util.ArrayList<dev.waterbucket.liminal.foundation.FurnitureInstance>();
        for (int turn : new int[]{0, 2}) {
            var pos = new net.minecraft.world.phys.Vec3(base.getX() + turn * 2, base.getY(), base.getZ() + .4);
            level.getChunkAt(BlockPos.containing(pos));
            var door = SharedFurniture.place(level, model, pos, turn);
            var state = door.components();
            state.putDouble("frame_z", pos.z + .103);
            SharedFurniture.setComponents(level, door.anchor(), door.id(), state);
            door = currentDoor(level, door.id(), door.anchor());

            placeDoorPusher(player, door, false);
            OfficeDoor.push(java.util.List.of(player));
            helper.assertTrue(currentDoor(level, door.id(), door.anchor()).equals(door),
                    Component.literal("Walking leaves a seated door closed"));

            helper.assertTrue(OfficeDoor.setLocked(level, door, true), Component.literal("Closed leaf can be locked"));
            var locked = currentDoor(level, door.id(), door.anchor());
            placeDoorPusher(player, locked, true);
            OfficeDoor.push(java.util.List.of(player));
            helper.assertTrue(currentDoor(level, door.id(), door.anchor()).equals(locked)
                            && !OfficeDoor.begin(level, locked),
                    Component.literal("A locked leaf resists a sprint and handle input"));
            helper.assertTrue(OfficeDoor.setLocked(level, locked, false), Component.literal("Lock releases"));
            door = currentDoor(level, door.id(), door.anchor());

            var obstacle = net.minecraft.world.entity.EntityType.ARMOR_STAND.create(
                    level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
            double sign = turn == 0 ? 1 : -1;
            obstacle.snapTo(pos.x + .63, pos.y, pos.z + .103 + sign * .20, 0, 0);
            obstacle.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(obstacle), Component.literal("Bystander is tracked in the fixture"));
            helper.assertTrue(!level.getEntities((net.minecraft.world.entity.Entity) null, obstacle.getBoundingBox(), e -> e == obstacle).isEmpty(),
                    Component.literal("Bystander is visible to the server collision query"));
            OfficeDoor.push(java.util.List.of(player));
            helper.assertTrue(currentDoor(level, door.id(), door.anchor()).equals(door),
                    Component.literal("A bystander in the first swept arc stops the impact"));
            obstacle.discard();

            OfficeDoor.push(java.util.List.of(player));
            var moving = currentDoor(level, door.id(), door.anchor());
            helper.assertTrue(OfficeDoor.intermediate(moving) && OfficeDoor.moving(moving),
                    Component.literal("Sprint starts a committed swing, turn " + turn));
            placeDoorPusher(rival, door, true);
            OfficeDoor.push(java.util.List.of(rival));
            helper.assertTrue(!OfficeDoor.begin(level, moving)
                            && currentDoor(level, door.id(), door.anchor()).equals(moving),
                    Component.literal("A second player cannot duplicate or reverse this tick's impact"));
            doors.add(door);
        }
        helper.runAfterDelay(15, () -> {
            for (var door : doors) {
                var open = currentDoor(level, door.id(), door.anchor());
                helper.assertTrue(SharedFurniture.isOpenOfficeDoor(open) && !OfficeDoor.moving(open),
                        Component.literal("Scheduled motion settles open without another input"));
                SharedFurniture.remove(level, open.anchor(), open.id());
            }
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 100)
    public void doorCollisionFollowsEveryPose(GameTestHelper helper) {
        var model = FoundationCatalog.get("meridian_d_solid");
        if (model == null) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(2, 350, 2));
        var position = Vec3.atLowerCornerOf(origin).add(.15, 0, .47);
        var door = SharedFurniture.place(level, model, position, 0);
        var frame = door.components();
        frame.putDouble("frame_z", position.z + .103);
        SharedFurniture.setComponents(level, origin, door.id(), frame);
        door = currentDoor(level, door.id(), origin);

        final UUID id = door.id();
        var jamb = position.add(.046, 1, .1);
        var nearTip = position.add(1.1, 1, .103);
        var lane = new AABB(position.x + .5, position.y + .05, position.z - .5,
                position.x + 1.08, position.y + 1.81, position.z + 1.25);
        var player = new ServerPlayer(level.getServer(), level,
                new GameProfile(UUID.randomUUID(), "CollisionFixture"), ClientInformation.createDefault());
        player.snapTo(position.x + .79, position.y, position.z - .6, 0, 0);
        player.move(MoverType.SELF, new Vec3(0, 0, 1.2));
        helper.assertTrue(player.getZ() < nearTip.z, Component.literal("Movement clips against the seated leaf"));
        helper.assertTrue(OfficeDoor.begin(level, door), Component.literal("Handle starts opening"));
        verifyDoorPose(helper, origin, id, position, nearTip, jamb, 1);
        for (int step = 2; step <= 12; step++) {
            int expected = step;
            helper.runAfterDelay(step - 1, () -> verifyDoorPose(helper, origin, id, position, nearTip, jamb, expected));
        }
        helper.runAfterDelay(13, () -> {
            helper.assertTrue(level.noCollision(null, lane), Component.literal("Open frame clears the full player lane"));
            player.move(MoverType.SELF, new Vec3(0, 0, 1.2));
            helper.assertTrue(player.getZ() > nearTip.z + .5, Component.literal("Movement passes the open frame"));

            var open = currentDoor(level, id, origin);
            var parts = open.model().asset().collision();
            var tip = parts[parts.length - 1];
            var tipBox = new AABB(open.transform(tip[0], tip[1], tip[2]),
                    open.transform(tip[3], tip[4], tip[5]));
            var rival = new ServerPlayer(level.getServer(), level,
                    new GameProfile(UUID.randomUUID(), "CollisionRival"), ClientInformation.createDefault());
            // Equal opposite forces at the two faces of the same strip cancel.
            var input = new Input(true, false, false, false, false, false, false);
            double z = tipBox.maxZ + .29;
            player.snapTo(tipBox.minX - .32, position.y, z, -90, 0);
            rival.snapTo(tipBox.maxX + .32, position.y, z, 90, 0);
            OfficeDoor.push(java.util.List.of(player));
            helper.assertTrue(currentDoor(level, id, origin).equals(open), Component.literal("Idle contact has no pressure"));
            player.setLastClientInput(input);
            rival.setLastClientInput(input);
            OfficeDoor.push(java.util.List.of(player, rival));
            helper.assertTrue(currentDoor(level, id, origin).equals(open), Component.literal("Opposing pressure cancels"));
            OfficeDoor.push(java.util.List.of(rival, player));
            helper.assertTrue(currentDoor(level, id, origin).equals(open), Component.literal("List order cannot decide opposed pressure"));

            OfficeDoor.push(java.util.List.of(player));
            var partial = currentDoor(level, id, origin);
            helper.assertTrue(OfficeDoor.intermediate(partial), Component.literal("Single-sided pressure starts closing"));
            helper.assertTrue(!OfficeDoor.begin(level, partial), Component.literal("A handle input cannot double advance a push"));
            helper.runAfterDelay(1, () -> {
                var blocker = EntityType.ARMOR_STAND.create(
                        level, EntitySpawnReason.EVENT);
                blocker.setNoGravity(true);
                // Occupy the incoming side of the sweep several steps into closing.
                blocker.snapTo(position.x + .88, position.y, position.z + .60, 0, 0);
                helper.assertTrue(level.addFreshEntity(blocker), Component.literal("Tracked swept-arc obstruction"));
                helper.assertTrue(OfficeDoor.begin(level, partial), Component.literal("Handle begins the closing swing"));
                helper.runAfterDelay(14, () -> {
                    var stopped = currentDoor(level, id, origin);
                    helper.assertTrue(OfficeDoor.intermediate(stopped) && !OfficeDoor.moving(stopped),
                            Component.literal("Closing halts in a partial pose at the obstruction"));
                    helper.assertTrue(level.noCollision(blocker, blocker.getBoundingBox()),
                            Component.literal("Stopped swing did not enclose the obstruction"));
                    blocker.discard();
                    helper.assertTrue(OfficeDoor.begin(level, stopped), Component.literal("Blocked motion resumes on handle input"));
                    helper.runAfterDelay(14, () -> {
                        var closed = currentDoor(level, id, origin);
                        helper.assertTrue(closed.model() == model && !OfficeDoor.moving(closed),
                                Component.literal("Closing finishes after clearance"));
                        helper.assertTrue(!level.noCollision(null, lane), Component.literal("Seated collision returned"));
                        helper.assertTrue(level.noCollision(null, new AABB(
                                position.add(.31, 1, .98), position.add(.36, 1.1, 1.04))),
                                Component.literal("No lingering leaf collision in an old cell"));
                        SharedFurniture.remove(level, origin, id);
                        helper.succeed();
                    });
                });
            });
        });
    }

    private static void verifyDoorPose(GameTestHelper helper, BlockPos cell, UUID id,
                                       Vec3 base, Vec3 closedTip,
                                       Vec3 jamb, int step) {
        var level = helper.getLevel();
        var door = currentDoor(level, id, cell);
        String expected = step == 12 ? "meridian_d_solid_open" : "meridian_d_solid_swing_" + step;
        helper.assertTrue(expected.equals(door.model().asset().id()), Component.literal("One indexed pose per tick, step " + step));
        var tip = swingTip(base, step);
        helper.assertTrue(!level.noCollision(null, new AABB(tip, tip).inflate(.005)),
                Component.literal("Collision follows the leaf tip at step " + step));
        var old = step == 1 ? closedTip : swingTip(base, step - 1);
        helper.assertTrue(level.noCollision(null, new AABB(old, old).inflate(.005)),
                Component.literal("Previous pose leaves no ghost collision at step " + step));
        helper.assertTrue(!level.noCollision(null, new AABB(jamb, jamb).inflate(.005)),
                Component.literal("The jamb remains fixed and solid at step " + step));
        var sightFrom = tip.add(0, 0, -.15);
        var sightTo = tip.add(0, 0, .15);
        var ray = new ClipContext(sightFrom, sightTo,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty());
        helper.assertTrue(level.clip(ray).getType() == HitResult.Type.BLOCK,
                Component.literal("Stalker strike collider ray stops at step " + step));
    }

    private static Vec3 swingTip(Vec3 base, int step) {
        double angle = Math.toRadians(step * 6.5);
        return base.add(.0825 + 1.0175 * Math.cos(angle) + .039 * Math.sin(angle), 1,
                .142 + 1.0175 * Math.sin(angle) - .039 * Math.cos(angle));
    }

    private static void placeDoorPusher(ServerPlayer player,
            dev.waterbucket.liminal.foundation.FurnitureInstance door, boolean sprint) {
        var part = door.model().asset().collision()[3];
        var slab = new net.minecraft.world.phys.AABB(door.transform(part[0], part[1], part[2]),
                door.transform(part[3], part[4], part[5]));
        boolean south = door.turn() == 0;
        double z = south ? slab.minZ - .32 : slab.maxZ + .32;
        player.snapTo(slab.getCenter().x, door.position().y, z, south ? 0 : 180, 0);
        player.setSprinting(sprint);
        player.setLastClientInput(new net.minecraft.world.entity.player.Input(
                true, false, false, false, false, false, sprint));
    }

    private static dev.waterbucket.liminal.foundation.FurnitureInstance pressLeaf(
            net.minecraft.server.level.ServerLevel level, ServerPlayer player,
            dev.waterbucket.liminal.foundation.FurnitureInstance door, boolean closing) {
        var parts = door.model().asset().collision();
        var b = parts[parts.length - 1];
        var tip = new net.minecraft.world.phys.AABB(door.transform(b[0], b[1], b[2]), door.transform(b[3], b[4], b[5]));
        boolean east = (door.turn() == 0) == closing;
        double x = east ? tip.minX - .32 : tip.maxX + .32;
        double z = tip.getCenter().z + (door.turn() == 0 ? .28 : -.28);
        player.snapTo(x, door.position().y, z, east ? -90 : 90, 0);
        dev.waterbucket.liminal.foundation.OfficeDoor.push(java.util.List.of(player));
        return currentDoor(level, door.id(), door.anchor());
    }

    // Workshop chunks are loaded for inspection, outside the GameTest ticking region.
    private static void tickWorkshopDoor(GameTestHelper helper, net.minecraft.server.level.ServerLevel level,
                                         UUID id, BlockPos cell) {
        for (int delay = 1; delay <= 13; delay++) {
            helper.runAfterDelay(delay, () -> {
                var current = currentDoor(level, id, cell);
                if (OfficeDoor.moving(current)) {
                    var anchor = current.anchor();
                    level.getBlockState(anchor).tick(level, anchor, level.getRandom());
                }
            });
        }
    }

    private static void startDoorSwing(GameTestHelper helper, net.minecraft.server.level.ServerLevel level,
                                       dev.waterbucket.liminal.foundation.FurnitureInstance door, BlockPos cell) {
        helper.assertTrue(OfficeDoor.begin(level, door), Component.literal("Swing begins"));
        var pose = currentDoor(level, door.id(), cell);
        helper.assertTrue(OfficeDoor.intermediate(pose) && OfficeDoor.moving(pose),
                Component.literal("The first swing step has intermediate collision and geometry"));
        helper.assertTrue(!OfficeDoor.begin(level, pose),
                Component.literal("A competing handle input cannot start another swing"));
        var anchor = pose.anchor();
        level.getBlockState(anchor).tick(level, anchor, level.getRandom());
        helper.assertTrue(currentDoor(level, door.id(), cell).equals(pose),
                Component.literal("A scheduled tick cannot advance a second pose in the same tick"));
    }

    private static dev.waterbucket.liminal.foundation.FurnitureInstance currentDoor(
            net.minecraft.server.level.ServerLevel level, UUID id, BlockPos cell) {
        return dev.waterbucket.liminal.foundation.SharedFurniture.at(level, cell).stream()
                .filter(member -> member.id().equals(id)).findFirst().orElseThrow();
    }

    @GameTest
    public void complexSuppressesVanillaSurvival(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var complex = server.getLevel(ComplexDimension.KEY);
        var biome = complex.getBiome(new BlockPos(0, Pocket.BASE_Y + 1, 0)).value();
        helper.assertTrue(!biome.hasPrecipitation(), Component.literal("The complex does not have precipitation"));
        for (MobCategory category : MobCategory.values()) {
            helper.assertTrue(biome.getMobSettings().getMobs(category).isEmpty(),
                    Component.literal("The complex biome has no natural spawns for " + category));
        }
        var player = new ServerPlayer(server, complex, new GameProfile(UUID.randomUUID(), "LiminalFixture"),
                ClientInformation.createDefault());
        player.getFoodData().setFoodLevel(6);
        player.getFoodData().setSaturation(0);
        player.getFoodData().addExhaustion(5);
        player.getFoodData().tick(player);
        helper.assertTrue(player.getFoodData().getFoodLevel() == 6,
                Component.literal("Vanilla food exhaustion is disabled in the complex"));
        var menu = player.inventoryMenu;
        menu.getCraftSlots().setItem(0, new ItemStack(Items.OAK_LOG));
        menu.slotsChanged(menu.getCraftSlots());
        helper.assertTrue(menu.getResultSlot().getItem().isEmpty(),
                Component.literal("The crafting grid cannot turn a log into planks in the complex"));
        helper.succeed();
    }

    @GameTest
    public void architectureUsesRotatedShapesAndPhysicalFixtures(GameTestHelper helper) {
        var complex = helper.getLevel().getServer().getLevel(ComplexDimension.KEY);
        var spot = new BlockPos(0, Pocket.BASE_Y + 1, 0);
        var north = LiminalBlocks.state(Surface.GLASS_PARTITION, Facing.NORTH).getCollisionShape(complex, spot).bounds();
        var east = LiminalBlocks.state(Surface.GLASS_PARTITION, Facing.EAST).getCollisionShape(complex, spot).bounds();
        helper.assertTrue(north.getXsize() > .9 && north.getZsize() < .2
                        && east.getXsize() < .2 && east.getZsize() > .9,
                Component.literal("The glass partition model and its collision rotate together"));
        var board = LiminalBlocks.state(Surface.BASEBOARD, Facing.NORTH);
        helper.assertTrue(board.getCollisionShape(complex, spot).isEmpty()
                        && board.getShape(complex, spot).bounds().getZsize() < .1,
                Component.literal("Baseboard is a trim profile with no collision"));
        var top = LiminalBlocks.state(Surface.DESK_TERMINAL, Facing.SOUTH).getShape(complex, spot).bounds();
        helper.assertTrue(top.maxY > 1.12 && top.maxY < 1.45,
                Component.literal("A full CRT silhouette sits above the desk"));
        var fixture = LiminalBlocks.state(Surface.FLUORESCENT);
        var fault = LiminalBlocks.state(Surface.FLUORESCENT_FAULT);
        helper.assertTrue(fixture.getLightEmission() > fault.getLightEmission()
                        && fixture.getShape(complex, spot).bounds().minY > .8,
                Component.literal("Fixtures illuminate the room from a thin ceiling housing"));
        var surge = fault.setValue(BlockStateProperties.LIT, true);
        helper.assertTrue(surge.getLightEmission() > fault.getLightEmission(),
                Component.literal("A faulty light briefly alters real block lighting"));
        BlockPos lamp = spot.offset(0, 2, 2);
        complex.setBlockAndUpdate(lamp, surge);
        surge.tick(complex, lamp, complex.getRandom());
        helper.assertTrue(complex.getBlockState(lamp).equals(fault),
                Component.literal("The surge returns to idle"));
        complex.setBlockAndUpdate(lamp, Blocks.AIR.defaultBlockState());

        var rising = LiminalBlocks.state(Surface.RAMP_FOUR, Facing.NORTH).getCollisionShape(complex, spot);
        var falling = LiminalBlocks.state(Surface.RAMP_FOUR, Facing.SOUTH).getCollisionShape(complex, spot);
        var highFront = Shapes.box(.25, .97, .03, .75, .98, .04);
        helper.assertTrue(!Shapes.joinIsNotEmpty(rising, highFront, BooleanOp.AND)
                        && Shapes.joinIsNotEmpty(falling, highFront, BooleanOp.AND),
                Component.literal("Ramp collision rotates and approaches the crest in small increments"));
        var curved = LiminalBlocks.state(Surface.CURVE_TWO, Facing.NORTH).getCollisionShape(complex, spot);
        helper.assertTrue(curved.bounds().maxX > .6 && curved.bounds().maxX < .75 && curved.toAabbs().size() > 8,
                Component.literal("Curved walls have a finely sampled collision profile"));

        var centralLane = Shapes.box(.2, 0, .2, .8, 1, .8);
        for (Surface surface : Surface.values()) {
            if (!surface.clearLane()) continue;
            for (Facing facing : Facing.values()) {
                var collision = LiminalBlocks.state(surface, facing).getCollisionShape(complex, spot);
                helper.assertTrue(!Shapes.joinIsNotEmpty(collision, centralLane, BooleanOp.AND),
                        Component.literal("Player clearance matches model geometry for " + surface + " " + facing));
            }
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 1250)
    public void clearsUnversionedGeometryWithoutClearingForeignBlocks(GameTestHelper helper) {
        var complex = helper.getLevel().getServer().getLevel(ComplexDimension.KEY);
        var pocket = new Pocket(3, 1);
        var stale = new BlockPos(pocket.x() + 1, Pocket.BASE_Y + 1, pocket.z() + 1);
        complex.setBlockAndUpdate(stale, LiminalBlocks.state(Surface.TRIM));
        complex.setBlockAndUpdate(stale.east(), Blocks.STONE.defaultBlockState());

        var workshop = new FloorWorkshop(complex);
        var completed = new AtomicBoolean();
        var legacy = new Footprint(pocket, -5, 16, null, null, Corruption.DEFAULT, AnomalyPolicy.DEFAULT, 0);
        workshop.write(legacy, true, () -> completed.set(true));
        tickLegacyClear(helper, workshop, completed, () -> {
            helper.assertTrue(complex.getBlockState(stale).isAir(),
                    Component.literal("A pre-overhaul block outside the current floor plan is removed"));
            helper.assertTrue(complex.getBlockState(stale.east()).is(Blocks.STONE),
                    Component.literal("An unrelated vanilla block survives legacy cleanup"));
            complex.setBlockAndUpdate(stale.east(), Blocks.AIR.defaultBlockState());
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 1250)
    public void clearsGeometryThreePoolSourcesBeforeReplacingItsShell(GameTestHelper helper) {
        var complex = helper.getLevel().getServer().getLevel(ComplexDimension.KEY);
        var pocket = new Pocket(2, 1);
        var legacy = new Footprint(pocket, 720, 0, null, null, Corruption.DEFAULT, AnomalyPolicy.DEFAULT, 3);
        var floor = FloorWorkshop.plan(legacy);
        var pool = floor.rooms().stream()
                .map(room -> NativeRoom.from(floor, room))
                .filter(room -> room.family() == NativeRoom.Family.POOL)
                .findFirst().orElseThrow();
        var source = new BlockPos(pocket.x() + pool.x() + 1, Pocket.BASE_Y + 1, pocket.z() + pool.z() + 1);
        complex.setBlock(source, Blocks.WATER.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
        var workshop = new FloorWorkshop(complex);
        var completed = new AtomicBoolean();
        workshop.write(legacy, true, () -> completed.set(true));
        tickLegacyClear(helper, workshop, completed, () -> {
            helper.assertTrue(complex.getBlockState(source).isAir(), Component.literal("Saved pool sources were removed"));
            helper.succeed();
        });
    }

    private static void tickLegacyClear(GameTestHelper helper, FloorWorkshop workshop,
                                        AtomicBoolean completed, Runnable verify) {
        workshop.tick();
        if (completed.get()) verify.run();
        else helper.runAfterDelay(1, () -> tickLegacyClear(helper, workshop, completed, verify));
    }

    @GameTest(maxTicks = 1400)
    public void buildsMovesAndClearsAnExpedition(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var dimension = server.getLevel(ComplexDimension.KEY);
        helper.assertTrue(dimension != null, Component.literal("Complex dimension is registered"));
        helper.assertTrue(dimension.getBlockState(new BlockPos(300, Pocket.BASE_Y, 300)).isAir(),
                Component.literal("Unoccupied complex terrain is empty"));
        var runtime = LiminalServer.get();
        UUID member = UUID.randomUUID();
        Run initial = runtime.begin(719, new ExpeditionRoster(member, Set.of(member)), false);
        UUID neighbor = UUID.randomUUID();
        Run second = runtime.begin(720, new ExpeditionRoster(neighbor, Set.of(neighbor)), false);
        await(helper, () -> !runtime.busy(initial) && !runtime.busy(second), 0, () -> {
            var ground = runtime.floor(initial);
            var tunnel = ground.rooms().stream().map(room -> NativeRoom.from(ground, room))
                    .filter(room -> room.family() == NativeRoom.Family.TUNNEL).findFirst().orElseThrow();
            var tunnelApex = new BlockPos(initial.pocket().x() + tunnel.x(), Pocket.BASE_Y + 1,
                    initial.pocket().z() + tunnel.z() + 4);
            var curveState = dimension.getBlockState(tunnelApex);
            helper.assertTrue(curveState.is(LiminalBlocks.state(Surface.CURVE_REVERSE_THREE).getBlock())
                            && curveState.getCollisionShape(dimension, tunnelApex).bounds().maxX > .9,
                    Component.literal("Generated tunnel walls match the server collision profile"));
            var ramp = ground.rooms().stream().map(room -> NativeRoom.from(ground, room))
                    .filter(NativeRoom::hasRamp).findFirst().orElseThrow();
            var rampCrest = new BlockPos(initial.pocket().x() + ramp.x() + 1, Pocket.BASE_Y + 1,
                    initial.pocket().z() + ramp.z() + 4);
            var rampState = dimension.getBlockState(rampCrest);
            helper.assertTrue(rampState.is(LiminalBlocks.state(Surface.RAMP_FOUR).getBlock())
                            && rampState.getCollisionShape(dimension, rampCrest).bounds().maxY > .98,
                    Component.literal("Generated ramp collision rises continuously from its approach"));

            var entry = ground.rooms().get(ground.entry());
            BlockPos original = new BlockPos(initial.pocket().x() + entry.x(), Pocket.BASE_Y,
                    initial.pocket().z() + entry.z());
            helper.assertTrue(dimension.getBlockState(original).equals(LiminalBlocks.state(Surface.ARRIVAL)),
                    Component.literal("Arrival marker is placed in the actual dimension"));
            helper.assertTrue(dimension.getBlockState(original.above()).isAir(),
                    Component.literal("Arrival has headroom"));
            var pool = ground.rooms().stream().map(room -> NativeRoom.from(ground, room))
                    .filter(room -> room.family() == NativeRoom.Family.POOL)
                    .findFirst().orElseThrow();
            var wet = new BlockPos(initial.pocket().x() + pool.x() + 1, Pocket.BASE_Y + 1,
                    initial.pocket().z() + pool.z() + 1);
            helper.assertTrue(dimension.getFluidState(wet).isSource()
                            && dimension.getFluidState(wet.west()).isEmpty(),
                    Component.literal("The pool contains vanilla source water behind a dry rim"));
            var secondFloor = runtime.floor(second);
            var secondEntry = secondFloor.rooms().get(secondFloor.entry());
            BlockPos secondArrival = new BlockPos(second.pocket().x() + secondEntry.x(), Pocket.BASE_Y,
                    second.pocket().z() + secondEntry.z());
            helper.assertTrue(!initial.pocket().equals(second.pocket())
                            && dimension.getBlockState(secondArrival).equals(LiminalBlocks.state(Surface.ARRIVAL)),
                    Component.literal("Concurrent expeditions have separate generated floors"));

            runtime.rebuild(initial, 31, 0.85, Anomaly.FALSE_DOOR);
            await(helper, () -> !runtime.busy(initial), 0, () -> {
                helper.assertTrue(dimension.getBlockState(original).isAir(),
                        Component.literal("Original floor cleared after progression"));
                helper.assertTrue(dimension.getFluidState(wet).isEmpty(),
                        Component.literal("The old water volume was cleared on descent"));
                Run deeper = runtime.playerRun(member);
                helper.assertTrue(deeper.depth() == 31 && deeper.pocket().equals(initial.pocket().opposite()),
                        Component.literal("The roster advanced to the alternate pocket"));
                var floor = runtime.floor(deeper);
                var exit = floor.rooms().get(floor.exit());
                BlockPos departure = new BlockPos(deeper.pocket().x() + exit.x(), Pocket.BASE_Y, deeper.pocket().z() + exit.z());
                helper.assertTrue(dimension.getBlockState(departure).equals(LiminalBlocks.state(Surface.DEPARTURE)),
                        Component.literal("Departure marker exists on the new floor"));
                runtime.end(deeper);
                await(helper, () -> !runtime.busy(deeper), 0, () -> {
                    helper.assertTrue(dimension.getBlockState(departure).isAir(),
                            Component.literal("Retirement removed the generated floor"));
                    helper.assertTrue(runtime.playerRun(member) == null,
                            Component.literal("Retirement released roster membership"));
                    Run neighboringRun = runtime.playerRun(neighbor);
                    helper.assertTrue(second.equals(neighboringRun)
                                    && dimension.getBlockState(secondArrival).equals(LiminalBlocks.state(Surface.ARRIVAL)),
                            Component.literal("Moving and clearing one expedition preserves its neighbor"));
                    runtime.end(neighboringRun);
                    await(helper, () -> !runtime.busy(neighboringRun), 0, helper::succeed);
                });
            });
        });
    }

    private static void await(GameTestHelper helper, java.util.function.BooleanSupplier ready, int elapsed, Runnable next) {
        if (ready.getAsBoolean()) {
            next.run();
        } else if (elapsed >= 500) {
            helper.fail(Component.literal("Timed out waiting for floor operation"));
        } else {
            helper.runAfterDelay(4, () -> await(helper, ready, elapsed + 4, next));
        }
    }
}
