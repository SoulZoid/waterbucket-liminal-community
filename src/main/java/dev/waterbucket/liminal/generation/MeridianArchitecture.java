package dev.waterbucket.liminal.generation;

import java.util.ArrayList;
import java.util.List;

/** Fixture rows and architectural model mounts in floor-local coordinates. */
public final class MeridianArchitecture {
    public static final String FIXTURE = "f120_recessed_fixture";
    public static final String OPEN_DOOR = "meridian_d_solid_open";
    public static final String SOLID_DOOR = "meridian_d_solid";
    public static final String VISION_DOOR = "meridian_d_vision";
    public static final String SMALL_WINDOW = "meridian_w150_supervisor";
    public static final String LARGE_WINDOW = "meridian_w270_observation";
    public static final List<String> ASSETS = List.of(FIXTURE, OPEN_DOOR, SOLID_DOOR, VISION_DOOR, SMALL_WINDOW, LARGE_WINDOW);

    public enum Mounting { CEILING, CENTER, OPEN_DOOR }
    public record Mount(String asset, double x, double y, double z, int turn, Mounting mounting) {}
    record Lamp(int x, int ceiling, int z, int turn) {}
    record Window(int left, int width, int z, String asset) {}

    private MeridianArchitecture() {}

    static List<Lamp> lamps(FloorPlan floor) {
        var lamps = new ArrayList<Lamp>();
        for (var room : floor.rooms()) {
            if (floor.architecture().refinedVisuals() && room.template() == RoomTemplate.SERVER_ROOM) {
                if (floor.architecture().layered()) {
                    // The 1.19 m troffer spans three X cells. Keep both it and its light in the two-cell gap.
                    for (int dz : new int[]{-2, 1}) lamps.add(new Lamp(room.x(), room.height(), room.z()+dz, 0));
                    continue;
                }
                // Crosswise troffers light the two service aisles between the cable ladders.
                for (int dz : new int[]{-2, 2}) for (int dx : new int[]{-3, 3})
                    lamps.add(new Lamp(room.x() + dx, room.height(), room.z() + dz, 1));
                continue;
            }
            if (floor.architecture().refinedVisuals() && room.template() == RoomTemplate.ELECTRICAL) {
                if (floor.architecture().switchgear()) {
                    for (int dz : new int[]{-3, 2}) lamps.add(new Lamp(room.x(), room.height(), room.z()+dz, 0));
                    continue;
                }
                for (int dz : new int[]{-3, 0, 3})
                    lamps.add(new Lamp(room.x(), room.height(), room.z() + dz, 1));
                continue;
            }
            if (floor.architecture().maintenance() && room.template() == RoomTemplate.STORAGE) {
                for (int dz : new int[]{-4, 1}) lamps.add(new Lamp(room.x(), room.height(), room.z()+dz, 0));
                continue;
            }
            if (floor.architecture().conference() && room.template() == RoomTemplate.CONFERENCE) {
                for (int dx : new int[]{-3, 3}) for (int dz : new int[]{-3, 1})
                    lamps.add(new Lamp(room.x()+dx, room.height(), room.z()+dz, 0));
                continue;
            }
            int columns = Math.max(1, (room.width() - 3) / 6);
            int rows = Math.max(1, (room.length() - 3) / 6);
            for (int row = 0; row < rows; row++) {
                int z = room.z() + 6 * row - 3 * (rows - 1);
                // Keep the existing freight cabin's lower roof clear.
                if ((room.id() == floor.entry() || room.id() == floor.exit()) && z > room.z()) continue;
                for (int col = 0; col < columns; col++) {
                    int x = room.x() + 6 * col - 3 * (columns - 1);
                    lamps.add(new Lamp(x, room.height(), z, 0));
                }
            }
        }
        var halls = floor.architecture().halls();
        for (int i = 0; i < halls.size(); i++) {
            var hall = halls.get(i);
            if (i < 2) {
                int z = (hall.north() + hall.south()) / 2;
                for (int x = hall.left() + 5; x <= hall.right() - 4; x += 6) {
                    lamps.add(new Lamp(x, 4, z, 0));
                }
            } else {
                int x = (hall.left() + hall.right()) / 2;
                for (int z = hall.north() + 4; z <= hall.south() - 3; z += 6) {
                    lamps.add(new Lamp(x, 4, z, 1));
                }
            }
        }
        return lamps;
    }

    static boolean hasDoor(FloorPlan floor, OfficeArchitecture.Port port) {
        return switch (floor.rooms().get(port.room()).template()) {
            case PRIVATE_OFFICES, EXECUTIVE_OFFICE, PRINT_ROOM, STORAGE, RESTROOM, ELECTRICAL, SERVER_ROOM, BREAK_ROOM -> true;
            case OPEN_OFFICE -> floor.architecture().fitted();
            default -> false;
        };
    }

    static List<Window> windows(FloorPlan floor) {
        var windows = new ArrayList<Window>();
        for (var room : floor.rooms()) {
            if (room.template() != RoomTemplate.CONFERENCE && room.template() != RoomTemplate.PRIVATE_OFFICES
                    && room.template() != RoomTemplate.OPEN_OFFICE) continue;
            var port = floor.architecture().primary(room.id());
            int width = room.template() == RoomTemplate.PRIVATE_OFFICES ? 2 : 3;
            int left = port.x() - width - 2;
            if (floor.architecture().benchmarkFitOut() && room.template() == RoomTemplate.PRIVATE_OFFICES) {
                left = port.x() < room.x() ? room.x() + 1 : room.x() - 2;
            } else if (left < room.left() + 2) {
                left = port.x() + 4;
            }
            if (left + width <= room.right() - 1) {
                windows.add(new Window(left, width, port.z(), width == 2 ? SMALL_WINDOW : LARGE_WINDOW));
            }
        }
        return windows;
    }

    public static List<Mount> mounts(FloorPlan floor) {
        if (floor.architecture() == null || !floor.architecture().meridian()) return List.of();
        var mounts = new ArrayList<Mount>();
        for (var lamp : lamps(floor)) {
            mounts.add(new Mount(FIXTURE, lamp.x() + .5, lamp.ceiling(), lamp.z() + .5, lamp.turn(), Mounting.CEILING));
        }
        for (var window : windows(floor)) {
            mounts.add(new Mount(window.asset(), window.left() + window.width() / 2.0, 2,
                    window.z() + .5, 0, Mounting.CENTER));
        }
        for (var port : floor.architecture().ports()) {
            if (!hasDoor(floor, port)) continue;
            mounts.add(new Mount(OPEN_DOOR, port.x() + 1, 1, port.z() + .5,
                    port.outward() == Facing.NORTH ? 0 : 2, Mounting.OPEN_DOOR));
        }
        var halls = floor.architecture().halls();
        for (int i = 4; i < halls.size(); i++) {
            var hall = halls.get(i);
            int x = (hall.left() + hall.right()) / 2;
            mounts.add(new Mount(i == 4 ? SOLID_DOOR : VISION_DOOR,
                    x + .5, 1, hall.south() + .83, 0, Mounting.CENTER));
        }
        return List.copyOf(mounts);
    }
}
