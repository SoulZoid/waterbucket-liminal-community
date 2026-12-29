package dev.waterbucket.liminal.client.equipment;

import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.client.ui.FieldStyle;
import dev.waterbucket.liminal.survival.EquipmentModels;
import dev.waterbucket.liminal.survival.PhysicalKit;
import java.awt.Point;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

/** Carries a local preview until a destination is sent to the authoritative kit. */
public final class PhysicalScreen extends Screen {
    private static final int AMBER = 0xedc689;
    private static final int IVORY = 0xe5dfce;
    private static final int BOX = 20;
    private static final int SPACING = 24;
    private static final double DRAG_THRESHOLD = 4;
    private static final long TRANSFER_ACK_TIMEOUT_MS = 750;
    private static final float INTERACTIVE_ALPHA = .45f;
    private static final String[] PARTS = {"Right hand", "Left hand", "Left belt", "Right belt",
            "Shoulder", "Backpack", "Pocket 1", "Pocket 2", "Pocket 3", "Pocket 4"};
    private static final String[] ITEMS = {"Flashlight", "Camcorder", "Dressing", "Battery", "Backpack", "Radio"};
    private static final int[][] SIDES = {{PhysicalKit.BACK, PhysicalKit.RIGHT, PhysicalKit.RIGHT_BELT},
            {PhysicalKit.SHOULDER, PhysicalKit.LEFT, PhysicalKit.LEFT_BELT}};

    @FunctionalInterface
    public interface SelectEffect { void select(int slot, int type); }

    private static SelectEffect selectEffect = (slot, type) -> {};
    private static Runnable clearEffect = () -> {};

    private record Transfer(int source, long revision, long sent) {}

    private final int[] centersX = new int[PhysicalKit.SIZE];
    private final int[] centersY = new int[PhysicalKit.SIZE];
    private int selected = -1;
    private int selectedType;
    private UUID selectedId;
    private long selectedRevision;
    private boolean pressedSource;
    private boolean dragged;
    private double pressedX;
    private double pressedY;
    private int visibleCount;
    private UUID inspectedPack;
    private Transfer pendingTransfer;

    public PhysicalScreen() { super(FieldStyle.text("Carry")); }

    public static void setSelectionEffects(SelectEffect select, Runnable clear) {
        selectEffect = select;
        clearEffect = clear;
    }

    private int[] slots() {
        return minecraft.player == null ? null : PhysicalClient.slots(minecraft.player.getId());
    }

    private int count(int[] slots) {
        if (inspectedPack != null && !inspectedPack.equals(backpack(slots))) inspectedPack = null;
        return inspectedPack == null ? PhysicalKit.CARGO : PhysicalKit.SIZE;
    }

    private UUID backpack(int[] slots) {
        var view = PhysicalClient.view(minecraft.player.getId());
        return slots[PhysicalKit.BACK] == PhysicalKit.PACK && view != null && view.ids() != null
                ? view.ids()[PhysicalKit.BACK] : null;
    }

    @Override
    protected void init() {
        visibleCount = 0;
    }

    /** Coordinates of the last drawn control in the same scaled space as mouse events. */
    public Point slotCenter(int slot) {
        int[] slots = slots();
        if (slots == null || slot < 0 || slot >= Math.min(visibleCount, count(slots))
                || CarryProjection.alpha() < INTERACTIVE_ALPHA) return null;
        return new Point(centersX[slot], centersY[slot]);
    }

    private void layout(int slots) {
        int minY = 22;
        int maxY = Math.max(minY, height - (slots > PhysicalKit.CARGO ? 64 : 39));
        int spacing = Math.min(SPACING, (maxY - minY) / 2);
        for (int side = 0; side < SIDES.length; side++) {
            int[] group = SIDES[side];
            for (int row = 0; row < group.length; row++) {
                int slot = group[row];
                int defaultX = width / 2 + (side == 0 ? -1 : 1) * Math.min(62, width / 3);
                int defaultY = height / 2 + (row - 1) * SPACING;
                boolean projected = CarryProjection.has(slot);
                int anchorX = projected ? CarryProjection.x(slot, width) : defaultX;
                int anchorY = projected ? CarryProjection.y(slot, height) : defaultY;
                int outer = side == 0 ? 14 : width / 2 + 23;
                int inner = side == 0 ? width / 2 - 23 : width - 14;
                centersX[slot] = Math.clamp(anchorX + (side == 0 ? -20 : 20), outer, Math.max(outer, inner));
                centersY[slot] = Math.clamp(anchorY, minY, maxY);
            }
            space(group[0], group[1], group[2], spacing, minY, maxY);
        }
        for (int i = PhysicalKit.CARGO; i < PhysicalKit.SIZE; i++) {
            centersX[i] = width / 2 + (i - PhysicalKit.CARGO) * SPACING - 3 * SPACING / 2;
            centersY[i] = height - 43;
        }
    }

