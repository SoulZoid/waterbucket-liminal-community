package dev.waterbucket.liminal.client.benchmark;

import dev.waterbucket.liminal.benchmark.Benchmark;
import dev.waterbucket.liminal.network.RoomView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogParameters;
import net.minecraft.util.Mth;

public final class BenchAtmosphere {
    private record Profile(float end, float r, float g, float b) {}
    private static final Profile TUNNEL = new Profile(35, .084f, .078f, .093f);
    private static final Profile POOL = new Profile(28, .032f, .066f, .068f);
    private static final Profile STAIR = new Profile(23, .039f, .030f, .063f);
    private static final Profile OFFICE = new Profile(34, .073f, .072f, .063f);

    private static RoomView expedition = RoomView.EMPTY;

    static void room(RoomView view) { expedition = view; }

    public static FogParameters expedition(double x, double z, FogParameters vanilla) {
        if (!expedition.contains(x, z) || vanilla.start() < 0) return null;
        // A floor-wide extinction profile keeps the view stable when crossing an open door.
        return blend(10, 0, OFFICE, OFFICE, vanilla);
    }

    private BenchAtmosphere() {}

    public static boolean active() {
        var level = Minecraft.getInstance().level;
        return level != null && level.dimension().equals(Benchmark.KEY);
    }

    public static FogParameters apply(double z, FogParameters vanilla) {
        if (vanilla.start() < 0) return vanilla;
        if (z < 46) return blend(z, 27, TUNNEL, POOL, vanilla);
        if (z < 59) return blend(z, 49, POOL, STAIR, vanilla);
        return blend(z, Benchmark.OFFICE, STAIR, OFFICE, vanilla);
    }

    private static FogParameters blend(double z, int seam, Profile from, Profile to, FogParameters vanilla) {
        float fraction = Math.clamp((float) (z-seam+3) / 6, 0, 1);
        float amount = fraction * fraction * (3 - 2 * fraction);
        float end = Math.min(vanilla.end(), Mth.lerp(amount, from.end, to.end));
        float start = Math.min(vanilla.start(), end * .58f);
        return new FogParameters(start, end, vanilla.shape(), Mth.lerp(amount, from.r, to.r),
                Mth.lerp(amount, from.g, to.g), Mth.lerp(amount, from.b, to.b), vanilla.alpha());
    }
}
