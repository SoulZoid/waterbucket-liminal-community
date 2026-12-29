package dev.waterbucket.liminal.server;

import dev.waterbucket.liminal.dimension.PlantBlocks;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.electrical.FreightCircuit;
import dev.waterbucket.liminal.expedition.ObjectiveRoutes;
import dev.waterbucket.liminal.generation.FloorPlan;
import dev.waterbucket.liminal.generation.OfficeArchitecture;
import dev.waterbucket.liminal.generation.LiftLayout;
import dev.waterbucket.liminal.survival.PhysicalKit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import dev.waterbucket.liminal.generation.DispatchStation;
import dev.waterbucket.liminal.generation.OfficeDirectory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/** Physical wiring harness of the landing relay. All offsets are measured from the left lift leaf. */
final class FreightFeed {
    enum Fault { OPEN_BREAKER, FAILED_SUPPLY, SEVERED_FEED, EXHAUSTED_RESERVE, LOOSE_COIL }
    static final int SOCKET = -5, METER = -4, COIL = -3, CUT = 3, BREAKER = 5, SOURCE = 6;
    static final String ID = "freight_feed";
    static final String BUS = "control_bus";
    private static final int LEGACY_FAULTS = 4;
    private final BlockPos origin;
    private final List<Part> fixed = new ArrayList<>();
    private final Fault fault;
    private final List<Part> stations = new ArrayList<>();
    private record Part(BlockPos pos, String id, Direction face) {
        BlockState state() { return PlantBlocks.state(id, face); }
    }

    /** One owner of the installed item. Saved alongside player inventories in a single atomic file. */
    static final class Bay {
        boolean closed;
        boolean coilDisconnected;
        PhysicalKit battery;
        int charge() { return battery == null ? -1 : battery.cellCharge(); }
        boolean exchange(PhysicalKit kit) {
            if (battery == null) {
                int slot = kit.bestCell();
                if (slot < 0) return false;
                battery = kit.extract(slot);
            } else {
                if (!kit.receive(battery)) return false;
                battery = null;
            }
            return true;
        }
    }

    FreightFeed(Pocket pocket, FloorPlan plan) {
        var lift = LiftLayout.at(plan, plan.exit());
        origin = new BlockPos(pocket.x() + lift.x(), Pocket.BASE_Y + 2, pocket.z() + lift.z() - 1);
        int seed = Long.hashCode(plan.seed());
        fault = plan.architecture().revision() >= OfficeArchitecture.INTERLOCK_VERSION && Math.floorMod(seed, 7) == 3
                ? Fault.LOOSE_COIL : Fault.values()[Math.floorMod(seed, LEGACY_FAULTS)];
        for (int x = SOCKET; x <= SOURCE; x++) fixed.add(wire(x));
        fixed.add(new Part(at(SOURCE), fault == Fault.FAILED_SUPPLY ? "source_fault" : "source", Direction.NORTH));
        for (var station : DispatchStation.layout(plan)) {
            var pos = new BlockPos(pocket.x() + station.x(), Pocket.BASE_Y + 2, pocket.z() + station.z());
            stations.add(new Part(pos, station.id(), Direction.valueOf(station.facing().name())));
        }
        for (var part : dev.waterbucket.liminal.generation.OfficeFixtures.layout(plan)) {
            var pos = new BlockPos(pocket.x() + part.x(), Pocket.BASE_Y + part.y(), pocket.z() + part.z());
            fixed.add(new Part(pos, part.model(), Direction.valueOf(part.face().name())));
        }
        for (var sign : OfficeDirectory.layout(plan)) {
            var pos = new BlockPos(pocket.x() + sign.x(), Pocket.BASE_Y + 2, pocket.z() + sign.z());
            fixed.add(new Part(pos, sign.model(), Direction.valueOf(sign.facing().name())));
        }
    }

    private Part wire(int x) {
        BlockPos pos = at(x).above();
        return switch (x) {
            case SOCKET -> new Part(pos, "drop", Direction.EAST);
            case SOURCE -> new Part(pos, "drop", Direction.WEST);
            case BREAKER -> new Part(pos, "split", Direction.NORTH);
            case METER, COIL -> new Part(pos, "junction", Direction.NORTH);
            default -> x == CUT && fault == Fault.SEVERED_FEED
                    ? new Part(pos, "gap", Direction.NORTH) : new Part(pos, "cable", Direction.EAST);
        };
    }

    Bay initial() {
        var bay = new Bay();
        bay.coilDisconnected = fault == Fault.LOOSE_COIL;
        bay.closed = bay.coilDisconnected || fault == Fault.FAILED_SUPPLY || fault == Fault.SEVERED_FEED;
        if (fault == Fault.EXHAUSTED_RESERVE) bay.battery = PhysicalKit.spentCell();
        return bay;
    }