    private void space(int a, int b, int c, int distance, int minY, int maxY) {
        if (centersY[a] > centersY[b]) { int swap = a; a = b; b = swap; }
        if (centersY[b] > centersY[c]) { int swap = b; b = c; c = swap; }
        if (centersY[a] > centersY[b]) { int swap = a; a = b; b = swap; }
        centersY[b] = Math.clamp(centersY[b], minY + distance, maxY - distance);
        centersY[a] = Math.min(centersY[a], centersY[b] - distance);
        centersY[c] = Math.max(centersY[c], centersY[b] + distance);
    }

    private int hit(int[] slots, double x, double y) {
        if (CarryProjection.alpha() < INTERACTIVE_ALPHA) return -1;
        for (int i = 0; i < Math.min(visibleCount, count(slots)); i++) {
            if (Math.abs(x - centersX[i]) <= BOX / 2 && Math.abs(y - centersY[i]) <= BOX / 2) return i;
        }
        return -1;
    }

    private boolean dropHit(double x, double y) {
        return selected >= 0 && Math.abs(x - width / 2) <= 23 && y >= height - 27 && y <= height - 10;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float tick) {
        int[] slots = slots();
        if (!FieldEquipment.active(minecraft) || Atmosphere.status().dead()) {
            onClose();
            return;
        }
        float alpha = CarryProjection.alpha();
        if (slots == null || alpha <= 0) {
            visibleCount = 0;
            return;
        }
        if (selected >= 0 && !selectionValid(slots)) clearSelection();
        refreshTransfer();
        visibleCount = count(slots);
        layout(visibleCount);
        int hover = hit(slots, mouseX, mouseY);
        for (int slot = 0; slot < visibleCount; slot++) drawSlot(graphics, slots, slot, slot == hover, alpha);

        if (hover >= 0 || selected >= 0) {
            int detail = hover >= 0 ? hover : selected;
            String label = detail(slots, detail);
            graphics.drawCenteredString(font, FieldStyle.text(label), width / 2, 7, color(IVORY, alpha, 240));
        }
        if (selected >= 0) {
            int dropColor = dropHit(mouseX, mouseY) ? AMBER : IVORY;
            graphics.drawCenteredString(font, FieldStyle.text("Drop"), width / 2, height - 23, color(dropColor, alpha, 235));
            drawItem(graphics, selectedType, mouseX, mouseY, 1, 500);
        }
    }

    private String detail(int[] slots, int slot) {
        int type = slots[slot];
        if (type < 0) return PARTS[slot];
        String label = PARTS[slot] + " · " + ITEMS[type];
        if (type == PhysicalKit.FLASHLIGHT || type == PhysicalKit.CAMERA) {
            boolean first = true;
            for (int i = 0; i < slot; i++) if (slots[i] == type) first = false;
            if (first) {
                var status = Atmosphere.status();
                int seconds = type == PhysicalKit.FLASHLIGHT ? status.charge() : status.cameraCharge();
                int capacity = type == PhysicalKit.FLASHLIGHT ? 480 : 240;
                label += " · " + Math.clamp(Math.round(seconds * 100f / capacity), 0, 100) + "%";
            }
        }
        if (selected < 0 && slot == PhysicalKit.BACK && type == PhysicalKit.PACK) {
            label += inspectedPack != null ? " · Right click to close" : " · Right click to open";
        } else if (selected < 0 && type == PhysicalKit.CAMERA) {
            label += " · Right click for photographs";
        }
        return label;
    }

    private void drawSlot(GuiGraphics graphics, int[] slots, int slot, boolean hover, float alpha) {
        int x = centersX[slot];
        int y = centersY[slot];
        boolean compatible = selected >= 0 && PhysicalKit.canMove(slots, selected, slot);
        boolean blocked = selected >= 0 && !compatible && selected != slot;
        boolean highlighted = hover && !blocked;
        boolean hidden = slot == selected || pendingTransfer != null && pendingTransfer.source() == slot;
        int tint = highlighted || compatible ? AMBER : IVORY;
        int border = blocked ? 45
                : highlighted ? 215 : compatible ? 154 : slots[slot] < 0 || hidden ? 64 : 100;
        int half = BOX / 2;
        if (slot < PhysicalKit.CARGO && CarryProjection.has(slot)) {
            int anchorX = CarryProjection.x(slot, width);
            int anchorY = CarryProjection.y(slot, height);
            line(graphics, x + Integer.signum(anchorX - x) * half, y, anchorX, anchorY, color(tint, alpha, highlighted ? 94 : 52));
        }
        graphics.fill(x - half, y - half, x + half, y + half, color(0x171813, alpha, highlighted ? 85 : 34));
        graphics.renderOutline(x - half, y - half, BOX, BOX, color(tint, alpha, border));
        if (slots[slot] >= 0 && !hidden && alpha > .3f) {
            drawItem(graphics, slots[slot], x, y, .75f * Math.min(1, (alpha - .3f) / .5f), 400);
        }
    }

