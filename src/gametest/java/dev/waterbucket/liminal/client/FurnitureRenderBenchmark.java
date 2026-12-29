package dev.waterbucket.liminal.client;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Locale;
import jdk.jfr.Configuration;
import jdk.jfr.Recording;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

final class FurnitureRenderBenchmark {
    private static final ThreadMXBean THREADS = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final int FRAMES = 150;
    private static Sample active;

    static {
        WorldRenderEvents.END.register(context -> {
            if (active != null) active.frame();
        });
    }

    private FurnitureRenderBenchmark() {}

    static void sample(ClientGameTestContext context, String label) {
        context.waitTicks(35);
        try (var recording = new Recording(Configuration.getConfiguration("profile"))) {
            recording.start();
            var sample = new Sample();
            context.runOnClient(client -> active = sample);
            context.waitFor(client -> sample.count == FRAMES + 1, 900);
            context.runOnClient(client -> active = null);
            recording.stop();
            recording.dump(java.nio.file.Path.of("furniture-" + label + ".jfr"));
            sample.print(label);
        } catch (Exception failure) {
            throw new AssertionError("Unable to profile the furniture renderer", failure);
        }
    }

    private static final class Sample {
        final long[] frames = new long[FRAMES];
        int count;
        long last, start, end, cpuStart, cpuEnd, allocationStart, allocationEnd;

        void frame() {
            if (count > FRAMES) return;
            long now = System.nanoTime();
            if (count == 0 || count == FRAMES) {
                long bytes = THREADS.getThreadAllocatedBytes(Thread.currentThread().threadId());
                long cpu = THREADS.getCurrentThreadCpuTime();
                if (count == 0) {
                    start = now;
                    allocationStart = bytes;
                    cpuStart = cpu;
                } else {
                    end = now;
                    allocationEnd = bytes;
                    cpuEnd = cpu;
                }
            }
            if (count != 0) frames[count - 1] = now - last;
            last = now;
            count++;
        }

        void print(String label) {
            Arrays.sort(frames);
            double elapsed = (end - start) / 1e9;
            System.out.printf(Locale.ROOT,
                    "Furniture benchmark %s: %.2f FPS, median %.2f ms, p95 %.2f ms, CPU %.2f ms/frame, %.2f MB/s, %.2f KB/frame%n",
                    label, FRAMES / elapsed, frames[FRAMES / 2] / 1e6, frames[FRAMES * 95 / 100] / 1e6,
                    (cpuEnd - cpuStart) / (FRAMES * 1e6), (allocationEnd - allocationStart) / (elapsed * 1e6),
                    (allocationEnd - allocationStart) / (FRAMES * 1000.0));
        }
    }
}
