package dev.waterbucket.liminal.client.equipment;

import java.util.UUID;

/** Read a private copy of the owner's last authoritative equipment view. */
public record PhysicalTestInspection(long revision, UUID[] ids) {
    public static PhysicalTestInspection read(int entityId) {
        var view = PhysicalClient.view(entityId);
        return new PhysicalTestInspection(view.revision(), view.ids().clone());
    }
}
