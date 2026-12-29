package dev.waterbucket.liminal.foundation;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import org.junit.jupiter.api.Test;

class FurnitureShapesTest {
    @Test
    void exactLocalGeometrySurvivesPoseChangesAndEviction() {
        var fixed = new AABB(0, .125, 0, .45, .35, .9);
        var moving = new AABB(.1, .2, .3, .7, .8, .6);
        var boxes = new ArrayList<>(List.of(fixed, moving));
        var first = FurnitureShapes.union(boxes);
        boxes.clear();
        assertTrue(FurnitureShapes.union(boxes).isEmpty());
        assertSame(first, FurnitureShapes.union(List.of(fixed, moving)));
        for (int step = 1; step <= 300; step++) {
            var pose = moving.move(step / 1000.0, 0, 0);
            var expected = Shapes.joinUnoptimized(Shapes.empty(), Shapes.create(fixed), BooleanOp.OR);
            expected = Shapes.joinUnoptimized(expected, Shapes.create(pose), BooleanOp.OR).optimize();
            var actual = FurnitureShapes.union(List.of(fixed, pose));
            assertEquals(expected.toAabbs(), actual.toAabbs());
            assertNotSame(first, actual);
        }
        assertEquals(first.toAabbs(), FurnitureShapes.union(List.of(fixed, moving)).toAabbs());
    }
}
