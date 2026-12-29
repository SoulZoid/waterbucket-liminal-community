package dev.waterbucket.liminal.audio;

import dev.waterbucket.liminal.generation.FloorPlan;
import dev.waterbucket.liminal.generation.NativeRoom;
import dev.waterbucket.liminal.generation.Theme;

/** Approximate decay and first reflection from the room's dimensions and absorption. */
public record RoomAcoustics(String family, float decaySeconds, float reflection, int reflectionDelayMs) {
    public static RoomAcoustics forRoom(FloorPlan plan, FloorPlan.Room room) {
        var geometry = NativeRoom.from(plan, room);
        boolean hotel = geometry.family() == NativeRoom.Family.OFFICE && plan.theme() == Theme.HOTEL;
        double absorption = switch (geometry.family()) {
            case POOL -> .065;
            case STAIR -> .10;
            case TUNNEL -> .13;
            case OFFICE -> switch (room.template()) {
                case OPEN_OFFICE, PRIVATE_OFFICES, RECORDS, GUEST_LOUNGE, GUEST_ROOM -> .48;
                case ELECTRICAL, LAUNDRY, SERVICE_HALL, SERVER_ROOM -> .25;
                default -> hotel ? .41 : .36;
            };
        };
        double w = geometry.width(), h = geometry.height(), l = geometry.length();
        double area = 2 * (w * h + h * l + w * l);
        float decay = (float) Math.clamp(.161 * w * h * l / (area * absorption), .16, 4);
        int delay = (int) Math.clamp(2 * Math.max(h, Math.min(w, l) * .6) / 343 * 1000, 25, 135);
        return new RoomAcoustics(hotel ? "HOTEL" : geometry.family().name(), decay,
                (float) Math.clamp((1 - absorption) * decay / 4, .045, .48), delay);
    }
}
