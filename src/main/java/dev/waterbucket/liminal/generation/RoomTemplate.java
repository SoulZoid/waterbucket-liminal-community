package dev.waterbucket.liminal.generation;

import java.util.List;
import java.util.random.RandomGenerator;

/** Dimensions include the enclosing shell. The axial passages stay clear. */
public enum RoomTemplate {
    RECEPTION(15, 11, 4),
    OPEN_OFFICE(19, 15, 4),
    RECORDS(11, 15, 4),
    CONFERENCE(17, 11, 4),
    HOTEL_LOBBY(19, 17, 6),
    GUEST_LOUNGE(13, 11, 4),
    GUEST_ROOM(13, 11, 4),
    LAUNDRY(11, 13, 4),
    SERVICE_HALL(9, 17, 4),
    INTERCHANGE(13, 13, 6),
    ARRIVAL(13, 13, 4),
    DEPARTURE(15, 13, 4),
    PRIVATE_OFFICES(15, 15, 4),
    BREAK_ROOM(15, 13, 4),
    SECURITY(13, 13, 4),
    ELECTRICAL(15, 13, 4),
    SERVER_ROOM(15, 17, 4),
    ELEVATOR_LOBBY(19, 17, 5),
    EXECUTIVE_OFFICE(19, 19, 4),
    STORAGE(9, 9, 4),
    RESTROOM(13, 13, 4),
    PRINT_ROOM(13, 13, 4);

    private static final List<RoomTemplate> OFFICES = List.of(RECEPTION, OPEN_OFFICE, RECORDS, CONFERENCE, SERVICE_HALL);
    private static final List<RoomTemplate> HOTELS = List.of(HOTEL_LOBBY, GUEST_LOUNGE, GUEST_ROOM, LAUNDRY, SERVICE_HALL);
    public final int width;
    public final int length;
    public final int height;

    RoomTemplate(int width, int length, int height) {
        this.width = width;
        this.length = length;
        this.height = height;
    }

    public static RoomTemplate choose(Theme theme, int degree, RandomGenerator random) {
        if (degree >= 3 && random.nextBoolean()) {
            return INTERCHANGE;
        }
        List<RoomTemplate> options = theme == Theme.OFFICE ? OFFICES : HOTELS;
        return options.get(random.nextInt(options.size()));
    }
}
