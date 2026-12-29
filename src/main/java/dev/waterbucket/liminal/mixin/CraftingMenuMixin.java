package dev.waterbucket.liminal.mixin;

import dev.waterbucket.liminal.dimension.ComplexDimension;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CraftingMenu.class)
abstract class CraftingMenuMixin {
    @Inject(method = "slotChangedCraftingGrid", at = @At("HEAD"), cancellable = true)
    private static void liminal$disableCrafting(AbstractContainerMenu menu, ServerLevel level,
                                               Player player, CraftingContainer grid, ResultContainer result,
                                               RecipeHolder<CraftingRecipe> previous, CallbackInfo callback) {
        if (level.dimension().equals(ComplexDimension.KEY)) {
            result.setItem(0, ItemStack.EMPTY);
            callback.cancel();
        }
    }
}
