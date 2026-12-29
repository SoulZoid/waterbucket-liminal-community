package dev.waterbucket.liminal.electrical;

import dev.waterbucket.liminal.electrical.DcNetwork.Kind;
import dev.waterbucket.liminal.electrical.DcNetwork.Link;
import dev.waterbucket.liminal.electrical.DcNetwork.Load;
import dev.waterbucket.liminal.electrical.DcNetwork.Supply;
import java.util.ArrayList;
import java.util.List;

/**
 * The car's traction motor has a separate supply. This circuit excites the 24 V control relay.
 * The reserve socket sits at the lift, after the long feeder. A momentary dispatch consumes
 * one unit of charge from Carry only when the reserve actually supplies the relay.
 */
public final class FreightCircuit {
    private FreightCircuit() {}

    public record Reading(boolean powered, double volts, double amps, boolean onBattery, double busVolts) {}

    public static Reading evaluate(boolean mainsAvailable, boolean breakerClosed, int cellCharge, int cableLength) {
        return evaluate(mainsAvailable, breakerClosed, cellCharge, cableLength, true);
    }

    public static Reading evaluate(boolean mainsAvailable, boolean breakerClosed, int cellCharge, int cableLength,
                                   boolean cableIntact) {
        return evaluate(mainsAvailable, breakerClosed, cellCharge, cableLength, cableIntact, true);
    }

    public static Reading evaluate(boolean mainsAvailable, boolean breakerClosed, int cellCharge, int cableLength,
                                   boolean cableIntact, boolean coilLinkIntact) {
        var cell = cellCharge == -1 ? null : new Battery("field_cell", 24, 480, cellCharge);
        return evaluate(mainsAvailable, breakerClosed, cell, cableLength, cableIntact, coilLinkIntact);
    }

    public static Reading evaluate(boolean mainsAvailable, boolean breakerClosed, Battery cell, int cableLength,
                                   boolean cableIntact, boolean coilLinkIntact) {
        if (cableLength < 1) throw new IllegalArgumentException("The feeder needs a physical cable run");
        var sources = new ArrayList<Supply>();
        if (mainsAvailable) sources.add(new Supply("transformer", "line", 24, .05));
        if (cell != null) {
            if (!cell.fits("field_cell", 24)) throw new IllegalArgumentException("Incompatible lift cell");
            // Standby regulator output is below normal feeder voltage so the OR-ing diodes prefer mains.
            if (cell.charge() > 0) sources.add(new Supply("reserve", "socket", cell.volts() * .95, .12));
        }
        var links = List.of(
                new Link("breaker", "line", "panel", Kind.BREAKER, .02, 2, breakerClosed),
                new Link("feeder", "panel", "bus", Kind.CABLE, .002 * cableLength, 4, cableIntact),
                new Link("cell_fuse", "socket", "bus", Kind.FUSE, .03, 1, cell != null),
                new Link("coil_plug", "bus", "coil", Kind.CONNECTOR, .02, 2, coilLinkIntact));
        var relay = new Load("interlock", "coil", 48, 20, 26);
        var sample = new DcNetwork(new DcNetwork.State(sources, links, List.of(relay))).read();
        return new Reading(sample.powered().contains("interlock"), sample.volts().get("coil"),
                sample.amps().get("interlock"), sample.amps().getOrDefault("reserve", 0.0) > 1e-8, sample.volts().get("bus"));
    }
}