    BlockPos at(int x) { return origin.offset(x, 0, 0); }
    List<BlockPos> cells() {
        var cells = new ArrayList<BlockPos>();
        fixed.forEach(p -> cells.add(p.pos()));
        stations.forEach(p -> cells.add(p.pos()));
        cells.add(at(SOCKET));
        cells.add(at(BREAKER));
        cells.add(at(METER));
        cells.add(at(COIL));
        return cells;
    }

    BlockPos stationPosition(ServerLevel level, String id, boolean engaged) {
        for (var station : stations) {
            if (!station.id().equals(id) || !level.hasChunkAt(station.pos())) continue;
            var expected = PlantBlocks.state(id + (engaged ? "_set" : "_idle"), station.face());
            if (level.getBlockState(station.pos()) == expected) return station.pos();
        }
        return null;
    }

    String station(BlockPos pos) {
        for (var station : stations) if (station.pos().equals(pos)) return station.id();
        return null;
    }

    void display(ServerLevel level, Map<String, String> state, ObjectiveRoutes routes) {
        for (var station : stations) {
            var suffix = switch (routes.status(station.id(), state)) {
                case COMPLETE -> "_set";
                case AVAILABLE -> "_idle";
                case BLOCKED -> "_wait";
            };
            level.setBlock(station.pos(), PlantBlocks.state(station.id() + suffix, station.face()), 2);
        }
    }

    void install(ServerLevel level, Bay bay) {
        for (var part : fixed) level.setBlock(part.pos(), part.state(), 2);
        controls(level, bay);
        level.setBlock(at(COIL), PlantBlocks.state(bay.coilDisconnected ? "motor_loose" : "motor", Direction.NORTH), 2);
    }

    void controls(ServerLevel level, Bay bay) {
        level.setBlock(at(BREAKER), PlantBlocks.state(bay.closed ? "breaker_on" : "breaker_off", Direction.NORTH), 2);
        String id = bay.charge() < 0 ? "socket_empty" : bay.charge() == 0 ? "socket_dead" : "socket_charged";
        level.setBlock(at(SOCKET), PlantBlocks.state(id, Direction.NORTH), 2);
    }

    boolean seatCoil(ServerLevel level, Bay bay, FreightCircuit.Reading reading) {
        if (!bay.coilDisconnected || reading.busVolts() >= 1
                || level.getBlockState(at(COIL)) != PlantBlocks.state("motor_loose", Direction.NORTH)) return false;
        bay.coilDisconnected = false;
        level.setBlock(at(COIL), PlantBlocks.state("motor", Direction.NORTH), 2);
        return true;
    }

    FreightCircuit.Reading read(ServerLevel level, boolean mains, Bay bay) {
        boolean line = mains && level.getBlockState(at(SOURCE)) == PlantBlocks.state("source", Direction.NORTH);
        boolean coil = level.getBlockState(at(COIL)) == PlantBlocks.state("motor", Direction.NORTH);
        int charge = bay.charge();
        for (int x = SOCKET; x <= SOURCE; x++) {
            var part = wire(x);
            if (!part.id().equals("gap") && level.getBlockState(part.pos()) == part.state()) continue;
            if (x > COIL) line = false;
            else if (x == COIL) coil = false;
            else charge = -1;
        }
        if (level.getBlockState(at(SOCKET)) != PlantBlocks.state("socket_charged", Direction.NORTH)) charge = -1;
        boolean closed = level.getBlockState(at(BREAKER)) == PlantBlocks.state("breaker_on", Direction.NORTH);
        return FreightCircuit.evaluate(line, closed, charge, SOURCE - COIL + 2, line, coil);
    }

    void diagnose(ServerLevel level, Bay bay, boolean mains, DispatchPower supply) {
        String code;
        if (!mains) code = "main";
        else if (supply != DispatchPower.LOCKED) code = supply.name().toLowerCase(java.util.Locale.ROOT);
        else if (bay.coilDisconnected) code = "coil";
        else if (fault == Fault.FAILED_SUPPLY) code = "transformer";
        else if (fault == Fault.SEVERED_FEED) code = "line";
        else if (bay.charge() == 0) code = "spent";
        else code = bay.closed ? "idle" : "breaker";
        var card = at(SOCKET - 1);
        var state = PlantBlocks.state("fault_" + code, Direction.NORTH);
        if (level.getBlockState(card) != state) level.setBlock(card, state, 2);
    }

    void indicate(ServerLevel level, boolean powered) {
        level.setBlock(at(METER), PlantBlocks.state(powered ? "meter_live" : "meter_zero", Direction.NORTH), 2);
    }
}
