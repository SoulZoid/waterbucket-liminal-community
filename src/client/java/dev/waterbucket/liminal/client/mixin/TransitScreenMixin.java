package dev.waterbucket.liminal.client.mixin;

import dev.waterbucket.liminal.client.rendering.Atmosphere;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import dev.waterbucket.liminal.client.ui.FieldStyle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ReceivingLevelScreen.class)
abstract class TransitScreenMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void liminal$quietTransit(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo callback) {
        if (!Atmosphere.settings().transitions() || !Atmosphere.inComplex()) return;
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), 0xff0a0b0b);
        graphics.drawCenteredString(Minecraft.getInstance().font, FieldStyle.text("Transit"), graphics.guiWidth() / 2,
                graphics.guiHeight() / 2, 0xffb7aa8a);
        callback.cancel();
    }
}
