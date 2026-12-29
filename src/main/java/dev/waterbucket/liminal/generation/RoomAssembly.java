package dev.waterbucket.liminal.generation;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Each composition uses the same seeded geometry for construction, fit-out and inspection. */
public interface RoomAssembly {
    enum Layer { ARCHITECTURE, MATERIALS, INFRASTRUCTURE, FURNISHING, HISTORY }
    Set<Layer> COMPLETE = Set.of(Layer.values());
    Set<Layer> SHELL = Set.of(Layer.ARCHITECTURE, Layer.MATERIALS, Layer.INFRASTRUCTURE);

    static RoomAssembly plan(FloorPlan floor, FloorPlan.Room room) {
        var architecture = floor.architecture();
        if (architecture == null) return null;
        return switch (room.template()) {
            case SERVER_ROOM -> architecture.layered() ? ServerSuite.plan(floor, room) : null;
            case ELECTRICAL -> architecture.switchgear() ? SwitchRoom.plan(floor, room) : null;
            case RESTROOM -> architecture.revision() >= OfficeArchitecture.WASHROOM_VERSION ? Washroom.plan(floor, room) : null;
            case CONFERENCE -> architecture.conference() ? MeetingRoom.plan(floor, room) : null;
            case PRINT_ROOM -> architecture.revision() >= OfficeArchitecture.PRINT_SERVICES_VERSION
                    ? new PrintServiceRoom(room) : null;
            case STORAGE -> architecture.maintenance() ? MaintenanceBay.plan(floor, room) : null;
            default -> null;
        };
    }

    void shell(Blueprint layout, Set<Layer> layers);
    void install(List<OfficeFixtures> fixtures, Set<Layer> layers);

    default List<OfficeFixtures> components(Set<Layer> layers) {
        var out = new ArrayList<OfficeFixtures>();
        install(out, layers);
        return List.copyOf(out);
    }
}
