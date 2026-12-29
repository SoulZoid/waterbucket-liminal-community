package dev.waterbucket.liminal.foundation;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** F-series anti-tip interlock. One sliding tray per cabinet, anchored in its original cell. */
public final class Drawer {
    private static final int STEPS = 8;
    private static final double TRAVEL = .45;
    private static final String ROW = "drawer_row";
    private static final String STEP = "drawer_step";
    private static final String GOAL = "drawer_goal";

    private static final String REVISION = "drawer_revision";

    private Drawer() {}

    /** Identifies a particular opening, even after a complete close and reopen. */
    public static int revision(FurnitureInstance cabinet) {
        return cabinet.componentInt(REVISION);
    }

    public static void touch(CompoundTag data) {
        data.putInt(REVISION, data.getIntOr(REVISION, 0) + 1);
    }

    public static int count(FurnitureInstance cabinet) {
        return switch (cabinet.model().asset().id()) {
            case "meridian_f200_filing_cabinet" -> 2;
            case "meridian_f400_filing_cabinet" -> 4;
            default -> 0;
        };
    }

    public static int row(FurnitureInstance cabinet) {
        int row = cabinet.componentInt(ROW);
        return row > 0 && row <= count(cabinet) ? row : 0;
    }

    public static double base(FurnitureInstance cabinet, int row) {
        if (row < 1 || row > count(cabinet)) throw new IllegalArgumentException("Invalid drawer row");
        return .088 + .306 * (count(cabinet) - row);
    }

    public static boolean moving(FurnitureInstance cabinet) {
        return row(cabinet) != 0 && cabinet.componentInt(GOAL, -1) >= 0;
    }

    public static double extension(FurnitureInstance cabinet) {
        if (row(cabinet) == 0) return 0;
        double t = Math.clamp(cabinet.componentInt(STEP), 0, STEPS) / (double) STEPS;
        return TRAVEL * t * t * (3 - 2 * t);
    }

    /** Include empty swept cells so workshop cleanup also erases a saved open drawer. */
    public static List<BlockPos> sweptCells(FurnitureInstance cabinet) {
        if (count(cabinet) == 0) return SharedFurniture.cells(cabinet);
        return SharedFurniture.cells(pose(cabinet, 1, STEPS, STEPS));
    }

    // Keep the original cabinet proxy. Only the protruding steel has collision, never the tray contents.
    static double[][] collision(FurnitureInstance cabinet) {
        double z = extension(cabinet);
        if (z == 0) return cabinet.model().asset().collision();
        double y = base(cabinet, row(cabinet));
        return new double[][]{
                cabinet.model().asset().collision()[0],
                {.037, y - .010, .0675 + z, .423, y, .6025 + z},
                {.0345, y - .005, .067 + z, .0455, y + .233, .603 + z},
                {.4145, y - .005, .067 + z, .4255, y + .233, .603 + z},
                {.018, y - .0165, .619 + z, .442, y + .2765, .645 + z},
                {.147, y + .1615, .645 + z, .313, y + .1845, .687 + z}
        };
    }

    public static boolean toggle(ServerLevel level, FurnitureInstance cabinet, int requested) {
        if (requested < 1 || requested > count(cabinet) || moving(cabinet)) return false;
        int current = row(cabinet);
        if (current != 0 && current != requested) return false;
        if (!indexed(level, cabinet)) return false;
        // Check the entire stroke before accepting. Re-check each step if someone walks into it.
        if (current == 0 && !clear(level, cabinet, pose(cabinet, requested, STEPS, STEPS), requested)) {
            return false;
        }
        return advance(level, cabinet, requested, current == 0 ? STEPS : 0);
    }

    static void tick(ServerLevel level, BlockPos pos) {
        for (var cabinet : SharedFurniture.at(level, pos)) {
            if (!cabinet.anchor().equals(pos) || !moving(cabinet)) continue;
            if (!indexed(level, cabinet)) {
                // A neighbouring chunk may not yet have resumed after a reload.
                schedule(level, pos, 20);
                continue;
            }
            int goal = cabinet.componentInt(GOAL);
            if (!advance(level, cabinet, row(cabinet), goal)) {
                // Retract on obstruction. Never close through a player standing on the tray.
                if (goal != 0) {
                    SharedFurniture.replace(level, cabinet, pose(cabinet, row(cabinet), cabinet.componentInt(STEP), 0));
                }
                schedule(level, pos, 5);
            }
        }
    }

    public static boolean accessible(ServerLevel level, FurnitureInstance cabinet, int requested) {
        if (Interactive.tray(cabinet)) return requested==1 && Interactive.openTray(cabinet) && indexed(level,cabinet);
        return requested > 0 && row(cabinet)==requested && !moving(cabinet)
                && extension(cabinet)==TRAVEL && indexed(level,cabinet);
    }

    private static boolean indexed(ServerLevel level, FurnitureInstance cabinet) {
        for (var pos : SharedFurniture.cells(cabinet)) {
            if (!level.hasChunkAt(pos) || !SharedFurniture.at(level, pos).contains(cabinet)) return false;
        }
        return true;
    }

    private static FurnitureInstance pose(FurnitureInstance cabinet, int row, int step, int goal) {
        var tag = cabinet.components();
        if (!moving(cabinet) && step != goal) touch(tag);
        if (step == 0) {
            tag.remove(ROW);
            tag.remove(STEP);
        } else {
            tag.putInt(ROW, row);
            tag.putInt(STEP, step);
        }
        if (step == goal) tag.remove(GOAL);
        else tag.putInt(GOAL, goal);
        return new FurnitureInstance(cabinet.id(), cabinet.model(), cabinet.position(), cabinet.turn(), tag);
    }

    private static boolean advance(ServerLevel level, FurnitureInstance cabinet, int row, int goal) {
        int step = cabinet.componentInt(STEP);
        var next = pose(cabinet, row, step + Integer.compare(goal, step), goal);
        if (!clear(level, cabinet, next, row)) return false;
        SharedFurniture.replace(level, cabinet, next);
        if (moving(next)) schedule(level, cabinet.anchor(), 1);
        return true;
    }

    private static void schedule(ServerLevel level, BlockPos pos, int delay) {
        level.scheduleTick(pos, level.getBlockState(pos).getBlock(), delay);
    }

    private static boolean clear(ServerLevel level, FurnitureInstance old, FurnitureInstance next, int row) {
        double y = base(old, row);
        double end = .687 + Math.max(extension(old), extension(next));
        var sweep = old.transform(new double[]{.018, y - .0165, .687, .442, y + .2765, end});
        if (!level.getEntities((Entity) null, sweep, entity -> entity.isAlive() && !entity.isSpectator()).isEmpty()) {
            return false;
        }
        for (var pos : SharedFurniture.cells(next)) {
            if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos)) return false;
            if (level.isEmptyBlock(pos)) continue;
            if (!(level.getBlockEntity(pos) instanceof FurnitureCell cell)) return false;
            if (cell.members().size() >= FurnitureCell.MAX_MEMBERS && !cell.members().contains(old)) return false;
            for (var other : cell.members()) {
                if (other.id().equals(old.id())) continue;
                for (var box : collision(other)) if (other.transform(box).intersects(sweep)) return false;
            }
        }
        return true;
    }
}
