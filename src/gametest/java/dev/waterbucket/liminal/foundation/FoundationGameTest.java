package dev.waterbucket.liminal.foundation;

import dev.waterbucket.liminal.benchmark.Benchmark;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;

public final class FoundationGameTest {
    @GameTest(maxTicks = 140)
    public void catalogMechanismsCycleAndInterlock(GameTestHelper test) {
        if (Interactive.CATALOG.isEmpty()) {
            test.succeed();
            return;
        }
        var level = test.getLevel();
        var base = net.minecraft.world.phys.Vec3.atLowerCornerOf(test.absolutePos(new BlockPos(1, 24, 1)));
        var origins = new java.util.LinkedHashMap<String,net.minecraft.world.phys.Vec3>();
        for (var assembly : Interactive.CATALOG.values()) {
            var origin = base.add(0,origins.size()*4,0);
            origins.put(assembly.id(),origin);
            Interactive.place(level,origin,assembly.id());
        }
        java.util.function.BiFunction<String,String,FurnitureInstance> get =
                (id,part) -> Interactive.find(level,origins.get(id),part);
        java.util.function.BiConsumer<String,String> toggle = (id,part) ->
                test.assertTrue(Interactive.toggle(level,get.apply(id,part)),Component.literal("Blocked "+id+"."+part));
        var plug = get.apply("socket","plug");
        test.assertTrue(Interactive.coupled(level,plug,"mains") && !Interactive.coupled(level,plug,"unknown"),
                Component.literal("Initial plug seating"));
        var switchLeaf = get.apply("light","switch");
        Interactive.condition(level,switchLeaf,true,true,false);
        test.assertTrue(!Interactive.toggle(level,get.apply("light","switch")),Component.literal("Locked switch"));
        Interactive.condition(level,get.apply("light","switch"),true,false,true);
        test.assertTrue(!Interactive.toggle(level,get.apply("light","switch")),Component.literal("Damaged switch"));
        Interactive.condition(level,get.apply("light","switch"),true,false,false);
        var drive = get.apply("terminal","drive");
        test.assertTrue(Interactive.condition(level,drive,false,false,false)
                        && !Interactive.toggle(level,get.apply("terminal","drive"))
                        && !Interactive.toggle(level,get.apply("panel","main"))
                        && !Interactive.toggle(level,get.apply("grille","grille")),
                Component.literal("Unpowered motor or covered control was operable"));
        for (var assembly : Interactive.CATALOG.values()) {
            for (var part : assembly.components()) {
                if (!part.needsPower() && !part.requires().containsValue(true)) toggle.accept(assembly.id(),part.id());
            }
        }
        test.runAfterDelay(40, () -> {
            test.assertTrue(!Interactive.coupled(level,plug,"mains")
                            && !Interactive.coupled(level,get.apply("socket","plug"),"mains"),
                    Component.literal("Removed plug or stale snapshot conducted"));
            for (var assembly : Interactive.CATALOG.values()) {
                for (var part : assembly.components()) {
                    var leaf = get.apply(assembly.id(),part.id());
                    boolean open = !part.needsPower() && !part.requires().containsValue(true);
                    test.assertTrue(leaf.componentInt("step")== (open ? part.ticks() : 0)
                                    && !leaf.components().contains("goal") && FurnitureInstance.load(leaf.save()).equals(leaf),
                            Component.literal("Incorrect end pose for "+assembly.id()+"."+part.id()));
                    if (part.requires().containsValue(true)) toggle.accept(assembly.id(),part.id());
                }
            }
            test.assertTrue(!Interactive.toggle(level,get.apply("panel","cover"))
                            && !Interactive.toggle(level,get.apply("grille","latch")),
                    Component.literal("Interlock released during dependent motion"));
            toggle.accept("terminal","power");
        });
        test.runAfterDelay(54, () -> {
            for (var assembly : Interactive.CATALOG.values()) for (var part : assembly.components()) {
                if (!part.requires().containsValue(true)) continue;
                test.assertTrue(get.apply(assembly.id(),part.id()).componentInt("step")==part.ticks(),
                        Component.literal("Dependent motion failed "+part.id()));
                toggle.accept(assembly.id(),part.id());
            }
            Interactive.condition(level,get.apply("terminal","drive"),true,false,false);
            toggle.accept("terminal","drive");
        });
        test.runAfterDelay(70, () -> {
            test.assertTrue(get.apply("terminal","drive").componentInt("step")==10,
                    Component.literal("Restored drive failed to open"));
            for (var assembly : Interactive.CATALOG.values()) for (var part : assembly.components()) {
                if (get.apply(assembly.id(),part.id()).componentInt("step")>0) toggle.accept(assembly.id(),part.id());
            }
        });
        test.runAfterDelay(110, () -> {
            test.assertTrue(Interactive.coupled(level,get.apply("socket","plug"),"mains"),
                    Component.literal("Plug failed to reseat"));
            for (var assembly : Interactive.CATALOG.values()) {
                for (var part : assembly.components()) {
                    var leaf = get.apply(assembly.id(),part.id());
                    test.assertTrue(leaf.componentInt("step")==0 && !leaf.components().contains("goal"),
                            Component.literal("Failed to close "+assembly.id()+"."+part.id()));
                }
                test.assertTrue(Interactive.retire(level,get.apply(assembly.id(),assembly.components().getFirst().id())),
                        Component.literal("Failed to retire "+assembly.id()));
            }
            System.out.println("Interactive catalog cycled "+origins.size()+" assemblies");
            test.succeed();
        });
    }

