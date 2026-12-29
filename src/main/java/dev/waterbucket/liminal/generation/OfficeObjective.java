package dev.waterbucket.liminal.generation;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;

/** Physical endpoints and wayfinding for the emergency-power objective. */
public record OfficeObjective(int electrical, int lobby) {
    public enum Control { BREAKER, CALL, TRAVEL }
    public record Point(int x, int y, int z) {}

    public Point control(FloorPlan floor, Control control) {
        var room = floor.rooms().get(control == Control.BREAKER ? electrical : lobby);
        if (LiftLayout.installed(floor)) {
            var lift = LiftLayout.at(floor, lobby);
            if (control == Control.CALL) return lift.call();
            if (control == Control.TRAVEL) return lift.panel();
        }
        return switch (control) {
            case BREAKER -> new Point(room.x() + 2, 1, room.north() + 1);
            case CALL -> new Point(room.x() + 3, 1, room.z() + 2);
            case TRAVEL -> new Point(room.x() + 7, 1, room.z() + 5);
        };
    }

    public Point landingControl(FloorPlan floor, Control control) {
        if (control == Control.BREAKER || !LiftLayout.installed(floor)) return control(floor, control);
        var lift = LiftLayout.at(floor, LiftLayout.landing(floor));
        return control == Control.CALL ? lift.call() : lift.panel();
    }

    public static Point directory(FloorPlan.Room room) {
        return new Point(room.x() + 2, 1, room.z() - 2);
    }

    public List<Point> doors(FloorPlan floor) {
        return doors(floor, lobby);
    }

    public static List<Point> doors(FloorPlan floor, int room) {
        if (!LiftLayout.installed(floor)) return doors(floor.rooms().get(room));
        var lift = LiftLayout.at(floor, room);
        return List.of(new Point(lift.x(), 1, lift.z()), new Point(lift.x() + 1, 1, lift.z()),
                new Point(lift.x(), 2, lift.z()), new Point(lift.x() + 1, 2, lift.z()));
    }

    public static List<Point> doors(FloorPlan.Room room) {
        int x = room.x() + 4;
        int z = room.z() + 2;
        return List.of(new Point(x, 1, z), new Point(x + 1, 1, z),
                new Point(x, 2, z), new Point(x + 1, 2, z));
    }

    public boolean inCabin(FloorPlan floor, double x, double y, double z) {
        if (LiftLayout.installed(floor)) return LiftLayout.at(floor, lobby).contains(x, y, z);
        var room = floor.rooms().get(lobby);
        return x >= room.x() + 3.3 && x < room.x() + 7.7 && z >= room.z() + 3.3
                && z < room.z() + 6.7 && y >= 1 && y < 3;
    }

    public String direction(FloorPlan floor, int from, int to) {
        if (from == to) return "HERE";
        if (floor.architecture() != null) {
            return floor.architecture().primary(from).outward().name();
        }
        int[] predecessor = new int[floor.rooms().size()];
        Arrays.fill(predecessor, -1);
        predecessor[from] = from;
        var queue = new ArrayDeque<Integer>();
        queue.add(from);
        while (!queue.isEmpty() && predecessor[to] < 0) {
            int room = queue.removeFirst();
            for (var passage : floor.passages()) {
                if (!passage.connects(room)) continue;
                int next = passage.other(room);
                if (predecessor[next] >= 0) continue;
                predecessor[next] = room;
                queue.addLast(next);
            }
        }
        if (predecessor[to] < 0) throw new IllegalStateException("Disconnected office objective");
        int step = to;
        while (predecessor[step] != from) step = predecessor[step];
        return switch (step - from) {
            case -1 -> "WEST";
            case 1 -> "EAST";
            case -Architect.COLUMNS -> "NORTH";
            case Architect.COLUMNS -> "SOUTH";
            default -> throw new IllegalStateException("Nonadjacent office rooms");
        };
    }

    void build(Blueprint layout, FloorPlan floor) {
        boolean integrated = LiftLayout.installed(floor);
        if (integrated) {
            LiftLayout.at(floor, lobby).build(layout, floor.rooms().get(lobby));
            LiftLayout.at(floor, floor.entry()).build(layout, floor.rooms().get(floor.entry()));
        } else {
            cabin(layout, floor.rooms().get(lobby));
            cabin(layout, floor.rooms().get(floor.entry()));
        }
        for (var control : Control.values()) {
            var p = control(floor, control);
            Surface model = !integrated ? Surface.OFFICE_CONTROL : switch (control) {
                case BREAKER -> Surface.OFFICE_CONTROL;
                case CALL -> Surface.LIFT_CALL;
                case TRAVEL -> Surface.LIFT_PANEL;
            };
            layout.set(p.x(), p.y(), p.z(), model);
            var landing = landingControl(floor, control);
            if (!p.equals(landing)) layout.set(landing.x(), landing.y(), landing.z(), model);
        }
        // Retain historical voxels so the workshop can still retire older saved footprints.
        if (floor.architecture() == null || !floor.architecture().finishedOpenings()) {
            for (var area : floor.rooms()) {
                var p = directory(area);
                layout.set(p.x(), p.y(), p.z(), Surface.OFFICE_DIRECTORY);
            }
        }
    }

    private static void cabin(Blueprint layout, FloorPlan.Room room) {
        int x = room.x();
        int z = room.z();
        layout.fill(x + 2, 0, z + 2, x + 8, 0, z + 7, Surface.RUBBER);
        layout.fill(x + 2, 3, z + 2, x + 8, 3, z + 7, Surface.INDUSTRIAL_STEEL);
        layout.fill(x + 2, 1, z + 2, x + 2, 2, z + 7, Surface.INDUSTRIAL_STEEL);
        layout.fill(x + 8, 1, z + 2, x + 8, 2, z + 7, Surface.INDUSTRIAL_STEEL);
        layout.fill(x + 2, 1, z + 7, x + 8, 2, z + 7, Surface.INDUSTRIAL_STEEL);
        layout.fill(x + 2, 1, z + 2, x + 8, 2, z + 2, Surface.INDUSTRIAL_STEEL);
        layout.set(x + 5, 2, z + 6, Surface.EMERGENCY_LIGHT);
    }
}
