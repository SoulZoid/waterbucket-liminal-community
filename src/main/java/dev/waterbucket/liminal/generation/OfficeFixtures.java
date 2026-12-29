package dev.waterbucket.liminal.generation;

import java.util.ArrayList;
import java.util.List;

/** Modular Meridian casework. Keep the axial walking lanes and all threshold cells free. */
public record OfficeFixtures(String model, int x, int y, int z, Facing face) {
    public static OfficeFixtures extension(FloorPlan.Room room) {
        return new OfficeFixtures("extension", room.x() - 2, 2, room.south() - 2, Facing.NORTH);
    }

    public static List<OfficeFixtures> layout(FloorPlan floor) {
        var fixtures = new ArrayList<OfficeFixtures>();
        for (var room : floor.rooms()) {
            int x = room.x(), z = room.z();
            var assembly = RoomAssembly.plan(floor, room);
            if (assembly != null) {
                assembly.install(fixtures, RoomAssembly.COMPLETE);
                continue;
            }
            switch (room.template()) {
                case EXECUTIVE_OFFICE -> {
                    var phone = extension(room);
                    for (int dx = -1; dx <= 1; dx++)
                        fixtures.add(new OfficeFixtures("counter", phone.x + dx, 1, phone.z, phone.face));
                    fixtures.add(phone);
                }
                case CONFERENCE -> MeetingRoom.plan(floor, room).install(fixtures, RoomAssembly.COMPLETE);
                case SERVER_ROOM -> {
                    for (int row : new int[]{-4, 0, 4}) {
                        // Face the entrance bank toward incoming technicians and pair the rear service aisle.
                        Facing front = row == 0 ? Facing.NORTH : Facing.SOUTH;
                        for (int dx : new int[]{-5, -4, -3, -2, 2, 3, 4, 5}) {
                            stack(fixtures, "rack", x + dx, z + row, front);
                            fixtures.add(new OfficeFixtures("network_tray", x + dx, 3, z + row,
                                    front));
                        }
                    }
                }
                case ELECTRICAL -> {
                    for (int dz = -4; dz <= 4; dz++) {
                        for (var facing : new Facing[]{Facing.EAST, Facing.WEST}) {
                            int bank = facing == Facing.EAST ? room.left() + 2 : room.right() - 2;
                            stack(fixtures, "distribution", bank, z + dz, facing);
                            fixtures.add(new OfficeFixtures("power_tray", bank, 3, z + dz, facing));
                        }
                    }
                }
                case RESTROOM -> Washroom.plan(floor, room).install(fixtures, RoomAssembly.COMPLETE);
                case BREAK_ROOM -> {
                    for (int dx = -4; dx < 0; dx++) {
                        fixtures.add(new OfficeFixtures("counter", x + dx, 1, room.north() + 2, Facing.SOUTH));
                    }
                    fixtures.add(new OfficeFixtures("microwave", x - 3, 2, room.north() + 2, Facing.SOUTH));
                    stack(fixtures, "basin", x, room.north() + 2, Facing.SOUTH);
                    for (int dx : new int[]{-4, 4}) {
                        fixtures.add(new OfficeFixtures("cafe_table", x + dx, 1, z, Facing.NORTH));
                        fixtures.add(new OfficeFixtures("cafe_chair", x + dx, 1, z - 1, Facing.SOUTH));
                        fixtures.add(new OfficeFixtures("cafe_chair", x + dx, 1, z + 1, Facing.NORTH));
                    }
                    fixtures.add(new OfficeFixtures("cooler", x - 5, 1, room.north() + 2, Facing.SOUTH));
                    fixtures.add(new OfficeFixtures("freezer", x - 5, 2, room.north() + 2, Facing.SOUTH));
                }
                default -> { }
            }
        }
        return List.copyOf(fixtures);
    }

    static void stack(List<OfficeFixtures> fixtures, String kind, int x, int z, Facing face) {
        fixtures.add(new OfficeFixtures(kind + "_base", x, 1, z, face));
        fixtures.add(new OfficeFixtures(kind + "_top", x, 2, z, face));
    }
}
