package dev.waterbucket.liminal.client.equipment;

import dev.waterbucket.liminal.client.capture.FrameCapture;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.client.ui.FieldStyle;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.sounds.SoundEvents;

public final class Camcorder {
    private static final float LENS_MAGNIFICATION = 1.16f;
    private static final float LENS_ALIGNMENT = .84f;
    private static final int FRAME_LIMIT = 24;
    private static final long FRAME_INTERVAL = 500_000_000L;
    private static boolean raised;
    private static boolean recording;
    private static boolean pending;
    private static int frames;
    private static long nextFrame;
    private static long raisedAt;
    private static float liftFrom;
    private static String notice = "";

    private Camcorder() {}

    private static boolean canOperate(Minecraft client) {
        var status = Atmosphere.status();
        return FieldEquipment.active(client) && !status.dead() && status.depth() >= 0
                && status.selectedSlot() == 1 && status.cameraCharge() > 0;
    }

    private static void changeView(Minecraft client, boolean next) {
        liftFrom = lift(client);
        raised = next;
        raisedAt = System.nanoTime();
        if (!raised) {
            if (recording) {
                recording = false;
                notice = frames + " frames saved";
            }
        }
        client.player.playSound(SoundEvents.LEVER_CLICK, .27f, raised ? 1.4f : 1.1f);
    }

    static void toggleRecording(Minecraft client) {
        if (!viewfinder(client) || pending && !recording) return;
        recording = !recording;
        if (recording) {
            frames = 0;
            nextFrame = 0;
            notice = "";
            pending = true;
            Path directory = directory(client);
            Util.ioPool().execute(() -> {
                try {
                    for (int index = 1; index <= FRAME_LIMIT; index++) {
                        Files.deleteIfExists(directory.resolve(filename(index)));
                    }
                    client.execute(() -> pending = false);
                } catch (IOException failure) {
                    client.execute(() -> {
                        pending = false;
                        recording = false;
                        notice = "Cannot prepare local clip";
                    });
                }
            });
        } else {
            notice = frames + " frames saved";
        }
    }

    static void reset() {
        raised = false;
        raisedAt = 0;
        recording = false;
    }

    static void tick(Minecraft client) {
        if (!canOperate(client) || Atmosphere.status().liftArrival()) {
            reset();
        } else if (raised != Atmosphere.status().cameraRaised()) {
            changeView(client, Atmosphere.status().cameraRaised());
        }
        if (recording && !viewfinder(client)) {
            recording = false;
            notice = frames + " frames saved";
        }
        long now = System.nanoTime();
        if (!recording || !throughLens(client) || pending || now < nextFrame) return;
        if (frames >= FRAME_LIMIT) {
            recording = false;
            notice = "Clip saved";
            return;
        }
        int sourceWidth = client.getMainRenderTarget().width;
        int sourceHeight = client.getMainRenderTarget().height;
        if ((long) sourceWidth * sourceHeight > 8_400_000) {
            recording = false;
            notice = "Reduce render resolution to capture";
            return;
        }
        pending = true;
        nextFrame = now + FRAME_INTERVAL;
        FrameCapture.camcorderFrame(directory(client), filename(frames + 1),
                path -> {
                    pending = false;
                    frames++;
                }, failure -> {
                    pending = false;
                    recording = false;
                    notice = "Capture failed";
                });
    }

    private static Path directory(Minecraft client) {
        return client.gameDirectory.toPath().resolve("camcorder").resolve("latest");
    }

    private static String filename(int index) {
        return String.format(Locale.ROOT, "%03d.png", index);
    }

    public static boolean viewfinder(Minecraft client) {
        return raised && canOperate(client) && client.screen == null && client.options.getCameraType().isFirstPerson();
    }

    public static float lift(Minecraft client) {
        if (!canOperate(client) || raisedAt == 0) return 0;
        float fraction = Math.clamp((System.nanoTime() - raisedAt) / 220_000_000f, 0, 1);
        return net.minecraft.util.Mth.lerp(dev.waterbucket.liminal.survival.EquipmentMotion.ease(fraction),
                liftFrom, raised ? 1 : 0);
    }

    public static boolean throughLens(Minecraft client) {
        return viewfinder(client) && hidesHands(client);
    }

    public static boolean hidesHands(Minecraft client) {
        return lift(client) >= LENS_ALIGNMENT;
    }

    public static float lensZoom(Minecraft client) {
        if (client.screen != null || !client.options.getCameraType().isFirstPerson()) return 1;
        return 1 + lift(client) * (LENS_MAGNIFICATION - 1);
    }

    public static void draw(GuiGraphics graphics, Minecraft client) {
        if (!throughLens(client)) return;
        int x = graphics.guiWidth() / 2;
        int y = graphics.guiHeight() / 2;
        int left = x - Math.min(x - 16, 160);
        int right = graphics.guiWidth() - left;
        int top = y - Math.min(y - 16, 84);
        int bottom = graphics.guiHeight() - top;
        corner(graphics, left, top, 1, 1);
        corner(graphics, right, top, -1, 1);
        corner(graphics, left, bottom, 1, -1);
        corner(graphics, right, bottom, -1, -1);
        int seconds = frames / 2;
        var status = Atmosphere.status();
        var mode = status.cameraMode().label();
        graphics.drawString(client.font, FieldStyle.device(recording ? "● REC" : "STBY"),
                left + 12, top + 8, recording ? 0xffdc5d56 : FieldStyle.INK, true);
        graphics.drawString(client.font, FieldStyle.device(String.format(Locale.ROOT, "%02d:%02d   %s",
                seconds / 60, seconds % 60, mode)), left + 12, bottom - 17, FieldStyle.INK, true);
        var power = FieldStyle.device("BAT " + status.cameraCharge() + "%");
        graphics.drawString(client.font, power, right - 12 - client.font.width(power), top + 8, FieldStyle.INK, true);
        if (recording) {
            var remaining = FieldStyle.device(((FRAME_LIMIT - frames + 1) / 2) + "s left");
            graphics.drawString(client.font, remaining, right - 12 - client.font.width(remaining),
                    bottom - 17, FieldStyle.INK, true);
        } else if (!notice.isEmpty()) {
            graphics.drawCenteredString(client.font, FieldStyle.device(notice), x, bottom + 5, FieldStyle.MUTED);
        }
    }

    private static void corner(GuiGraphics graphics, int x, int y, int dx, int dy) {
        int xEnd = x + dx * 11;
        int yEnd = y + dy * 8;
        graphics.fill(Math.min(x, xEnd), y, Math.max(x, xEnd) + 1, y + 1, FieldStyle.MUTED);
        graphics.fill(x, Math.min(y, yEnd), x + 1, Math.max(y, yEnd) + 1, FieldStyle.MUTED);
    }
}
