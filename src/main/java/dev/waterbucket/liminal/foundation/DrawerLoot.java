package dev.waterbucket.liminal.foundation;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A physical battery in a specific tray. Its row marker lives in the shared furniture snapshot. */
public final class DrawerLoot {
    // The front lip occludes the middle of an upper tray from standing height.
    // Seat the cell farther back, retaining clearance from the cabinet above.
    public static final double CELL_Z = .41;
    public static final String CELL = "spare_cell_row";

    private DrawerLoot() {}

    public static boolean present(FurnitureInstance cabinet, int row) {
        return row > 0 && (row <= Drawer.count(cabinet) || row==1 && Interactive.tray(cabinet)) && cabinet.componentInt(CELL) == row;
    }

    public static Vec3 center(FurnitureInstance cabinet, int row) {
        if (Interactive.tray(cabinet)) return Interactive.anchor(cabinet,"storage").add(0,.0325,0);
        return cabinet.transform(.23, Drawer.base(cabinet, row) + .0325, CELL_Z + Drawer.extension(cabinet));
    }

    /** Stop at the first solid surface. A player cannot take a cell through the tray face. */
    public static boolean exposed(FurnitureInstance cabinet, Vec3 eye, Vec3 hit) {
        if (Interactive.tray(cabinet)) {
            return Interactive.openTray(cabinet) && present(cabinet,1)
                    && AABB.ofSize(center(cabinet,1),.08,.065,.15).clip(eye,hit).isPresent();
        }
        int row = Drawer.row(cabinet);
        if (!present(cabinet, row) || Drawer.moving(cabinet) || Drawer.extension(cabinet) < .44) return false;
        double y = Drawer.base(cabinet, row);
        double z = CELL_Z + Drawer.extension(cabinet);
        return new AABB(cabinet.transform(.19, y, z - .075), cabinet.transform(.27, y + .065, z + .075))
                .clip(eye, hit).isPresent();
    }

    public static int front(FurnitureInstance cabinet, Vec3 hit) {
        int open = Drawer.row(cabinet);
        for (int row = 1; (row <= Drawer.count(cabinet) || row==1 && Interactive.tray(cabinet)); row++) {
            if (open != 0 && row != open) continue;
            double y = Drawer.base(cabinet, row);
            double z = Drawer.extension(cabinet);
            if (new AABB(cabinet.transform(.018, y - .017, z + .618),
                    cabinet.transform(.442, y + .277, z + .688)).inflate(.003).contains(hit)) return row;
        }
        return 0;
    }
}
