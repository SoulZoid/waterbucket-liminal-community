package dev.waterbucket.liminal.electrical;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Steady-state resistive DC distribution on the server thread. A node represents an equipotential
 * terminal or distribution bar. Links represent conductor pairs with round-trip resistance and
 * a common return. Loads and reverse-protected supplies connect to that return. A run of identical
 * cable is one edge regardless of the number of blocks it occupies.
 *
 * Evaluate on edits. Repeated reads of an unchanged network return the same immutable sample.
 * Store the physical state and any latched faults, never the solution.
 */
public final class DcNetwork {
    public enum Kind { CABLE, BREAKER, FUSE, CONNECTOR }

    public record Supply(String id, String terminal, double volts, double internalOhms) {
        public Supply {
            names(id, terminal);
            positive(volts, internalOhms);
        }
    }

    public record Link(String id, String from, String to, Kind kind, double ohms, double ampacity,
                       boolean closed) {
        public Link {
            names(id, from, to);
            Objects.requireNonNull(kind);
            positive(ohms, ampacity);
            if (from.equals(to)) throw new IllegalArgumentException("Link endpoints coincide");
        }
    }

    public record Load(String id, String terminal, double ohms, double minVolts, double maxVolts) {
        public Load {
            names(id, terminal);
            positive(ohms, minVolts, maxVolts);
            if (minVolts > maxVolts) throw new IllegalArgumentException("Inverted operating voltage range");
        }
    }

    /**
     * Optional authored discontinuity. Normally an open cable isolates its downstream node.
     * While the named cable is visibly severed and this anomaly is installed, its two exposed
     * ends conduct as if joined. A downstream meter still reads live. The phantom span keeps
     * the original resistance and ampacity, has no source of its own and cannot bypass a fuse,
     * breaker or connector. Closing the physical gap restores ordinary operation.
     */
    public record ConductiveGap(String cable) {
        public ConductiveGap { names(cable); }
    }

    public record State(List<Supply> supplies, List<Link> links, List<Load> loads,
                        Set<String> faults, ConductiveGap anomaly) {
        public State {
            supplies = List.copyOf(supplies);
            links = List.copyOf(links);
            loads = List.copyOf(loads);
            faults = Set.copyOf(faults);
            var ids = new HashSet<String>();
            var edges = new HashSet<String>();
            boolean gap = false;
            for (var link : links) {
                edges.add(link.id());
                ids.add(link.id());
                if (anomaly != null && link.kind() == Kind.CABLE && link.id().equals(anomaly.cable())) gap = true;
            }
            for (var source : supplies) ids.add(source.id());
            for (var load : loads) ids.add(load.id());
            if (ids.size() != supplies.size() + links.size() + loads.size()) throw new IllegalArgumentException("Duplicate equipment id");
            if (!edges.containsAll(faults)) throw new IllegalArgumentException("Unknown failed link");
            if (anomaly != null && !gap) throw new IllegalArgumentException("Anomaly requires a named cable");
        }

        public State(List<Supply> supplies, List<Link> links, List<Load> loads) {
            this(supplies, links, loads, Set.of(), null);
        }
    }

    /** Currents are signed from the first endpoint towards the second. Floating nodes read zero. */
    public record Sample(Map<String, Double> volts, Map<String, Double> amps, Set<String> powered) {
        public Sample {
            volts = Map.copyOf(volts);
            amps = Map.copyOf(amps);
            powered = Set.copyOf(powered);
        }
    }

    private State state;
    private Sample sample;

    public DcNetwork(State initial) {
        state = Objects.requireNonNull(initial);
    }

    public State state() { return state; }

    /** The owner supplies a complete snapshot after a change, including any unserviced faults. */
    public void update(State next) {
        if (state.equals(next)) return;
        state = Objects.requireNonNull(next);
        sample = null;
    }

