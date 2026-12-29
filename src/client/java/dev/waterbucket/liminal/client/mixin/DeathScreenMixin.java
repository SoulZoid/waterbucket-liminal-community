package dev.waterbucket.liminal.client.mixin;

import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.client.ui.FieldStyle;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DeathScreen.class)
abstract class DeathScreenMixin {
    @Shadow @Final private List<Button> exitButtons;

    @Inject(method = "init", at = @At("TAIL"))
    private void liminal$nameActions(CallbackInfo callback) {
        if (!Atmosphere.inComplex()) return;
        for (int index = 0; index < exitButtons.size(); index++) {
            exitButtons.get(index).setMessage(FieldStyle.text(index == 0 ? "Observe" : "Leave session"));
        }
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void liminal$presentDeath(GuiGraphics graphics, int mouseX, int mouseY, float tick, CallbackInfo callback) {
        if (!Atmosphere.inComplex()) return;
        int center = graphics.guiWidth() / 2;
        int titleY = Math.max(16, graphics.guiHeight() / 4 - 6);
        var font = Minecraft.getInstance().font;
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), 0xec0b0d0c);
        graphics.drawCenteredString(font, FieldStyle.text("Expedition ended"), center, titleY, FieldStyle.INK);
        graphics.drawCenteredString(font, FieldStyle.text("You can stay with the party as an observer."),
                center, titleY + 17, FieldStyle.MUTED);
        for (Button button : exitButtons) {
            int x = button.getX(), y = button.getY();
            boolean highlighted = button.active && (button.isMouseOver(mouseX, mouseY) || button.isFocused());
            graphics.fill(x, y, x + button.getWidth(), y + button.getHeight(),
                    highlighted ? 0xff3a4135 : FieldStyle.PANEL);
            graphics.renderOutline(x, y, button.getWidth(), button.getHeight(), FieldStyle.BORDER);
            graphics.drawCenteredString(font, button.getMessage(),
                    x + button.getWidth() / 2, y + (button.getHeight() - 9) / 2,
                    button.active ? FieldStyle.INK : FieldStyle.MUTED);
        }
        callback.cancel();
    }
}
