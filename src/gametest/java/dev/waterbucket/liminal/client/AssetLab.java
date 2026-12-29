package dev.waterbucket.liminal.client;

import com.google.gson.Gson;
import dev.waterbucket.liminal.benchmark.Benchmark;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.foundation.FoundationCatalog;
import dev.waterbucket.liminal.foundation.SharedFurniture;
import dev.waterbucket.liminal.foundation.Interactive;
import dev.waterbucket.liminal.generation.Surface;
import java.io.InputStreamReader;
import dev.waterbucket.liminal.foundation.FurnitureInstance;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/** Disposable Fabric test only. Each bay holds at most three exhibits. */
final class AssetLab {
    record Motion(String kind, int ticks, double limit) {}
    record Exhibit(String id, String category, String mount, List<Motion> motions) {
        double base(double height) {
            return switch (mount) {
                case "ceiling" -> 85-height;
                case "wall" -> 82.4-height*.5;
                case "table" -> 81.72;
                default -> 81;
            };
        }

        double depth(double depth) {
            return mount.equals("wall") || mount.equals("skirting") ? depth*.5 : .9;
        }
    }
    record Index(Exhibit[] assets) {}
    record Bay(int x, int z, String name, List<Exhibit> items) {}

    static void play(ClientGameTestContext context) {
        var stream = Objects.requireNonNull(AssetLab.class.getResourceAsStream("/registry.json"), "Generate asset overlay");
        var index = new Gson().fromJson(new InputStreamReader(stream), Index.class);
        var tray = java.util.Arrays.stream(index.assets()).filter(e -> e.id().equals("af_typing_return"))
                .flatMap(e -> e.motions().stream()).filter(m -> m.kind().equals("tray")).findFirst().orElseThrow();
        List<Bay> bays = new ArrayList<>();
        for (var e : index.assets()) {
            if (bays.isEmpty() || !bays.getLast().name().equals(e.category()) || bays.getLast().items().size() == 3) {
                int n = bays.size();
                bays.add(new Bay(204 + n % 5 * 10, n / 5 * 10, e.category(), new ArrayList<>()));
            }
            bays.getLast().items().add(e);
        }
        for (String scene : List.of("office", "utility", "corridor", "chairs", "stock", "motion", "low", "warm", "cool")) {
            int n = bays.size();
            bays.add(new Bay(204 + n % 5 * 10, n / 5 * 10, scene, List.of()));
        }
        context.getInput().resizeWindow(960, 540);
        context.runOnClient(c -> {
            c.options.gamma().set(.8);
            c.options.guiScale().set(2);
            c.resizeDisplay();
        });
        try (var session = context.worldBuilder().create()) {
            var server = session.getServer();
            context.waitFor(c -> c.player != null && c.getConnection() != null, 400);
            server.runCommand("execute in waterbucket_liminal:benchmark run tp @a 224 82 24");
            context.waitFor(c -> c.level != null && c.level.dimension().equals(Benchmark.KEY), 600);
            server.runCommand("gamemode spectator @a");
            if ("1".equals(System.getenv("LIMINAL_INTERACTIVE_STRESS"))) {
                InteractiveStress.run(context, session,
                        (level, origin) -> Interactive.place(level, origin, "cabinet"),
                        (level, origin) -> {
                            var drawer = Interactive.find(level, origin, "drawer_1");
                            if (!Interactive.toggle(level, drawer) || Interactive.toggle(level, drawer))
                                throw new AssertionError("Drawer did not accept exactly one request");
                        });
                return;
            }
            server.runOnServer(mc -> {
                var level = Objects.requireNonNull(mc.getLevel(Benchmark.KEY));
                for (var bay : bays) install(level, bay);
            });
            int number = 0;
            for (var bay : bays) {
                String label = bay.name() + "-" + ++number;
                var names = bay.items().stream().map(Exhibit::id).toList();
                System.out.println("AssetLab " + label + " left to right " + names);
                server.runCommand("execute in waterbucket_liminal:benchmark run tp @a " + (double) bay.x() + " 81.25 " + (bay.z()+6.0) + (bay.name().equals("lighting") ? " 180 3" : " 180 14"));
                context.waitFor(c -> c.player != null && Math.abs(c.player.getZ()-bay.z()-6)<.1
                        && Math.abs(c.player.getX()-bay.x())<.1, 300);
                session.getClientWorld().waitForChunksRender(1200);
                context.runOnClient(c -> c.gui.getChat().clearMessages(false));
                context.runOnClient(c -> c.gui.setOverlayMessage(Component.literal(
                        names.isEmpty() ? label : String.join("   /   ", names)), false));
                context.waitTicks(12);
                if (bay.name().equals("motion")) {
                    var leaf = new AtomicReference<FurnitureInstance>();
                    var origin = new Vec3(bay.x()-.318,81.6,bay.z()+1.2);
                    server.runOnServer(mc -> leaf.set(SharedFurniture.place(mc.getLevel(Benchmark.KEY),
                            FoundationCatalog.get("af_tray_leaf"),origin,0)));
                    server.runCommand("execute in waterbucket_liminal:benchmark run tp @a " + (bay.x()+.9)
                            + " 80.24 " + (bay.z()+2.85) + " 149 8");
                    context.waitTicks(10);
                    for (int frame=1;frame<=tray.ticks();frame++) {
                        double t = (double) frame / tray.ticks();
                        var target = origin.add(0,0,tray.limit()*t*t*(3-2*t));
                        server.runOnServer(mc -> leaf.set(SharedFurniture.move(mc.getLevel(Benchmark.KEY),
                                leaf.get().anchor(),leaf.get().id(),target,0)));
                        context.waitTicks(1);
                    }
                }
                if (List.of("chairs","stock","office").contains(bay.name()))
                    ExpeditionClientTest.measureFrameTime(context, "AssetLab " + label);
                context.takeScreenshot(label);
                int slot = 0;
                for (var e : bay.items()) {
                    double[] size = FoundationCatalog.get(e.id()).asset().size();
                    double center = bay.x() + (slot++ - (bay.items().size()-1)/2.0)*2.55;
                    double focus = e.base(size[1]) + size[1]*.5;
                    double distance = Math.max(.28, Math.max(size[0]*.69,size[1]*1.08)+size[2]*.55);
                    double rise = Math.min(1.1,distance*(size[1]<.66 ? .66 : .32));
                    if (e.mount().equals("ceiling")) rise = -distance;
                    if (e.mount().equals("wall")) rise = distance*.19;
                    double pitch = Math.toDegrees(Math.atan2(rise, distance*1.06));
                    server.runCommand(String.format(java.util.Locale.ROOT,
                            "execute in waterbucket_liminal:benchmark run tp @a %.4f %.4f %.4f 161 %.2f",
                            center + distance*.344, focus + rise - 1.62, bay.z()+e.depth(size[2])+distance, pitch));
                    context.runOnClient(c -> c.options.hideGui = true);
                    context.waitTicks(7);
                    context.takeScreenshot(e.id());
                    context.runOnClient(c -> c.options.hideGui = false);
                }
                if (bay.name().equals("office") || bay.name().equals("utility")) {
                    server.runCommand("execute in waterbucket_liminal:benchmark run tp @a " + (bay.x()-2.4)
                            + " 81.1 " + (bay.z()+4.5) + " -146 " + (bay.name().equals("utility") ? -17 : 20));
                    context.waitTicks(15);
                    context.takeScreenshot(label+"-side");
                }
                context.runOnClient(c -> System.out.println("AssetLab fps " + label + " " + c.getFps()));
            }
        }
    }