    private static void drawItem(GuiGraphics graphics, int type, int x, int y, float scale, int depth) {
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, depth);
        pose.scale(scale, scale, 1);
        graphics.renderItem(EquipmentModels.physical(type), -8, -8);
        pose.popPose();
    }

    private static int color(int rgb, float alpha, int opacity) {
        return Math.max(4, Math.round(alpha * opacity)) << 24 | rgb;
    }

    private static void line(GuiGraphics graphics, int x, int y, int endX, int endY, int color) {
        float direction = (float) Math.toDegrees(Math.atan2(endY - y, endX - x));
        int length = (int) Math.round(Math.hypot(endX - x, endY - y));
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 300);
        pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(direction));
        graphics.fill(0, 0, length, 1, color);
        pose.popPose();
    }

    private boolean selectionValid(int[] slots) {
        var view = PhysicalClient.view(minecraft.player.getId());
        return selected >= 0 && selected < count(slots) && view != null && view.ids() != null
                && view.revision() == selectedRevision && slots[selected] == selectedType
                && selectedId != null && selectedId.equals(view.ids()[selected]);
    }

    private void select(int[] slots, int slot, double x, double y) {
        var view = PhysicalClient.view(minecraft.player.getId());
        if (view == null || view.ids() == null || view.ids()[slot] == null) return;
        selected = slot;
        selectedType = slots[slot];
        selectedId = view.ids()[slot];
        selectedRevision = view.revision();
        pressedSource = true;
        pressedX = x;
        pressedY = y;
        dragged = false;
        selectEffect.select(slot, selectedType);
    }

    private void clearSelection() {
        if (selected >= 0) clearEffect.run();
        selected = -1;
        selectedId = null;
        pressedSource = false;
        dragged = false;
    }

    private void transfer(int destination) {
        int[] slots = slots();
        if (slots != null && selectionValid(slots)
                && (destination == -1 || PhysicalKit.canMove(slots, selected, destination))) {
            pendingTransfer = new Transfer(selected, selectedRevision, Util.getMillis());
            PhysicalClient.move(selected, destination);
        }
        clearSelection();
    }

    private void refreshTransfer() {
        if (pendingTransfer == null) return;
        int entity = minecraft.player.getId();
        var view = PhysicalClient.view(entity);
        if (view == null || view.revision() != pendingTransfer.revision()
                || !HandlingAnimation.active(entity) && Util.getMillis() - pendingTransfer.sent() >= TRANSFER_ACK_TIMEOUT_MS) {
            pendingTransfer = null;
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        int[] slots = slots();
        if (slots == null) return false;
        refreshTransfer();
        if (pendingTransfer != null || HandlingAnimation.active(minecraft.player.getId())) return true;
        int slot = hit(slots, x, y);
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            if (selected >= 0) clearSelection();
            else if (slot == PhysicalKit.BACK && slots[slot] == PhysicalKit.PACK) {
                inspectedPack = inspectedPack == null ? backpack(slots) : null;
            }
            else if (slot >= 0 && slots[slot] == PhysicalKit.CAMERA) minecraft.setScreen(new PhotoGallery(this));
            else return false;
            return true;
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        if (dropHit(x, y)) transfer(-1);
        else if (selected >= 0) {
            if (slot >= 0) transfer(slot);
            else clearSelection();
        } else if (slot >= 0 && slots[slot] >= 0) select(slots, slot, x, y);
        else return false;
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || !pressedSource) return false;
        dragged |= Math.hypot(x - pressedX, y - pressedY) >= DRAG_THRESHOLD;
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || !pressedSource) return false;
        pressedSource = false;
        if (!dragged && Math.hypot(x - pressedX, y - pressedY) < DRAG_THRESHOLD) return true;
        dragged = false;
        if (dropHit(x, y)) transfer(-1);
        else {
            int[] slots = slots();
            int destination = slots == null ? -1 : hit(slots, x, y);
            if (destination >= 0 && destination != selected) transfer(destination);
            else clearSelection();
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (minecraft.options.keyInventory.matches(key, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override public void removed() { clearSelection(); super.removed(); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float tick) {}
}
