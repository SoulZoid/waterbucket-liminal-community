package dev.waterbucket.liminal.client.capture;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.TextureFormat;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Queues captures of the completed client frame. The caller chooses the output directory. */
public final class FrameCapture {
    private static final Logger LOG = LoggerFactory.getLogger("waterbucket_liminal");
    private static final int MAX_OUTSTANDING = 4;
    private static final ArrayDeque<Request> pending = new ArrayDeque<>();
    private static final AtomicInteger outstanding = new AtomicInteger();

    private FrameCapture() {}

    public static void request(Path directory, String filename, Consumer<Path> success, Consumer<Exception> failure) {
        enqueue(directory, filename, false, false, false, success, failure);
    }

    public static void photograph(Path directory, boolean diagnostic, Consumer<Path> success, Consumer<Exception> failure) {
        enqueue(directory, null, true, diagnostic, false, success, failure);
    }

    public static void camcorderFrame(Path directory, String filename, Consumer<Path> success,
                                      Consumer<Exception> failure) {
        enqueue(directory, filename, true, false, true, success, failure);
    }

    private static void enqueue(Path directory, String filename, boolean clean, boolean diagnostic, boolean lowResolution,
                                Consumer<Path> success, Consumer<Exception> failure) {
        RenderSystem.assertOnRenderThread();
        if (outstanding.get() >= MAX_OUTSTANDING) {
            failure.accept(new IllegalStateException("Screenshot queue full; try again in a moment"));
            return;
        }
        String timestamp = Util.getFilenameFormattedDateTime();
        outstanding.incrementAndGet();
        pending.addLast(new Request(directory, filename, timestamp, clean, diagnostic, lowResolution, success, failure));
    }

    public static boolean diagnosticFrame() {
        return !pending.isEmpty() && pending.getFirst().diagnostic();
    }

    public static boolean hidesInterface() {
        return !pending.isEmpty() && pending.getFirst().clean();
    }

    public static void captureCompletedFrame(RenderTarget target) {
        RenderSystem.assertOnRenderThread();
        if (pending.isEmpty() || target.width <= 0 || target.height <= 0) return;
        var texture = target.getColorTexture();
        if (texture == null || texture.isClosed()) return;
        Request request = pending.removeFirst();
        if (!(texture instanceof GlTexture color) || color.getFormat() != TextureFormat.RGBA8) {
            failed(request, new IllegalStateException("Unsupported screenshot color target"));
            return;
        }
        // Use the current texture dimensions. Framebuffer dimensions can change when the window resizes.
        int width = color.getWidth(0);
        int height = color.getHeight(0);
        if (width <= 0 || height <= 0 || (long) width * height * Integer.BYTES > Integer.MAX_VALUE) {
            failed(request, new IllegalStateException("Screenshot framebuffer size is out of range"));
            return;
        }
        if (request.lowResolution() && (long) width * height > 8_400_000) {
            failed(request, new IllegalStateException("Camcorder framebuffer exceeds capture limit"));
            return;
        }
        try {
            issueReadback(request, color, width, height);
        } catch (RuntimeException failure) {
            failed(request, failure);
        }
    }

