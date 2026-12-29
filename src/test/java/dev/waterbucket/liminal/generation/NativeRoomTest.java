package dev.waterbucket.liminal.generation;

import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.corruption.Corruption;
import java.util.EnumSet;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NativeRoomTest {
    @Test
    void collisionProfilesCloselyMatchTheNativeSurface() {
        for (int segment = 0; segment < ArchitecturalProfiles.CURVE_BLOCKS; segment++) {
            var boxes = ArchitecturalProfiles.collisionBoxes(ArchitecturalProfiles.curveBlock(segment, false));
            for (var box : boxes) {
                double collision = box[3] / 16;
                double a = ArchitecturalProfiles.curve(segment + box[2] / 16);
                double b = ArchitecturalProfiles.curve(segment + box[5] / 16);
                assertTrue(Math.abs(collision - a) < .016 && Math.abs(collision - b) < .016);
            }
        }
        for (int segment = 0; segment < ArchitecturalProfiles.RAMP_BLOCKS / 2; segment++) {
            var boxes = ArchitecturalProfiles.collisionBoxes(ArchitecturalProfiles.rampBlock(segment));
            for (var box : boxes) {
                double collision = box[4] / 16;
                double a = ArchitecturalProfiles.ramp(segment + box[2] / 16);
                double b = ArchitecturalProfiles.ramp(segment + box[5] / 16);
                assertTrue(Math.abs(collision - a) <= .008 && Math.abs(collision - b) <= .008);
            }
        }
    }

    @Test
    void seededFloorsHaveFourProgramsAndWatertightWalkableShells() {
        var architect = new Architect(Corruption.DEFAULT, AnomalyPolicy.DEFAULT);
        for (int seed = 0; seed < 32; seed++) {
            int depth = seed * 7;
            var plan = architect.generate(seed, depth, null, null);
            assertEquals(plan, architect.generate(seed, depth, null, null));
            var rooms = plan.rooms().stream().map(room -> NativeRoom.from(plan, room)).toList();
            var paths = PassageGeometry.footprint(rooms, plan.passages());
            for (var passage : plan.passages()) {
                var a = rooms.get(passage.a());
                var b = rooms.get(passage.b());
                if (passage.b() - passage.a() == 1) {
                    assertTrue(paths[a.eastWall()][a.centerZ()] && paths[b.westWall()][b.centerZ()]);
                } else {
                    assertTrue(paths[a.centerX()][a.southWall()] && paths[b.centerX()][b.northWall()]);
                }
            }
            var blueprint = Blueprint.of(plan);
            var families = EnumSet.noneOf(NativeRoom.Family.class);
            for (var room : plan.rooms()) {
                var spec = NativeRoom.from(plan, room);
                families.add(spec.family());
                assertTrue(spec.contains(room.x() + .5, room.z() + .5));
                assertTrue(blueprint.get(room.x(), 1, room.z()).clearLane());
                if (spec.family() != NativeRoom.Family.POOL) continue;
                assertTrue(spec.bayWidth() >= 3);
                assertTrue(spec.bayLength() >= 3);
                for (int x = 0; x <= spec.bayWidth(); x++) for (int z = 0; z <= spec.bayLength(); z++) {
                    boolean edge = x == 0 || x == spec.bayWidth() || z == 0 || z == spec.bayLength();
                    for (int y = 1; y <= spec.waterLayers(); y++) {
                        assertEquals(edge ? Surface.CERAMIC_FLOOR : Surface.WATER,
                                blueprint.get(spec.x() + x, y, spec.z() + z));
                    }
                    assertFalse(blueprint.get(spec.x() + x, 0, spec.z() + z).clearLane());
                }
            }
            assertEquals(EnumSet.allOf(NativeRoom.Family.class), families);
        }
    }
}
