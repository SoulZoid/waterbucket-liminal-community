package dev.waterbucket.liminal.server;

import dev.waterbucket.liminal.generation.RoomTemplate;
import java.util.Map;

/** One eligible physical source per sound. The scheduler samples only on an occupied region's clock. */
enum OfficeEvent {
    RING(RoomTemplate.EXECUTIVE_OFFICE, "office_ring", .84f),
    FEED(RoomTemplate.PRINT_ROOM, "paper_feed", .91f),
    FOOTFALLS(RoomTemplate.CONFERENCE, "upper_floor", .90f),
    COMPRESSOR(RoomTemplate.SERVER_ROOM, "compressor", .94f),
    TYPING(RoomTemplate.OPEN_OFFICE, "key_return", .72f),
    BOOT(RoomTemplate.RECEPTION, "terminal_chime", .68f),
    HISS(RoomTemplate.STORAGE, "pressure_loss", .82f),
    VENT(RoomTemplate.BREAK_ROOM, "duct_knock", .83f),
    RELAY(RoomTemplate.ELEVATOR_LOBBY, "relay_click", 1.05f),
    FAN(RoomTemplate.ELECTRICAL, "air_handler", .74f);

    final RoomTemplate room;
    final String sound;
    final float volume;

    OfficeEvent(RoomTemplate room, String sound, float volume) {
        this.room = room;
        this.sound = sound;
        this.volume = volume;
    }

    boolean eligible(Map<String,String> signals, boolean breaker) {
        if (!live(signals, "main_power")) return false;
        return switch (this) {
            case RING -> live(signals, "manifest") && !live(signals, "endorse");
            case FEED -> !live(signals, "manifest");
            case COMPRESSOR -> live(signals, "prime") && !live(signals, "service");
            case HISS -> !live(signals, "isolate");
            case RELAY -> breaker && !live(signals, "freight_feed") && !live(signals, "priority")
                    && !live(signals, "service");
            default -> true;
        };
    }

    private static boolean live(Map<String,String> signals, String key) {
        return "online".equals(signals.get(key));
    }
}
