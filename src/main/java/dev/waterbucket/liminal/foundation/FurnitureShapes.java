package dev.waterbucket.liminal.foundation;

import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Reuse exact cell-local box sequences across placements, sides and chunk reloads. */
final class FurnitureShapes {
    private static final int LIMIT = 256;
    private static final LinkedHashMap<List<AABB>, VoxelShape> CACHE = new LinkedHashMap<>(LIMIT, .75f, true);

    private FurnitureShapes() {}

    static VoxelShape union(List<AABB> boxes) {
        if (boxes.isEmpty()) return Shapes.empty();
        if (boxes.size() == 1) return Shapes.create(boxes.getFirst()).optimize();
        // Cache neither world references nor arbitrarily complex assemblies.
        boolean cacheable = boxes.size() <= 96;
        if (cacheable) synchronized (CACHE) {
            var existing = CACHE.get(boxes);
            if (existing != null) return existing;
        }
        // Keep the original join order and precision. Do the expensive work
        // outside the lock so a client rebuild cannot block the server.
        VoxelShape shape = Shapes.empty();
        for (var box : boxes) shape = Shapes.joinUnoptimized(shape, Shapes.create(box), BooleanOp.OR);
        shape = shape.optimize();
        if (cacheable) synchronized (CACHE) {
            CACHE.put(List.copyOf(boxes), shape);
            if (CACHE.size() > LIMIT) CACHE.pollFirstEntry();
        }
        return shape;
    }
}
