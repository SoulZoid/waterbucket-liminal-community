package dev.waterbucket.liminal.generation;

import java.util.SplittableRandom;

/** Architecture shared by the painter and the rendering snapshot. Coordinates are floor-local. */
public record NativeRoom(int x, int z, int width, int length, int height, Family family, int detail, int doors, boolean markerRoom) {
    public enum Family { OFFICE, TUNNEL, POOL, STAIR }

    public NativeRoom {
        if (width < 3 || width >= Architect.CELL || length < 3 || length >= Architect.CELL
                || height < 2 || height >= Architect.HEIGHT || detail < 0 || detail >= 12
                || doors < 0 || doors > 15) throw new IllegalArgumentException("Invalid native room");
    }

    public static NativeRoom from(FloorPlan plan, FloorPlan.Room room) {
        var random = new SplittableRandom(plan.seed() ^ (0x9E3779B97F4A7C15L * (room.id() + 1))
                ^ ((long) plan.depth() << 32));
        Family family = plan.objective() == null ? family(plan.seed(), room.id(), plan.entry(), plan.exit()) : Family.OFFICE;
        int doors = 0;
        if (plan.architecture() != null) {
            for (var port : plan.architecture().ports()) {
                if (port.room() != room.id()) continue;
                doors |= port.outward() == Facing.NORTH ? 4 : 8;
            }
        }
        for (var passage : plan.architecture() == null ? plan.passages() : java.util.List.<FloorPlan.Passage>of()) {
            if (!passage.connects(room.id())) continue;
            doors |= switch (passage.other(room.id()) - room.id()) {
                case -1 -> 1;
                case 1 -> 2;
                case -Architect.COLUMNS -> 4;
                case Architect.COLUMNS -> 8;
                default -> 0;
            };
        }
        return new NativeRoom(room.left() + 1, room.north() + 1, room.width() - 2,
                room.length() - 2, room.height() - 1, family, random.nextInt(12), doors, room.id() == plan.entry() || room.id() == plan.exit());
    }

    static Family family(long seed, int room, int entry, int exit) {
        if (room == entry || room == exit) return Family.OFFICE;
        return switch ((room + (int) (seed & 3)) & 3) {
            case 0 -> Family.OFFICE;
            case 1 -> Family.TUNNEL;
            case 2 -> Family.POOL;
            default -> Family.STAIR;
        };
    }

    int centerX() { return x + width / 2; }
    int centerZ() { return z + length / 2; }
    int westWall() { return x - 1; }
    int eastWall() { return x + width; }
    int northWall() { return z - 1; }
    int southWall() { return z + length; }

    public boolean contains(double px, double pz) {
        return px >= x && px < x + width && pz >= z && pz < z + length;
    }

    /** The wet bay occupies a corner, leaving both main doorway axes open. */
    public int bayWidth() { return Math.min(width / 2 - 2, 3 + detail % 3); }
    public int waterLayers() { return detail % 3 == 0 ? 2 : 1; }
    public int poolLampHeight() { return Math.min(height, waterLayers() + 3); }
    public int poolLampX() { return (bayWidth() + 1) / 2; }
    public int poolLampZ() { return (bayLength() + 1) / 2; }
    public boolean hasRamp() { return family == Family.STAIR && detail % 2 == 0; }
    public int bayLength() { return Math.min(length / 2 - 2, 4 + detail % 3); }

    public double tunnelInset(double z, boolean eastWall) {
        double distance = eastWall ? length - 1 - z : z - 1;
        return distance < 0 || distance >= 2 * ArchitecturalProfiles.CURVE_BLOCKS ? 0
                : ArchitecturalProfiles.curve(Math.min(distance, 2 * ArchitecturalProfiles.CURVE_BLOCKS - distance));
    }

