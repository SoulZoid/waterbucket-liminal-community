package dev.waterbucket.liminal.foundation;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Placements measured from the supplied powered cubicle reference, at one block per metre. */
public final class MeridianWorkstation {
    public static final Vec3 ORIGIN = new Vec3(137.2, 65, 9.55);
    private record Placement(String asset, double x, double y, double z, int turn) {}
    private static final List<Placement> LAYOUT = List.of(
            new Placement("meridian_series_140_desk_optimized", -.7, 0, -.35, 0),
            new Placement("meridian_m17_crt_optimized", -.3615, .74, -.27, 0),
            new Placement("meridian_m420_tower", .308, .74, -.259, 0),
            new Placement("meridian_k104_keyboard", -.401, .74, .145, 0),
            new Placement("meridian_m2_mouse", .113, .74, .1805, 0),
            new Placement("meridian_task_210_chair_optimized", -.46498, 0, .40447, 2),
            new Placement("meridian_p140_panel_150", -.75, 0, -.484, 0),
            new Placement("meridian_p140_panel_120", -.834, 0, -.4, 3),
            new Placement("meridian_p140_panel_120", .736, 0, -.4, 3),
            new Placement("meridian_p140_corner_post", -.825, 0, -.475, 0),
            new Placement("meridian_p140_corner_post", .745, 0, -.475, 0),
            new Placement("meridian_crt_power_cable", -.4787, .1785, -.397, 0),
            new Placement("meridian_tower_power_cable", -.4146, .1785, -.397, 0));

    static final double DESK_PLAN_SCALE = 1.12;
    private static final double DESK_HEIGHT_SCALE = 1.05;

    private MeridianWorkstation() {}

    public static boolean installed() { return LAYOUT.stream().allMatch(part -> FoundationCatalog.get(part.asset()) != null); }

    static double sharedPitch() {
        return LAYOUT.get(8).x() - LAYOUT.get(7).x();
    }

    static List<FurnitureInstance> assembly(Vec3 origin, int turn, boolean cubicle, boolean poweredScreen, boolean sharedSide,
                                            boolean refined, java.util.function.IntFunction<java.util.UUID> ids) {
        var parts = new java.util.ArrayList<FurnitureInstance>();
        for (int i = 0; i < LAYOUT.size(); i++) {
            var part = LAYOUT.get(i);
            if ((!cubicle && i >= 6 && i <= 10 && !(poweredScreen && i == 6))
                    || (sharedSide && (i == 7 || i == 9))) continue;
            var model = FoundationCatalog.get(part.asset());
            var size = model.asset().size();
            double width = size[part.turn() % 2 == 0 ? 0 : 2];
            double depth = size[part.turn() % 2 == 0 ? 2 : 0];
            double px = part.x(), pz = part.z();
            double y = i >= 1 && i <= 4 ? Math.max(part.y(), .745001) : part.y();
            double sx = 1, sy = 1, sz = 1;
            if (refined) {
                px *= DESK_PLAN_SCALE;
                pz *= DESK_PLAN_SCALE;
                if (i == 0 || i >= 11) {
                    sx = DESK_PLAN_SCALE;
                    sz = DESK_PLAN_SCALE;
                    sy = i == 0 ? DESK_HEIGHT_SCALE : 1 + (.745 * (DESK_HEIGHT_SCALE - 1)) / (.745 - part.y());
                } else if (i <= 4) {
                    y *= DESK_HEIGHT_SCALE;
                } else if (i == 6) {
                    sx = DESK_PLAN_SCALE;
                } else if (i == 7 || i == 8) {
                    sz = DESK_PLAN_SCALE;
                }
            }
            width *= sx;
            depth *= sz;
            double x = switch (turn) {
                case 1 -> -pz - depth;
                case 2 -> -px - width;
                case 3 -> pz;
                default -> px;
            };
            double z = switch (turn) {
                case 1 -> px;
                case 2 -> -pz - depth;
                case 3 -> -px - width;
                default -> pz;
            };
            var scale = new CompoundTag();
            if (sx != 1) scale.putDouble("width", turn % 2 == 0 ? sx : sz);
            if (sy != 1) scale.putDouble("height", sy);
            if (sz != 1 || sx != sz) scale.putDouble("depth", turn % 2 == 0 ? sz : sx);
            if (turn % 2 != 0 && sx != sz) scale.putDouble("width", sz);
            parts.add(new FurnitureInstance(ids.apply(i), model, origin.add(x, y, z),
                    (part.turn() + turn) % 4, scale));
        }
        return parts;
    }

    public static List<FurnitureInstance> place(ServerLevel level, Vec3 origin) {
        if (!installed()) throw new IllegalStateException("This build does not contain the private Meridian workstation resources");
        var instances = LAYOUT.stream().map(placement -> new FurnitureInstance(java.util.UUID.randomUUID(),
                FoundationCatalog.get(placement.asset()), origin.add(placement.x(), placement.y(), placement.z()),
                placement.turn(), new CompoundTag())).toList();
        SharedFurniture.placeAll(level, instances);
        return instances;
    }
}