    @GameTest(maxTicks = 80)
    public void interactiveAssemblyLifecycle(GameTestHelper test) {
        if (Interactive.CATALOG.isEmpty()) {
            test.succeed();
            return;
        }
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(1, 4, 1));
        var origin = net.minecraft.world.phys.Vec3.atLowerCornerOf(pos).add(0,0,.2);
        Interactive.place(level,origin,"cabinet");
        var drawer = Interactive.find(level,origin,"drawer_1");
        var start = Interactive.anchor(drawer,"storage");
        var front = pos.south();
        level.setBlockAndUpdate(front,Blocks.STONE.defaultBlockState());
        test.assertTrue(Interactive.toggle(level,drawer) && !Interactive.toggle(level,drawer),
                Component.literal("Only one claimant may start the drawer"));
        test.runAfterDelay(16, () -> {
            var stopped = Interactive.find(level,origin,"drawer_1");
            test.assertTrue(stopped.components().getBooleanOr("obstructed",false)
                            && !stopped.components().contains("goal") && stopped.componentInt("step")>0
                            && level.getBlockState(front).is(Blocks.STONE),
                    Component.literal("Obstruction must preserve the last safe pose"));
            level.setBlockAndUpdate(front,Blocks.AIR.defaultBlockState());
            test.assertTrue(Interactive.toggle(level,stopped),Component.literal("Retract from obstruction"));
        });
        test.runAfterDelay(32, () -> {
            var closed = Interactive.find(level,origin,"drawer_1");
            test.assertTrue(closed.componentInt("step")==0 && Interactive.toggle(level,closed),
                    Component.literal("Reopen after retracting"));
        });
        test.runAfterDelay(48, () -> {
            var opened = Interactive.find(level,origin,"drawer_1");
            test.assertTrue(Math.abs(Interactive.anchor(opened,"storage").z-start.z-.38)<1e-6
                            && SharedFurniture.at(level,front).contains(opened)
                            && FurnitureInstance.load(opened.save()).equals(opened),
                    Component.literal("Moving anchor, occupancy and saved pose disagree"));
            test.assertTrue(Interactive.retire(level,opened) && level.isEmptyBlock(pos)
                            && level.isEmptyBlock(front) && level.isEmptyBlock(pos.above())
                            && !Interactive.retire(level,opened),
                    Component.literal("Retire must clear the complete assembly exactly once"));
            System.out.println("Interactive lifecycle passed");
            test.succeed();
        });
    }

    @GameTest
    public void groupedPlacementMatchesIndividualChairs(GameTestHelper test) {
        var model = FoundationCatalog.get("af_visitor_chair");
        if (model==null) {
            test.succeed();
            return;
        }
        var level = test.getLevel();
        var base = test.absolutePos(new BlockPos(0, 14, 0));
        var positions = new java.util.ArrayList<net.minecraft.world.phys.Vec3>();
        for (int i=0;i<8;i++) for (int j=0;j<6;j++)
            positions.add(net.minecraft.world.phys.Vec3.atLowerCornerOf(base).add(-3.5+i*.87,0,j*.8));
        var expected = new java.util.HashMap<BlockPos,java.util.List<net.minecraft.world.phys.AABB>>();
        for (int pass=0;pass<2;pass++) {
            long start = System.nanoTime();
            if (pass==0) for (var point : positions) SharedFurniture.place(level,model,point,0);
            else SharedFurniture.placeGroup(level,model,positions,0);
            long micros = (System.nanoTime()-start)/1000;
            int members=0, boxes=0;
            var pieces = new java.util.LinkedHashSet<FurnitureInstance>();
            for (var pos : BlockPos.betweenClosed(base.offset(-4,0,0),base.offset(3,0,4))) {
                var cell = (FurnitureCell) level.getBlockEntity(pos);
                var shape = cell.collision().toAabbs();
                if (pass==0) expected.put(pos.immutable(),shape);
                else test.assertTrue(shape.equals(expected.get(pos)),Component.literal("Chair collision changed"));
                members+=cell.members().size();
                boxes+=shape.size();
                pieces.addAll(cell.members());
            }
            test.assertTrue(pieces.size()==48 && members==104 && boxes==1777,Component.literal("Unexpected chair occupancy"));
            System.out.println("Chair comparison grouped="+(pass==1)+" placement_us="+micros+" boxes="+boxes);
            SharedFurniture.replaceAll(level,java.util.List.copyOf(pieces),java.util.List.of());
        }
        test.succeed();
    }

    @GameTest
    public void sharedCellResolvesCollisionTargetingPersistenceAndRemoval(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(0, 4, 0));
        var base = net.minecraft.world.phys.Vec3.atLowerCornerOf(pos);
        var model = FoundationCatalog.get("test_bench");
        var lower = SharedFurniture.place(level, model, base, 0);
        var upper = SharedFurniture.place(level, model, base.add(0, .9, 0), 0);
        test.assertTrue(SharedFurniture.at(level, pos).size() == 2,
                Component.literal("Both furniture IDs must occupy the same cell"));
        var shape = level.getBlockState(pos).getCollisionShape(level, pos).toAabbs();
        test.assertTrue(shape.stream().noneMatch(box -> box.contains(.65, .35, .4))
                        && shape.stream().anyMatch(box -> box.contains(.65, .8, .4)),
                Component.literal("The collision union must preserve the space beneath the desk"));
        var hit = SharedFurniture.target(level, pos, base.add(.825, .8, -.4), base.add(.825, .8, .5));
        test.assertTrue(hit != null && hit.instance().id().equals(lower.id()) && hit.component().equals("top_edge"),
                Component.literal("The ray must resolve the correct object and component"));
        var component = new net.minecraft.nbt.CompoundTag();
        component.putBoolean("verified", true);
        SharedFurniture.setComponents(level, pos, upper.id(), component);
        var cell = (FurnitureCell) level.getBlockEntity(pos);
        var decoded = (FurnitureCell) net.minecraft.world.level.block.entity.BlockEntity.loadStatic(
                pos, cell.getBlockState(), cell.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
        test.assertTrue(decoded != null && decoded.members().size() == 2 && decoded.members().get(1).id().equals(upper.id())
                        && decoded.members().get(1).components().getBooleanOr("verified", false),
                Component.literal("Saved chunk data must preserve IDs and independent component state"));
        SharedFurniture.remove(level, pos, lower.id());
        test.assertTrue(SharedFurniture.at(level, pos).size() == 1
                        && SharedFurniture.at(level, pos).getFirst().id().equals(upper.id()),
                Component.literal("Removing one object must preserve the other occupant"));
        SharedFurniture.move(level, pos, upper.id(), base.add(.2, 0, .1), 1);
        test.assertTrue(SharedFurniture.at(level, pos).getFirst().turn() == 1
                        && SharedFurniture.at(level, pos).getFirst().components().getBooleanOr("verified", false),
                Component.literal("A fractional move must preserve identity and component state"));
        SharedFurniture.remove(level, pos, upper.id());
        test.assertTrue(level.isEmptyBlock(pos), Component.literal("Removing the final occupant must clear the cell"));
        test.succeed();
    }

    @GameTest(maxTicks = 60)
    public void drawerInterlockSurvivesSerializationAndRetractsFromSharedCells(GameTestHelper test) {
        var model = FoundationCatalog.get("meridian_f400_filing_cabinet");
        if (model == null) {
            test.succeed();
            return;
        }
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(1, 4, 1));
        var origin = net.minecraft.world.phys.Vec3.atLowerCornerOf(pos);
        var cabinet = SharedFurniture.place(level, model, origin, 0);
        var front = pos.south();
        test.assertTrue(Drawer.count(cabinet) == 4 && Drawer.sweptCells(cabinet).contains(front)
                        && !Drawer.toggle(level, cabinet, 0) && !Drawer.toggle(level, cabinet, 5),
                Component.literal("Only four physical drawers exist on the F400"));
        level.setBlockAndUpdate(front, Blocks.STONE.defaultBlockState());
        test.assertTrue(!Drawer.toggle(level, cabinet, 4) && level.getBlockState(front).is(Blocks.STONE),
                Component.literal("The swept area must be free before the drawer starts moving"));
        level.setBlockAndUpdate(front, Blocks.AIR.defaultBlockState());
        var stand = new net.minecraft.world.entity.decoration.ArmorStand(level, origin.x + .23, origin.y, origin.z + 1.1);
        test.assertTrue(level.addFreshEntity(stand) && !Drawer.toggle(level, cabinet, 4),
                Component.literal("The drawer must not move into an entity"));
        stand.discard();
        var neighbour = SharedFurniture.place(level, model, origin.add(.5, 0, 1), 0);
        test.assertTrue(Drawer.toggle(level, cabinet, 4) && !Drawer.toggle(level, cabinet, 1),
                Component.literal("Two requests against the same snapshot cannot both succeed"));
        var first = SharedFurniture.at(level, pos).getFirst();
        test.assertTrue(Drawer.moving(first) && Drawer.extension(first) > 0 && Drawer.extension(first) < .05
                        && !Drawer.toggle(level, first, 4) && FurnitureInstance.load(first.save()).equals(first),
                Component.literal("Mid-stroke state retains its goal and rejects a second request"));
        test.runAfterDelay(12, () -> {
            var opened = SharedFurniture.at(level, pos).getFirst();
            test.assertTrue(Drawer.row(opened) == 4 && !Drawer.moving(opened) && Drawer.extension(opened) == .45
                            && !Drawer.toggle(level, opened, 1),
                    Component.literal("Scheduled ticks must finish the stroke and lock the remaining rows"));
            var cell = (FurnitureCell) level.getBlockEntity(front);
            var decoded = (FurnitureCell) net.minecraft.world.level.block.entity.BlockEntity.loadStatic(
                    front, cell.getBlockState(), cell.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
            test.assertTrue(decoded != null && decoded.members().contains(opened) && decoded.members().contains(neighbour)
                            && cell.getUpdateTag(level.registryAccess()).equals(decoded.getUpdateTag(level.registryAccess())),
                    Component.literal("Open pose and neighbours must round-trip in chunk and client payloads"));
            var shape = decoded.collision().toAabbs();
            test.assertTrue(shape.stream().anyMatch(box -> box.contains(.23, .083, .02))
                            && shape.stream().anyMatch(box -> box.contains(.04, .20, .02))
                            && shape.stream().noneMatch(box -> box.contains(.23, .20, .02)),
                    Component.literal("The tray has a floor and rails but an open interior"));
            var hit = SharedFurniture.target(level, front, origin.add(.23, .5, 1.02), origin.add(.23, 0, 1.02));
            test.assertTrue(hit != null && hit.instance().equals(opened) && Drawer.toggle(level, opened, 4),
                    Component.literal("A ray through the open top must reach the tray"));
            test.runAfterDelay(12, () -> {
                var closed = SharedFurniture.at(level, pos).getFirst();
                test.assertTrue(closed.id().equals(cabinet.id()) && Drawer.row(closed) == 0
                                && Drawer.revision(closed) == 2 && !Drawer.toggle(level, cabinet, 4)
                                && SharedFurniture.at(level, front).equals(java.util.List.of(neighbour)),
                        Component.literal("Retraction releases only the moving cabinet's extra cells"));
                SharedFurniture.remove(level, pos, cabinet.id());
                SharedFurniture.remove(level, front, neighbour.id());
                test.succeed();
            });
        });
    }

    @GameTest
    public void stockedTraysAreReachableFromStandingHeight(GameTestHelper test) {
        var level = test.getLevel();
        if (Interactive.CATALOG.containsKey("cabinet")) {
            var pos = test.absolutePos(new BlockPos(1,4,1));
            var origin = net.minecraft.world.phys.Vec3.atLowerCornerOf(pos);
            for (int row=1;row<=3;row++) {
                var assembly = Interactive.assembly(origin,"cabinet",ignored -> java.util.UUID.randomUUID());
                var leaf = assembly.get(row);
                var data = leaf.components();
                data.putInt(DrawerLoot.CELL,1);
                data.putInt("step",Interactive.part(leaf).ticks());
                var open = new FurnitureInstance(leaf.id(),leaf.model(),origin,0,data);
                assembly.set(row,open);
                SharedFurniture.placeAll(level,assembly);
                var point = DrawerLoot.center(open,1);
                var eye = origin.add(.23,1.62,1.35);
                var hit = ray(level,eye,point);
                var target = SharedFurniture.target(level,hit.getBlockPos(),eye,eye.lerp(point,2));
                test.assertTrue(target!=null && target.instance().equals(open)
                                && DrawerLoot.exposed(open,eye,hit.getLocation())
                                && Drawer.accessible(level,open,1) && !Drawer.accessible(level,open,2)
                                && !Interactive.reachable(open,3),
                        Component.literal("Standing access or reach validation failed for tray "+row));
                var low = new net.minecraft.world.phys.Vec3(eye.x,point.y,eye.z);
                test.assertTrue(!DrawerLoot.exposed(open,low,ray(level,low,point).getLocation()),
                        Component.literal("Tray face must occlude the battery"));
                Interactive.retire(level,open);
                test.assertTrue(!Drawer.accessible(level,open,1),Component.literal("Retired tray was accessible"));
            }
        }
        var model = FoundationCatalog.get("meridian_f200_filing_cabinet");
        if (model != null) {
            var anchor = test.absolutePos(new BlockPos(2, 4, 2));
            var origin = net.minecraft.world.phys.Vec3.atLowerCornerOf(anchor);
            for (int turn = 0; turn < 4; turn++) {
                for (int row = 1; row <= 2; row++) {
                    var state = new net.minecraft.nbt.CompoundTag();
                    state.putInt("drawer_row", row);
                    state.putInt("drawer_step", 8);
                    state.putInt(DrawerLoot.CELL, row);
                    var open = new FurnitureInstance(java.util.UUID.randomUUID(), model, origin, turn, state);
                    SharedFurniture.replace(level, null, open);
                    var eye = open.transform(.23, 1.62, 1.55);
                    var pull = open.transform(.23, Drawer.base(open, row) + .173, .687 + Drawer.extension(open));
                    var handleHit = ray(level, eye, pull);
                    test.assertTrue(DrawerLoot.front(open, handleHit.getLocation()) == row
                                    && !DrawerLoot.exposed(open, eye, handleHit.getLocation()),
                            Component.literal("Handle and contents must have distinct targets"));
                    var point = DrawerLoot.center(open, row);
                    var floorHit = ray(level, eye, point);
                    var target = SharedFurniture.target(level, floorHit.getBlockPos(), eye, eye.lerp(point, 2));
                    test.assertTrue(target != null && target.instance().equals(open)
                                    && DrawerLoot.exposed(open, eye, floorHit.getLocation()),
                            Component.literal("Standing player must reach row " + row + " at turn " + turn));
                    var low = open.transform(.23, Drawer.base(open, row) + .03, 1.55);
                    test.assertTrue(!DrawerLoot.exposed(open, low, ray(level, low, point).getLocation()),
                            Component.literal("The lip must block retrieval from below"));
                    SharedFurniture.remove(level, anchor, open.id());
                }
            }
        }
        test.succeed();
    }

    private static net.minecraft.world.phys.BlockHitResult ray(net.minecraft.server.level.ServerLevel level,
            net.minecraft.world.phys.Vec3 eye, net.minecraft.world.phys.Vec3 point) {
        return level.clip(new net.minecraft.world.level.ClipContext(eye, eye.lerp(point, 2),
                net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty()));
    }

    @GameTest
    public void drawerSweptCellsFollowCabinetRotation(GameTestHelper test) {
        var model = FoundationCatalog.get("meridian_f200_filing_cabinet");
        if (model != null) {
            var origin = test.absolutePos(new BlockPos(2, 4, 2));
            var fronts = java.util.List.of(origin.south(), origin.west(), origin.north(), origin.east());
            for (int turn = 0; turn < 4; turn++) {
                var cabinet = new FurnitureInstance(java.util.UUID.randomUUID(), model,
                        net.minecraft.world.phys.Vec3.atLowerCornerOf(origin), turn, new net.minecraft.nbt.CompoundTag());
                var cells = Drawer.sweptCells(cabinet);
                test.assertTrue(Drawer.count(cabinet) == 2 && cells.size() == 2 && cells.contains(fronts.get(turn))
                                && Math.abs(Drawer.base(cabinet, 1) - .394) < 1e-6,
                        Component.literal("F200 sweep and upper tray must follow the cabinet transform"));
            }
        }
        test.succeed();
    }

    @GameTest
    public void meridianWorkstationHasSeparateDeskAndPeripherals(GameTestHelper test) {
        if (!MeridianWorkstation.installed()) {
            test.succeed();
            return;
        }
        var level = test.getLevel().getServer().getLevel(Benchmark.KEY);
        var pos = new BlockPos(244, 96, 40);
        level.getChunkAt(pos);
        var origin = net.minecraft.world.phys.Vec3.atLowerCornerOf(pos).add(.2, 0, .55);
        var instances = MeridianWorkstation.place(level, origin);
        test.assertTrue(instances.size() == 13
                        && instances.stream().map(FurnitureInstance::id).distinct().count() == instances.size(),
                Component.literal("Workstation pieces must have independent IDs"));
        var desk = instances.getFirst();
        var monitor = instances.get(1);
        test.assertTrue(monitor.model().getStateDefinition().getPossibleStates().size() == 4,
                Component.literal("Shared render assets must only register the four rotations"));
        test.assertTrue(SharedFurniture.at(level, monitor.anchor()).contains(desk),
                Component.literal("A real desk and monitor must share a block cell"));
        var shape = level.getBlockState(pos).getCollisionShape(level, pos).toAabbs();
        test.assertTrue(shape.stream().noneMatch(box -> box.contains(.12, .3, .55))
                        && shape.stream().anyMatch(box -> box.contains(.12, .72 + .01, .55)),
                Component.literal("Desk collision must leave legroom and support a player at the tabletop"));
        SharedFurniture.remove(level, monitor.anchor(), monitor.id());
        test.assertTrue(SharedFurniture.at(level, monitor.anchor()).contains(desk)
                        && !SharedFurniture.at(level, monitor.anchor()).contains(monitor),
                Component.literal("Monitor removal must preserve the desk"));
        test.succeed();
    }

    @GameTest
    public void expandedFootprintRetainsLegacyPartIds(GameTestHelper test) {
        for (int y = 0; y < 3; y++) for (int z = 0; z < 4; z++) for (int x = 0; x < 4; x++) {
            int part = FurnitureBlock.part(x, y, z);
            test.assertTrue(FurnitureBlock.partOffset(part).equals(new BlockPos(x, y, z)),
                    Component.literal("Footprint index must round-trip"));
            if (x < 3 && z < 3 && y < 2) {
                test.assertTrue(part == x + 3 * z + 9 * y,
                        Component.literal("Saved foundation block states must keep their part IDs"));
            }
        }
        test.succeed();
    }

    @GameTest
    public void fractionalFurnitureFitsAndResolvesFromEveryCell(GameTestHelper test) {
        var world = test.getLevel();
        BlockPos origin = test.absolutePos(new BlockPos(0, 4, 0));
        var bench = FoundationCatalog.get("test_bench");
        FurniturePlacement.place(world, origin, bench, 0, 1, 0);
        BlockPos proxy = origin.east();
        var state = world.getBlockState(proxy);
        test.assertTrue(state.getBlock() == bench && FurnitureBlock.anchor(proxy, state).equals(origin),
                Component.literal("Multiblock part must point to the underlying anchor"));
        var collision = world.getBlockState(origin).getCollisionShape(world, origin).toAabbs();
        test.assertTrue(collision.stream().noneMatch(box -> box.contains(.65, .35, .4))
                        && collision.stream().anyMatch(box -> box.contains(.35, .35, .4))
                        && collision.stream().anyMatch(box -> box.contains(.65, .80, .4)),
                Component.literal("Fractional tabletop and leg must leave the legroom clear"));
        FurniturePlacement.adjust(world, proxy, 1, 0, 2);
        test.assertTrue(world.isEmptyBlock(proxy) && world.getBlockState(origin.south()).getBlock() == bench
                        && world.getBlockState(origin).getValue(FurnitureBlock.TURN) == 1,
                Component.literal("Rotating a piece must update the cells atomically"));
        world.setBlockAndUpdate(proxy, Blocks.STONE.defaultBlockState());
        try {
            FurniturePlacement.adjust(world, origin, 0, 0, 0);
            throw new AssertionError("Rotation replaced a neighboring wall");
        } catch (IllegalStateException expected) {
            test.assertTrue(world.getBlockState(origin).getValue(FurnitureBlock.TURN) == 1
                            && world.getBlockState(proxy).is(Blocks.STONE),
                    Component.literal("An obstructed move must preserve both states"));
        }
        FurniturePlacement.remove(world, origin.south());
        test.assertTrue(world.isEmptyBlock(origin) && world.isEmptyBlock(origin.south()),
                Component.literal("Removing by proxy must remove the complete instance"));
        test.succeed();
    }

    @GameTest
    public void portalReachabilityUsesDoorStateAndListenerRoom(GameTestHelper test) {
        var level = test.getLevel().getServer().getLevel(Benchmark.KEY);
        FoundationLab.build(level);
        BlockPos door = new BlockPos(144, FoundationLab.FLOOR + 1, 4);
        test.assertTrue(FoundationLab.sectors(level, 131.5, 6).equals("lit_room")
                        && FoundationLab.sectors(level, 160, 20).equals("dark_room"),
                Component.literal("Closed doors must isolate each sector's debug visibility"));
        level.setBlockAndUpdate(door, level.getBlockState(door).setValue(DoorBlock.OPEN, true));
        test.assertTrue(FoundationLab.sectors(level, 131.5, 6).equals("lit_room, blind_corridor")
                        && FoundationLab.sectors(level, 160, 20).equals("dark_room"),
                Component.literal("Opening one doorway must change only its connected reachability"));
        test.succeed();
    }
}
