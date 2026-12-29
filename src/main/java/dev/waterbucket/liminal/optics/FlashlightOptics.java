package dev.waterbucket.liminal.optics;

import net.minecraft.world.phys.Vec3;

public final class FlashlightOptics {
    public static final double RANGE = 36;
    public static final double SPILL_COSINE = .873;

    private FlashlightOptics() {}

    public static double energy(double distance, double cosine, double power, boolean infrared) {
        double range = infrared ? 13 : RANGE;
        if (distance < .01 || distance >= range || !Double.isFinite(cosine)) return 0;
        double spill = smooth((cosine - (infrared ? .77 : SPILL_COSINE)) / (infrared ? .17 : .11));
        double center = smooth((cosine - (infrared ? .952 : .977)) / (infrared ? .048 : .023));
        double rangeFade = smooth((range - distance) / 5);
        double falloff = 1 / (1 + distance * distance * (infrared ? .038 : .013));
        return (spill * (infrared ? .72 : .28) + center * (infrared ? .5 : 1.26)) * falloff * rangeFade * power;
    }

    public record Eyes(int rgb, float strength, double range, double minimumFacing) {
        public double reflection(double incident, double distance, Vec3 headForward, Vec3 towardLight, Vec3 towardViewer) {
            if (incident <= 0 || distance >= range) return 0;
            double face = smooth((headForward.dot(towardViewer) - minimumFacing) / (1 - minimumFacing));
            double retro = smooth((towardLight.dot(towardViewer) - .96) / .04);
            return strength * face * retro * smooth((range - distance) / 6) * Math.min(1, Math.sqrt(incident));
        }
    }

    private static double smooth(double x) {
        double t = Math.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
