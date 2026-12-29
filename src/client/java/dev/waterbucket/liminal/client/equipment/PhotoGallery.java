package dev.waterbucket.liminal.client.equipment;

import com.mojang.blaze3d.platform.NativeImage;
import dev.waterbucket.liminal.client.ui.FieldStyle;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

final class PhotoGallery extends Screen {
    private final Screen parent;
    private final ResourceLocation texture = ResourceLocation.fromNamespaceAndPath(
            "waterbucket_liminal", "gallery/" + UUID.randomUUID());
    private List<Path> photos = List.of();
    private int selected;
    private int generation;
    private int imageWidth;
    private int imageHeight;
    private boolean zoom;
    private String notice = "Reading local captures…";

    PhotoGallery(Screen parent) {
        super(FieldStyle.text("Photographs"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int x = width / 2 - 150;
        addRenderableWidget(button("Previous", x, 58, () -> move(-1)));
        addRenderableWidget(button("Next", x + 62, 49, () -> move(1)));
        addRenderableWidget(button("Zoom", x + 115, 42, () -> zoom = !zoom));
        addRenderableWidget(button("Folder", x + 161, 47, this::openFolder));
        addRenderableWidget(button("Delete", x + 212, 44, this::confirmDelete));
        addRenderableWidget(button("Back", x + 260, 40, this::onClose));
        scan();
    }

    private FieldButton button(String label, int x, int w, Runnable click) {
        return new FieldButton(label, x, height - 26, w, click);
    }

    private void scan() {
        Minecraft client = minecraft;
        Path root = FieldEquipment.directory(client);
        int request = ++generation;
        Util.ioPool().execute(() -> {
            List<Path> paths = List.of();
            String error = null;
            if (Files.isDirectory(root)) {
                try (var files = Files.walk(root, 3)) {
                    paths = files.filter(path -> path.getFileName().toString().endsWith(".png"))
                            .filter(path -> Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS))
                            .sorted(Comparator.comparing((Path path) -> path.getFileName().toString()).reversed()).toList();
                } catch (IOException failure) {
                    error = "Could not read local photographs";
                }
            }
            List<Path> loaded = paths;
            String failure = error;
            client.execute(() -> {
                if (request != generation || client.screen != this) return;
                photos = loaded;
                selected = Math.clamp(selected, 0, Math.max(0, photos.size() - 1));
                if (photos.isEmpty()) {
                    clearTexture();
                    notice = failure == null ? "No photographs yet" : failure;
                } else {
                    load();
                }
            });
        });
    }

    private void move(int direction) {
        if (photos.size() < 2) return;
        selected = Math.floorMod(selected + direction, photos.size());
        load();
    }

    private void load() {
        clearTexture();
        zoom = false;
        notice = "Loading photograph…";
        Minecraft client = minecraft;
        int request = ++generation;
        Path photo = photos.get(selected);
        Util.ioPool().execute(() -> {
            NativeImage loaded = null;
            try (var file = Files.newInputStream(photo)) {
                loaded = NativeImage.read(file);
            } catch (IOException | RuntimeException failure) {
                client.execute(() -> {
                    if (request == generation && client.screen == this) notice = "Could not load photograph";
                });
            }
            if (loaded == null) return;
            NativeImage image = loaded;
            String filename = photo.getFileName().toString();
            String mode = readMode(photo.resolveSibling(filename.substring(0, filename.length() - 4) + ".json"));
            client.execute(() -> {
                if (request != generation || client.screen != this) {
                    image.close();
                    return;
                }
                imageWidth = image.getWidth();
                imageHeight = image.getHeight();
                client.getTextureManager().register(texture, new DynamicTexture(() -> "Liminal photograph", image));
                notice = mode + photo.getParent().getFileName() + "  ·  " + photo.getFileName();
            });
        });
    }

    private static String readMode(Path sidecar) {
        if (!Files.isRegularFile(sidecar)) return "";
        try (var reader = Files.newBufferedReader(sidecar)) {
            var metadata = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
            String mode = metadata.get("mode").getAsString().replace('_', ' ');
            return mode.length() <= 20 ? mode + "  ·  " : "";
        } catch (IOException | RuntimeException malformed) {
            return "";
        }
    }

    private void openFolder() {
        if (photos.isEmpty()) return;
        Util.getPlatform().openFile(photos.get(selected).getParent().toFile());
    }

    private void confirmDelete() {
        if (photos.isEmpty()) return;
        Path photo = photos.get(selected);
        Minecraft client = minecraft;
        client.setScreen(new ConfirmScreen(confirmed -> {
            if (!confirmed) {
                client.setScreen(this);
                return;
            }
            Util.ioPool().execute(() -> {
                try {
                    Files.deleteIfExists(photo);
                    String name = photo.getFileName().toString();
                    Files.deleteIfExists(photo.resolveSibling(name.substring(0, name.length() - 4) + ".json"));
                } catch (IOException failure) {
                    client.execute(() -> notice = "Could not delete the local photograph");
                } finally {
                    client.execute(() -> client.setScreen(this));
                }
            });
        }, Component.literal("Delete local photograph?"), Component.literal(photo.getFileName().toString())));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xff171b18);
        graphics.drawCenteredString(font, title, width / 2, 8, FieldStyle.INK);
        graphics.drawCenteredString(font, FieldStyle.text(notice), width / 2, 20, FieldStyle.MUTED);
        if (imageWidth > 0 && height > 75) {
            double fit = Math.min((width - 24.0) / imageWidth, (height - 72.0) / imageHeight);
            double scale = zoom ? fit * 2 : fit;
            int w = Math.max(1, (int) (imageWidth * scale));
            int h = Math.max(1, (int) (imageHeight * scale));
            graphics.enableScissor(8, 33, width - 8, height - 32);
            try {
                graphics.blit(RenderType::guiTextured, texture, (width - w) / 2, (height - h) / 2,
                        0, 0, w, h, w, h);
            } finally {
                graphics.disableScissor();
            }
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void clearTexture() {
        minecraft.getTextureManager().release(texture);
        imageWidth = 0;
        imageHeight = 0;
    }

    @Override public void removed() { generation++; clearTexture(); }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    @Override public boolean isPauseScreen() { return false; }
}
