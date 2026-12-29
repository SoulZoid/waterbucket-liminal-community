package dev.waterbucket.liminal.mixin;

import dev.waterbucket.liminal.dimension.ComplexDimension;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ExpeditionInventoryMixin {
    @Shadow public ServerPlayer player;

    @Inject(method = {"handleContainerClick", "handleContainerButtonClick", "handleContainerSlotStateChanged",
            "handlePlaceRecipe", "handleSetCreativeModeSlot", "handleSetCarriedItem",
            "handlePickItemFromBlock", "handlePickItemFromEntity"}, at = @At("HEAD"), cancellable = true)
    private void liminal$blockVanillaInventory(CallbackInfo callback) {
        if (liminal$restricted()) callback.cancel();
    }

    @Inject(method = "handlePlayerAction", at = @At("HEAD"), cancellable = true)
    private void liminal$blockVanillaItemMovement(ServerboundPlayerActionPacket packet, CallbackInfo callback) {
        switch (packet.getAction()) {
            case DROP_ITEM, DROP_ALL_ITEMS, SWAP_ITEM_WITH_OFFHAND -> {
                if (liminal$restricted()) callback.cancel();
            }
            default -> {}
        }
    }

    @Unique
    private boolean liminal$restricted() {
        // Unhandled calls fall through to vanilla's thread handoff and are checked again on the server thread.
        return player.serverLevel().getServer().isSameThread() && !player.isCreative()
                && player.serverLevel().dimension().equals(ComplexDimension.KEY);
    }
}