    void build(Blueprint layout) {
        if (family == Family.OFFICE) return;
        Surface wall = family == Family.STAIR ? Surface.PAINTED_CONCRETE : Surface.CERAMIC_WALL;
        Surface floor = family == Family.TUNNEL ? Surface.LINOLEUM : Surface.CERAMIC_FLOOR;
        for (int px = x; px < x + width; px++) for (int pz = z; pz < z + length; pz++) {
            layout.set(px, 0, pz, floor);
            layout.set(px, height + 1, pz, Surface.CONCRETE_CEILING);
        }
        for (int y = 1; y <= height; y++) {
            for (int px = x; px < x + width; px++) {
                layout.set(px,y,z-1,wall);
                layout.set(px,y,z+length,wall);
            }
            for (int pz = z; pz < z + length; pz++) {
                layout.set(x-1,y,pz,wall);
                layout.set(x+width,y,pz,wall);
            }
        }
        if (family == Family.TUNNEL) {
            int span = ArchitecturalProfiles.CURVE_BLOCKS;
            for (int row = 0; row < span * 2; row++) {
                var shape = ArchitecturalProfiles.curveBlock(Math.min(row, span * 2 - 1 - row), row >= span);
                for (int y = 1; y <= height; y++) {
                    layout.set(x, y, z + 1 + row, shape, Facing.NORTH);
                    layout.set(x + width - 1, y, z + length - 2 - row, shape, Facing.SOUTH);
                }
            }
        }
        int lights = length >= 13 ? 3 : 2;
        for (int i = 0; i < lights; i++) {
            int pz = z + (i + 1) * length / (lights + 1);
            layout.set(x + width/2 - 2, height, pz, Surface.FLUORESCENT_COLD);
            layout.set(x + width/2 + 2, height, pz, Surface.FLUORESCENT_COLD);
        }
        if (family == Family.POOL) {
            for (int px = 0; px <= bayWidth(); px++) for (int pz = 0; pz <= bayLength(); pz++) {
                boolean edge = px == 0 || pz == 0 || px == bayWidth() || pz == bayLength();
                for (int y = 1; y <= waterLayers(); y++) {
                    layout.set(x+px,y,z+pz,edge ? Surface.CERAMIC_FLOOR : Surface.WATER);
                }
            }
        }
        if (family == Family.POOL && waterLayers() == 2) {
            for (int px = x + 1; px <= x + 2; px++) {
                layout.set(px, 1, z + bayLength() + 1, Surface.CERAMIC_FLOOR);
                layout.set(px, 2, z + bayLength() + 1, Surface.TREAD_TWO);
                layout.set(px, 1, z + bayLength() + 2, Surface.CERAMIC_FLOOR);
                layout.set(px, 1, z + bayLength() + 3, Surface.TREAD_TWO);
            }
        }
        if (family == Family.POOL && height >= 4) {
            layout.set(x + poolLampX(), poolLampHeight(), z + poolLampZ(), Surface.FLUORESCENT_COLD);
            for (int y = poolLampHeight() + 1; y <= height; y++) {
                layout.set(x + poolLampX(), y, z + poolLampZ(), Surface.VERTICAL_PIPE);
            }
            for (int row = 1; row < bayLength(); row += 2) {
                for (int y = waterLayers() + 1; y < height; y++) {
                    layout.set(x, y, z + row, Surface.COLUMN);
                    layout.set(x + bayWidth(), y, z + row, Surface.COLUMN);
                }
            }
        }
        if (family == Family.STAIR && width >= 9 && length >= 13) {
            int length = hasRamp() ? ArchitecturalProfiles.RAMP_BLOCKS : 7;
            for (int step = 0; step < length; step++) {
                for (int px = x + 1; px <= x + 2; px++) {
                    if (hasRamp()) {
                        int half = length / 2;
                        layout.set(px, 1, z + step + 1, ArchitecturalProfiles.rampBlock(Math.min(step, length - 1 - step)),
                                step < half ? Facing.NORTH : Facing.SOUTH);
                    } else layout.set(px, 1, z + step + 1, switch (Math.min(step, 6 - step)) {
                        case 0 -> Surface.TREAD_ONE;
                        case 1 -> Surface.TREAD_TWO;
                        case 2 -> Surface.TREAD_THREE;
                        default -> Surface.CERAMIC_FLOOR;
                    });
                }
            }
        }
    }
}
