package dev.waterbucket.liminal.server;

/** Last metres of an approach, based only on the observed or remembered destination. */
record DoorCrossing(double x, double frameZ, double direction, double speed) {
    static DoorCrossing toward(double x, double frameZ, double targetZ, double speed) {
        return new DoorCrossing(x, frameZ, Math.copySign(1, targetZ - frameZ), speed);
    }

    boolean stillNeeded(double z, double targetZ) {
        // A retreat or a new sound on the near side invalidates the old crossing.
        return (targetZ - frameZ) * direction > 0 && (targetZ - z) * direction > .3;
    }

    double steerZ(double currentX, double currentZ) {
        return Math.abs(x - currentX) > .20 ? currentZ : frameZ + direction * 1.7;
    }

    double waitingZ(double currentZ) {
        double side = currentZ == frameZ ? -direction : Math.copySign(1, currentZ - frameZ);
        return frameZ + side * 1.55;
    }

    boolean cleared(double z) {
        return (z - frameZ) * direction >= 1.3;
    }
}