    private static void issueReadback(Request request, GlTexture color, int width, int height) {
        int oldRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int oldPack = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        int alignment = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
        int rowLength = GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH);
        int skipRows = GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS);
        int skipPixels = GL11.glGetInteger(GL11.GL_PACK_SKIP_PIXELS);
        int framebuffer = GL30.glGenFramebuffers();
        int buffer = GL15.glGenBuffers();
        int bytes = width * height * Integer.BYTES;
        boolean fenced = false;
        try {
            int prior = GL11.glGetError();
            if (prior != GL11.GL_NO_ERROR) LOG.warn("OpenGL error before screenshot readback: {}", prior);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, framebuffer);
            GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, color.glId(), 0);
            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
            int status = GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Incomplete screenshot read framebuffer: " + status);
            }
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
            GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, bytes, GL15.GL_STREAM_READ);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
            GL11.glReadPixels(0, 0, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
            int error = GL11.glGetError();
            if (error != GL11.GL_NO_ERROR) {
                throw new IllegalStateException("OpenGL screenshot readback failed: " + error);
            }
            RenderSystem.queueFencedTask(() -> finishReadback(request, buffer, width, height, bytes));
            fenced = true;
        } finally {
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, alignment);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, rowLength);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, skipRows);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, skipPixels);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, oldPack);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldRead);
            GL30.glDeleteFramebuffers(framebuffer);
            if (!fenced) GL15.glDeleteBuffers(buffer);
        }
    }

    private static void finishReadback(Request request, int buffer, int width, int height, int bytes) {
        ByteBuffer rgba = null;
        try {
            rgba = copyPixels(buffer, bytes);
            ByteBuffer pixels = rgba;
            Util.ioPool().execute(() -> save(request, pixels, width, height));
        } catch (RuntimeException failure) {
            if (rgba != null) MemoryUtil.memFree(rgba);
            failed(request, failure);
        }
    }

    private static ByteBuffer copyPixels(int buffer, int bytes) {
        RenderSystem.assertOnRenderThread();
        int previous = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        ByteBuffer copy = null;
        try {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
            ByteBuffer map = GL30.glMapBufferRange(GL21.GL_PIXEL_PACK_BUFFER, 0, bytes, GL30.GL_MAP_READ_BIT);
            if (map == null) throw new IllegalStateException("Could not map screenshot pixel buffer");
            try {
                copy = MemoryUtil.memAlloc(bytes);
                copy.put(map).flip();
            } finally {
                if (!GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER)) {
                    throw new IllegalStateException("Screenshot pixel buffer became invalid");
                }
            }
            return copy;
        } catch (RuntimeException failure) {
            if (copy != null) MemoryUtil.memFree(copy);
            throw failure;
        } finally {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, previous);
            GL15.glDeleteBuffers(buffer);
        }
    }

    private static void save(Request request, ByteBuffer rgba, int width, int height) {
        Path result;
        double scale = request.lowResolution() ? Math.min(1, Math.min(320.0 / width, 180.0 / height)) : 1;
        int outputWidth = Math.max(1, (int) (width * scale));
        int outputHeight = Math.max(1, (int) (height * scale));
        try (var image = new NativeImage(outputWidth, outputHeight, false)) {
            for (int row = 0; row < outputHeight; row++) {
                int sourceRow = row * height / outputHeight;
                for (int column = 0; column < outputWidth; column++) {
                    int sourceColumn = column * width / outputWidth;
                    int offset = (sourceRow * width + sourceColumn) * Integer.BYTES;
                    int color = (rgba.get(offset) & 255) | (rgba.get(offset + 1) & 255) << 8
                            | (rgba.get(offset + 2) & 255) << 16 | 0xff000000;
                    image.setPixelABGR(column, outputHeight - row - 1, color);
                }
            }
            result = write(request, image);
        } catch (Exception failure) {
            failed(request, failure);
            return;
        } finally {
            MemoryUtil.memFree(rgba);
        }
        outstanding.decrementAndGet();
        Minecraft.getInstance().execute(() -> request.success().accept(result));
    }

    private static Path write(Request request, NativeImage image) throws IOException {
        Path directory = Files.createDirectories(request.directory());
        Path temp = Files.createTempFile(directory, ".liminal-capture-", ".tmp");
        Path output = null;
        boolean reserved = false;
        boolean published = false;
        try {
            image.writeToFile(temp);
            if (request.filename() == null) {
                output = reserve(directory, request.timestamp());
                reserved = true;
            } else {
                Path name = Path.of(request.filename());
                if (name.isAbsolute() || name.getNameCount() != 1 || !name.toString().endsWith(".png")) {
                    throw new IOException("Invalid screenshot file name");
                }
                output = directory.resolve(name);
            }
            try {
                Files.move(temp, output, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unavailable) {
                Files.move(temp, output, StandardCopyOption.REPLACE_EXISTING);
            }
            published = true;
            return output.toAbsolutePath();
        } finally {
            Files.deleteIfExists(temp);
            if (reserved && !published) Files.deleteIfExists(output);
        }
    }

    private static Path reserve(Path directory, String timestamp) throws IOException {
        for (int suffix = 1; ; suffix++) {
            Path name = directory.resolve(timestamp + (suffix == 1 ? "" : "_" + suffix) + ".png");
            try {
                return Files.createFile(name);
            } catch (FileAlreadyExistsException occupied) {
                // Another capture used this timestamp. Reserve the next filename atomically.
            }
        }
    }

    private static void failed(Request request, Exception failure) {
        outstanding.decrementAndGet();
        LOG.warn("Couldn't capture screenshot", failure);
        Minecraft.getInstance().execute(() -> request.failure().accept(failure));
    }

    private record Request(Path directory, String filename, String timestamp, boolean clean, boolean diagnostic,
                           boolean lowResolution, Consumer<Path> success, Consumer<Exception> failure) {}
}
