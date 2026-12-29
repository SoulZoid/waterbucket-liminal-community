package dev.waterbucket.liminal.audio;

import java.util.ArrayDeque;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/** A bounded record of server-produced stimuli, independent of playback and audio settings. */
public final class NoiseHistory {
    public enum Category { FOOTSTEP, SPRINT, LANDING, DOOR, ITEM, MACHINERY, WATER, DISTRACTION, VOICE }
    public record Event(UUID expedition, UUID sourceEntity, Vec3 origin, Category category, float intensity,
                        long tick, int duration, RoomAcoustics sourceRoom) {}
    private static final int CAPACITY = 160;
    private final UUID expedition;
    private final ArrayDeque<Event> events = new ArrayDeque<>();

    public NoiseHistory(UUID expedition) {
        this.expedition = expedition;
    }

    public void add(Event event) {
        if (!expedition.equals(event.expedition())) throw new IllegalArgumentException("Wrong expedition");
        if (events.size() == CAPACITY) events.removeFirst();
        events.addLast(event);
    }

    public void expire(long tick) {
        events.removeIf(event -> tick - event.tick() >= event.duration());
    }

    public List<Event> active(long tick) {
        expire(tick);
        return List.copyOf(events);
    }
}
