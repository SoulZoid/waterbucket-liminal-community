package dev.waterbucket.liminal.survival;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Server-owned selection for the expedition's field kit, independent of the vanilla hotbar. */
public enum EquipmentSlot {
    FLASHLIGHT, CAMERA, DRESSING;

    private static AttachmentType<Integer> selection;

    public static void register() {
        selection = AttachmentRegistry.createPersistent(ResourceLocation.fromNamespaceAndPath(
                "waterbucket_liminal", "equipment_slot"), Codec.intRange(0, values().length - 1));
    }

    public static EquipmentSlot selected(ServerPlayer player) {
        return values()[player.getAttachedOrElse(selection, 0)];
    }

    public void equip(ServerPlayer player) {
        player.setAttached(selection, ordinal());
    }

    public EquipmentSlot step(int direction) {
        return values()[Math.floorMod(ordinal() + Integer.signum(direction), values().length)];
    }
    public EquipmentSlot step(int direction, boolean dressingAvailable) {
        EquipmentSlot next = step(direction);
        return next == DRESSING && !dressingAvailable ? next.step(direction) : next;
    }
}
