package dev.waterbucket.liminal.electrical;

import com.google.gson.Gson;
import dev.waterbucket.liminal.electrical.DcNetwork.ConductiveGap;
import dev.waterbucket.liminal.electrical.DcNetwork.Kind;
import dev.waterbucket.liminal.electrical.DcNetwork.Link;
import dev.waterbucket.liminal.electrical.DcNetwork.Load;
import dev.waterbucket.liminal.electrical.DcNetwork.State;
import dev.waterbucket.liminal.electrical.DcNetwork.Supply;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DcNetworkTest {
    private static final Supply MAINS = new Supply("main", "a", 24, .2);
    private static final Load LIGHT = new Load("lamp", "b", 24, 18, 26);
    private static final Link WIRE = new Link("wire", "a", "b", Kind.CABLE, .8, 5, true);

    @Test void voltageDropCurrentBalanceAndCachedSample() {
        var state = new State(List.of(MAINS), List.of(WIRE), List.of(LIGHT));
        var network = new DcNetwork(state);
        var sample = network.read();
        assertEquals(.96, sample.amps().get("lamp"), 1e-9);
        assertEquals(23.04, sample.volts().get("b"), 1e-9);
        assertEquals(Set.of("lamp"), sample.powered());
        network.update(new Gson().fromJson(new Gson().toJson(state), State.class));
        assertSame(sample, network.read());

        var other = new Load("fan", "b", 24, 23, 26);
        network.update(new State(List.of(MAINS), List.of(WIRE), List.of(LIGHT, other)));
        var next = network.read();
        assertNotSame(sample, next);
        assertEquals(24.0 / 13, next.amps().get("main"), 1e-8);
        assertEquals(next.amps().get("wire"), next.amps().get("lamp") + next.amps().get("fan"), 1e-8);
        assertEquals(Set.of("lamp"), next.powered(), "The fan brownout should not disable a tolerant load");
    }

    @Test void parallelPathsAndReverseProtection() {
        var reserve = new Supply("battery", "b", 22, .4);
        var bypass = new Link("bypass", "b", "a", Kind.CONNECTOR, .8, 5, true);
        var circuit = new DcNetwork(new State(List.of(MAINS, reserve), List.of(WIRE, bypass), List.of(LIGHT)));
        var sample = circuit.read();
        assertEquals(0, sample.amps().get("battery"), 1e-9);
        assertEquals(sample.amps().get("wire"), -sample.amps().get("bypass"), 1e-9);
        assertEquals(sample.amps().get("wire") * 2, sample.amps().get("main"), 1e-9);
        circuit.update(new State(List.of(reserve), List.of(WIRE, bypass), List.of(LIGHT)));
        assertTrue(circuit.read().amps().get("battery") > .8);
        assertTrue(circuit.read().powered().contains("lamp"));
    }

    @Test void overcurrentLatchesUntilServicedAndIndependentBranchesRemainLive() {
        for (var kind : Kind.values()) {
            var protection = new Link("protection", "a", "c", kind, .1, 1, true);
            var shorted = new Load("short", "c", .01, 20, 26);
            var circuit = new DcNetwork(new State(List.of(MAINS), List.of(protection,
                    new Link("branch", "a", "b", Kind.CABLE, .8, 5, true)), List.of(LIGHT, shorted)));
            assertEquals(Set.of("lamp"), circuit.read().powered());
            assertEquals(0, circuit.read().volts().get("c"), 1e-8);
            assertEquals(Set.of("protection"), circuit.state().faults());
            var saved = new Gson().fromJson(new Gson().toJson(circuit.state()), State.class);
            var recovered = new DcNetwork(saved);
            assertEquals(circuit.read(), recovered.read());
            var healthy = new Load("fixed", "c", 30, 18, 26);
            recovered.update(new State(saved.supplies(), saved.links(), List.of(healthy), saved.faults(), null));
            assertTrue(recovered.read().powered().isEmpty());
            recovered.update(new State(saved.supplies(), saved.links(), List.of(healthy)));
            assertEquals(Set.of("fixed"), recovered.read().powered());
        }
    }

    @Test void severedCableCanOnlyConductWithLocalExplicitAnomaly() {
        var open = new Link("cut", "a", "b", Kind.CABLE, .8, 5, false);
        var ordinary = new State(List.of(MAINS), List.of(open), List.of(LIGHT));
        var anomalous = new State(ordinary.supplies(), ordinary.links(), ordinary.loads(), Set.of(), new ConductiveGap("cut"));
        var a = new DcNetwork(ordinary);
        var b = new DcNetwork(anomalous);
        assertTrue(b.read().powered().contains("lamp"));
        assertEquals(0, a.read().volts().get("b"), 1e-9);
        b.update(ordinary);
        assertEquals(a.read(), b.read());
        assertThrows(IllegalArgumentException.class, () -> new State(List.of(MAINS),
                List.of(new Link("fuse", "a", "b", Kind.FUSE, .1, 1, false)),
                List.of(LIGHT), Set.of(), new ConductiveGap("fuse")));
        assertThrows(IllegalArgumentException.class, () -> new State(List.of(MAINS), List.of(WIRE, WIRE), List.of()));
        assertThrows(IllegalArgumentException.class, () -> new Supply("main", "a", Double.NaN, 1));
    }

    @Test void componentInsertionRemovalAndLastDispatch() {
        var cell = new Battery("field_cell", 24, 480, 1);
        assertFalse(FreightCircuit.evaluate(false, true, -1, 21).powered());
        assertTrue(FreightCircuit.evaluate(false, true, cell, 21, true, true).powered());
        assertFalse(FreightCircuit.evaluate(false, true, cell.draw(1), 21, true, true).powered());
        assertThrows(IllegalArgumentException.class, () -> cell.draw(2));
        for (var wrong : List.of(new Battery("field_cell", 12, 480, 1), new Battery("radio", 24, 480, 1))) {
            assertThrows(IllegalArgumentException.class, () -> FreightCircuit.evaluate(false, true, wrong, 21, true, true));
        }
        assertThrows(IllegalArgumentException.class, () -> FreightCircuit.evaluate(false, true, 481, 21));
        assertThrows(IllegalArgumentException.class, () -> FreightCircuit.evaluate(false, true, 0, 0));
    }

    @Test void everyOfficeLengthSupportsEitherValidRepairAndBothNeedCoilContinuity() {
        for (int length = 1; length <= 1024; length++) {
            for (int flags = 0; flags < 16; flags++) {
                boolean mains = (flags & 1) != 0;
                boolean closed = (flags & 2) != 0;
                boolean wire = (flags & 4) != 0;
                boolean plug = (flags & 8) != 0;
                boolean normal = mains && closed && wire;
                for (int charge : new int[]{-1, 0, 1, 480}) {
                    var reading = FreightCircuit.evaluate(mains, closed, charge, length, wire, plug);
                    assertEquals((normal || charge > 0) && plug, reading.powered());
                    assertEquals(!normal && charge > 0 && plug, reading.onBattery());
                    assertEquals(reading.volts() / 48, reading.amps(), 1e-8);
                    assertTrue(reading.powered() ? reading.volts() >= 20 : reading.volts() == 0);
                }
            }
        }
        assertTrue(FreightCircuit.evaluate(true, true, -1, 30).volts() > FreightCircuit.evaluate(true, true, -1, 60).volts());
        assertFalse(FreightCircuit.evaluate(true, true, -1, 15, false).powered());
    }
}
