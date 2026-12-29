package dev.waterbucket.liminal.electrical;

/** Immutable electrical properties of a physical Carry component, with charge in service units. */
public record Battery(String connector, double volts, int capacity, int charge) {
    public Battery {
        if (connector == null || connector.isBlank() || !Double.isFinite(volts) || volts <= 0
                || capacity <= 0 || charge < 0 || charge > capacity) {
            throw new IllegalArgumentException("Invalid battery specification or charge");
        }
    }

    public boolean fits(String socket, double ratedVolts) {
        return connector.equals(socket) && volts == ratedVolts;
    }

    public Battery draw(int units) {
        if (units < 0 || units > charge) throw new IllegalArgumentException("Insufficient charge or invalid draw");
        return new Battery(connector, volts, capacity, charge - units);
    }
}