    private static void put(ServerLevel level, String name, double x, double y, double z, int turn) {
        SharedFurniture.place(level, Objects.requireNonNull(FoundationCatalog.get("af_"+name), name), new Vec3(x,y,z), turn);
    }

    private static void install(ServerLevel level, Bay bay) {
        int x = bay.x(), z = bay.z();
        var panel = LiminalBlocks.state(switch (bay.name()) {
            case "warm" -> Surface.VENEER;
            case "cool" -> Surface.CERAMIC_WALL;
            default -> Surface.OFFICE_PANEL;
        });
        var light = LiminalBlocks.state(Surface.OFFICE_FIXTURE).setValue(BlockStateProperties.LIT, true);
        for (int i=-5; i<5; i++) for (int j=-1; j<9; j++) {
            level.setBlock(new BlockPos(x+i,80,z+j), LiminalBlocks.state(Surface.OFFICE_CARPET), 2);
            level.setBlock(new BlockPos(x+i,85,z+j), (bay.name().equals("low") ? i==2 && j==6 : (i==-3 || i==2) && (j==1 || j==5))
                    ? light : LiminalBlocks.state(Surface.CEILING_TILE), 2);
            if (j==-1 || i==-5 || i==4 || j==8)
                for (int y=81;y<85;y++) level.setBlock(new BlockPos(x+i,y,z+j), panel, 2);
        }
        if (!bay.items().isEmpty() || List.of("warm","cool","motion","office").contains(bay.name())) {
            var fill = LiminalBlocks.state(Surface.OFFICE_LIGHT_SOURCE)
                    .setValue(net.minecraft.world.level.block.LightBlock.LEVEL,15);
            for (int offset : new int[]{-3,0,2})
                level.setBlock(new BlockPos(x+offset,82,z+3),fill,2);
        }
        if (bay.name().equals("low")) {
            var bounce = LiminalBlocks.state(Surface.OFFICE_LIGHT_SOURCE)
                    .setValue(net.minecraft.world.level.block.LightBlock.LEVEL,9);
            level.setBlock(new BlockPos(x,83,z+3),bounce,2);
        }
        long start = System.nanoTime();
        int slot = 0;
        for (var e : bay.items()) {
            var model = FoundationCatalog.get(e.id());
            var size = model.asset().size();
            double center = x + (slot++ - (bay.items().size()-1)/2.0)*2.55;
            boolean small = e.mount().equals("table");
            if (small) put(level, "typing_return", center-.525,81,z+.6,0);
            SharedFurniture.place(level, model, new Vec3(center-size[0]/2, e.base(size[1]), z+e.depth(size[2])-size[2]/2),0);
        }
        switch (bay.name()) {
            case "motion" -> put(level,"tray_frame",x-.525,81,z+1,0);
            case "low", "warm", "cool" -> {
                put(level,"chair_blue",x-1,81,z+1,0);
                put(level,"visitor_chair",x+.5,81,z+1,0);
            }
            case "office" -> {
                put(level,"open_bookcase",x-3,81,z,0);
                put(level,"typing_return",x-.5,81,z+1,0);
                put(level,"desk_phone",x-.4,81.72,z+1.1,0);
                put(level,"library_task_light",x+.12,81.72,z+1.02,0);
                put(level,"copy_stock",x-.15,81.72,z+1.2,0);
                put(level,"wastebasket",x+.68,81,z+1,0);
                for (int i=0;i<6;i++) put(level,"ring_binder",x-2.96+i*.076,81.436,z+.025,0);
                put(level,"school_board",x-.9,82.15,z,0);
                put(level,"visitor_chair",x-.25,81,z+2,2);
                put(level,"records_cupboard",x+1,81,z,0);
            }
            case "utility" -> {
                put(level,"dry_transformer",x-1,81,z,0);
                put(level,"intake_louvre",x-1,83,z,0);
                put(level,"service_trolley",x+1.7,81,z+1,0);
                put(level,"panel_radiator",x-2.8,81.15,z,0);
                put(level,"fused_disconnect",x+1,82,z,0);
                // The 720 mm elbow ends on x+1. The final flange meets the wall at x+4.
                for (int j=0;j<3;j++) put(level,"duct_run",x+.28,84.72,z+j,0);
                put(level,"duct_elbow",x+.28,84.72,z+3,0);
                for (int i=1;i<=3;i++) put(level,"duct_run",x+i,84.72,z+3.28,3);
            }
            case "corridor" -> {
                for (int j=0;j<7;j++) for (int side : new int[]{-1,1})
                    put(level,"service_wall",x+side*1.5,81,z+j,side==1?1:3);
                put(level,"door_lining",x-.51,81,z,0);
            }
            case "chairs", "stock" -> {
                boolean chairs = bay.name().equals("chairs");
                var positions = new ArrayList<Vec3>(48);
                for (int i=0;i<8;i++) for (int j=0;j<6;j++)
                    positions.add(new Vec3(x-3.5+i*.87,81,z+j*(chairs?.8:.38)));
                SharedFurniture.placeGroup(level, FoundationCatalog.get(chairs?"af_visitor_chair":"af_copy_stock"), positions, 0);
            }
        }
        long elapsed = (System.nanoTime()-start)/1000;
        int cells = 0, members = 0, shapes = 0;
        long scan = System.nanoTime();
        for (var pos : BlockPos.betweenClosed(x-4,81,z,x+3,84,z+7)) {
            var occupants = SharedFurniture.at(level, pos);
            if (occupants.isEmpty()) continue;
            cells++;
            members += occupants.size();
            shapes += level.getBlockState(pos).getCollisionShape(level,pos).toAabbs().size();
        }
        if (bay.name().equals("chairs") && (cells!=40 || members!=104 || shapes!=1777))
            throw new AssertionError("Chair collision scan changed: " + cells + "/" + members + "/" + shapes);
        if (shapes==0) throw new AssertionError("No collision in " + bay.name());
        System.out.println("AssetLab occupancy " + bay.name() + " " + cells + " " + members + " " + shapes
                + " " + (System.nanoTime()-scan)/1000);
        System.out.println("AssetLab placement_us " + bay.name() + " " + elapsed);
    }
}