    public Sample read() {
        if (sample != null) return sample;
        var nodes = new LinkedHashMap<String, Integer>();
        for (var s : state.supplies()) nodes.putIfAbsent(s.terminal(), nodes.size());
        for (var link : state.links()) {
            nodes.putIfAbsent(link.from(), nodes.size());
            nodes.putIfAbsent(link.to(), nodes.size());
        }
        for (var load : state.loads()) nodes.putIfAbsent(load.terminal(), nodes.size());
        // Each pass either isolates another overloaded branch or reaches a stable solution.
        while (true) {
            var measurements = solve(nodes);
            var tripped = new HashSet<>(state.faults());
            for (var link : state.links()) {
                if (Math.abs(measurements.amps().get(link.id())) > link.ampacity() + 1e-9) tripped.add(link.id());
            }
            if (tripped.equals(state.faults())) return sample = measurements;
            state = new State(state.supplies(), state.links(), state.loads(), tripped, state.anomaly());
        }
    }

    private boolean conducts(Link edge) {
        return !state.faults().contains(edge.id()) && (edge.closed()
                || state.anomaly() != null && edge.id().equals(state.anomaly().cable()));
    }

    private Sample solve(Map<String, Integer> nodes) {
        var blocked = new HashSet<String>();
        int n = nodes.size();
        double[] v;
        while (true) {
            // Kirchhoff current balance. The extra column contains source injection currents.
            var matrix = new double[n][n + 1];
            for (var source : state.supplies()) {
                if (blocked.contains(source.id())) continue;
                int i = nodes.get(source.terminal());
                matrix[i][i] += 1 / source.internalOhms();
                matrix[i][n] += source.volts() / source.internalOhms();
            }
            for (var edge : state.links()) {
                if (!conducts(edge)) continue;
                int i = nodes.get(edge.from()), j = nodes.get(edge.to());
                double g = 1 / edge.ohms();
                matrix[i][i] += g;
                matrix[j][j] += g;
                matrix[i][j] -= g;
                matrix[j][i] -= g;
            }
            for (var load : state.loads()) {
                int i = nodes.get(load.terminal());
                matrix[i][i] += 1 / load.ohms();
            }
            v = potentials(matrix);
            // A reverse-biased output diode opens. Removing a sink can only raise the remaining
            // node potentials in this passive network, so blocked outputs stay off for this solve.
            boolean changed = false;
            for (var source : state.supplies()) {
                if (v[nodes.get(source.terminal())] > source.volts() + 1e-9) changed |= blocked.add(source.id());
            }
            if (!changed) break;
        }
        var volts = new HashMap<String, Double>();
        for (var node : nodes.entrySet()) volts.put(node.getKey(), v[node.getValue()]);
        var amps = new HashMap<String, Double>();
        for (var source : state.supplies()) {
            double current = (source.volts() - volts.get(source.terminal())) / source.internalOhms();
            amps.put(source.id(), blocked.contains(source.id()) ? 0.0 : Math.max(0, current));
        }
        for (var edge : state.links()) {
            amps.put(edge.id(), conducts(edge) ? (volts.get(edge.from()) - volts.get(edge.to())) / edge.ohms() : 0.0);
        }
        var powered = new HashSet<String>();
        for (var load : state.loads()) {
            double u = volts.get(load.terminal());
            amps.put(load.id(), u / load.ohms());
            if (u >= load.minVolts() && u <= load.maxVolts()) powered.add(load.id());
        }
        return new Sample(volts, amps, powered);
    }

    /** Symmetric positive semidefinite conductance matrix. Unreferenced islands have no injection. */
    private static double[] potentials(double[][] a) {
        int n = a.length;
        for (int i = 0; i < n; i++) {
            if (a[i][i] <= 1e-12) continue;
            for (int j = i + 1; j < n; j++) {
                double k = a[j][i] / a[i][i];
                if (k == 0) continue;
                for (int col = i + 1; col <= n; col++) a[j][col] -= k * a[i][col];
            }
        }
        var volts = new double[n];
        for (int i = n - 1; i >= 0; i--) {
            if (a[i][i] <= 1e-12) continue;
            double rhs = a[i][n];
            for (int j = i + 1; j < n; j++) rhs -= a[i][j] * volts[j];
            volts[i] = rhs / a[i][i];
        }
        return volts;
    }

    private static void names(String... names) {
        for (var name : names) if (name == null || name.isBlank()) throw new IllegalArgumentException("Missing electrical id");
    }

    private static void positive(double... values) {
        for (double value : values) if (!Double.isFinite(value) || value <= 0) throw new IllegalArgumentException("Invalid electrical rating");
    }
}
