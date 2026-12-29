package dev.waterbucket.liminal.client.equipment;

import dev.waterbucket.liminal.client.ui.FieldStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;

final class FieldButton extends Button {
    FieldButton(String label, int x, int y, int width, Runnable action) {
        super(x, y, width, 18, FieldStyle.text(label), button -> action.run(), DEFAULT_NARRATION);
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float tick) {
        int x = getX(), y = getY();
        boolean focus = isHoveredOrFocused();
        graphics.fill(x, y, x + getWidth(), y + getHeight(), focus ? 0xff41483b : 0xff272e29);
        graphics.fill(x, y, x + 1, y + getHeight(), focus ? 0xffe0cda0 : 0xff777d66);
        graphics.drawCenteredString(Minecraft.getInstance().font, getMessage(),
                x + getWidth() / 2, y + 5, focus ? 0xfff6ead0 : active ? FieldStyle.INK : 0xff848879);
    }
}
