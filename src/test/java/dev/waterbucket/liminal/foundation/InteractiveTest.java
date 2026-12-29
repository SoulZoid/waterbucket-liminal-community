package dev.waterbucket.liminal.foundation;

import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InteractiveTest {
    private static Interactive.Part part(String kind, int axis, double travel) {
        return new Interactive.Part("leaf","model",kind,axis,new double[]{0,0,0},
                new double[]{.2,.1,0},travel,10,Map.of(),Map.of("port",new double[]{.25,.1,0}),
                "leaf","smooth",2.5,"silent",false,false);
    }

    @Test
    void portFollowsTravelWithoutDoubleOffset() {
        var leaf = part("slide",2,.38);
        var middle = leaf.pose(5).anchor("port");
        assertEquals(.25,middle.x,1e-9);
        assertEquals(.1,middle.y,1e-9);
        assertEquals(.19,middle.z,1e-9);
        assertEquals(.38,leaf.pose(99).anchor("port").z,1e-9);
        assertEquals(0,leaf.pose(-1).anchor("port").z,1e-9);
    }

    @Test
    void rotatingGeometrySweepsPastBothEndpointsInBothDirections() {
        var leaf = part("turn",1,-180);
        double[] box = {0,0,0,.8,.5,.04};
        var forward = Interactive.sweep(leaf,box,0,10);
        var reverse = Interactive.sweep(leaf,box,10,0);
        assertEquals(Math.hypot(1,.04),forward.maxZ,1e-9);
        assertEquals(forward.maxZ,reverse.maxZ,1e-9);
        assertEquals(.1,forward.minY,1e-9);
        assertEquals(.6,forward.maxY,1e-9);
        assertEquals(.25,leaf.pose(5).anchor("port").z,1e-9);
    }

    @Test
    void allAxesContainIntermediatePoses() {
        double[] box = {0,0,0,.4,.3,.15};
        for (int axis=0;axis<3;axis++) for (double angle : new double[]{-108,95,270}) {
            var leaf = part("turn",axis,angle);
            var sweep = Interactive.sweep(leaf,box,1,9).inflate(1e-8);
            for (int step=1;step<=9;step++) {
                var at = leaf.pose(step).bounds(box);
                assertTrue(sweep.contains(at.minX,at.minY,at.minZ));
                assertTrue(sweep.contains(at.maxX,at.maxY,at.maxZ));
            }
        }
    }
}
