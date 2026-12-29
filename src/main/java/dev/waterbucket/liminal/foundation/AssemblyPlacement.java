package dev.waterbucket.liminal.foundation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** Stages a complete assembly against a caller-defined placement region and occupied geometry. */
public final class AssemblyPlacement {
    private AssemblyPlacement() {}

    public static boolean stage(List<FurnitureInstance> group, Predicate<BlockPos> available,
                                List<AABB> solids, Map<BlockPos, List<FurnitureInstance>> cells) {
        var pending = new LinkedHashMap<BlockPos, List<FurnitureInstance>>();
        var boxes = new ArrayList<AABB>();
        for (var piece : group) {
            for (var pos : SharedFurniture.cells(piece)) {
                if (!available.test(pos)) return false;
                var members = pending.computeIfAbsent(pos, ignored -> new ArrayList<>());
                if (members.size() + cells.getOrDefault(pos, List.of()).size() >= FurnitureCell.MAX_MEMBERS) return false;
                members.add(piece);
            }
            var pieceBoxes = new ArrayList<AABB>();
            for (var proxy : piece.model().asset().collision()) {
                var box = piece.transform(proxy);
                for (var prior : solids) if (box.intersects(prior)) return false;
                for (var sibling : boxes) if (box.intersects(sibling)) return false;
                pieceBoxes.add(box);
            }
            boxes.addAll(pieceBoxes);
        }
        solids.addAll(boxes);
        pending.forEach((pos, members) -> cells.computeIfAbsent(pos, ignored -> new ArrayList<>()).addAll(members));
        return true;
    }
}
