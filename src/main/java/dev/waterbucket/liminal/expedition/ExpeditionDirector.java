package dev.waterbucket.liminal.expedition;

import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.expedition.EnvironmentRegistry.Definition;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.function.Predicate;

/** Owns a single expedition. Production calls are serialized on the Minecraft server thread. */
public final class ExpeditionDirector {
    private final EnvironmentRegistry registry;
    private final long seed;
    private final int slot;
    private final Map<String, Double> characteristics;
    private final Map<Integer, Environment> environments = new LinkedHashMap<>();
    private final Map<Exit, Connection> connections = new LinkedHashMap<>();
    private final Set<String> families = new HashSet<>();
    private final Map<UUID, Integer> occupants = new HashMap<>();
    private final Map<UUID, Set<Integer>> explored = new HashMap<>();
    private final Map<UUID, Outcome> outcomes = new HashMap<>();
    private final String reservedEscape;
    private int nextPage;

    public ExpeditionDirector(EnvironmentRegistry registry, long seed, Pocket root, String definition,
                              Map<String, Double> characteristics, String reservedEscape) {
        this(registry, seed, root, 0, definition, characteristics, reservedEscape);
    }

    public ExpeditionDirector(EnvironmentRegistry registry, long seed, Pocket root, int depth, String definition,
                              Map<String, Double> characteristics, String reservedEscape) {
        this(registry, new State(1, seed, root.slot(), root.page() + 1, characteristics,
                List.of(environment(registry.get(definition), root, seed, depth)), List.of(), Map.of(),
                Map.of(), Map.of(), reservedEscape));
    }

    public ExpeditionDirector(EnvironmentRegistry registry, State state) {
        this.registry = registry;
        if (state.schema() != 1 || state.nextPage() < 1 || state.nextPage() > Pocket.MAX_PAGE + 1
                || state.environments().isEmpty()) throw new IllegalArgumentException("Invalid director snapshot");
        seed = state.seed();
        slot = state.slot();
        characteristics = Map.copyOf(state.characteristics());
        if (characteristics.values().stream().anyMatch(value -> !Double.isFinite(value) || value < 0 || value > 1)) {
            throw new IllegalArgumentException("Invalid characteristic intensity");
        }
        reservedEscape = state.reservedEscape();
        if (reservedEscape != null && !registry.get(reservedEscape).escapeEligible()) {
            throw new IllegalArgumentException("Reserved definition cannot host an escape");
        }
        nextPage = state.nextPage();
        for (Environment node : state.environments()) {
            var definition = registry.get(node.definition());
            if (node.region().slot() != slot || node.region().page() >= nextPage || node.depth() < 0
                    || !node.family().equals(definition.family()) || !families.add(node.family())
                    || environments.putIfAbsent(node.region().page(), node) != null) {
                throw new IllegalArgumentException("Overlapping or incompatible environment allocation");
            }
        }
        if (reservedEscape != null && !escapeReservationIntact()) {
            throw new IllegalArgumentException("Reserved escape family is already occupied by another definition");
        }
        for (Connection connection : state.connections()) install(connection);
        state.explored().forEach((player, pages) -> {
            pages.forEach(this::requireEnvironment);
            explored.put(player, new HashSet<>(pages));
        });
        state.occupants().forEach((player, page) -> {
            requireEnvironment(page);
            if (!explored.getOrDefault(player, Set.of()).contains(page)) {
                throw new IllegalArgumentException("Occupant has no matching exploration history");
            }
            occupants.put(player, page);
        });
        outcomes.putAll(state.outcomes());
        if (outcomes.keySet().stream().anyMatch(occupants::containsKey)) {
            throw new IllegalArgumentException("Terminal player still occupies an environment");
        }
    }

    public synchronized State snapshot() {
        var history = new HashMap<UUID, Set<Integer>>();
        explored.forEach((player, pages) -> history.put(player, Set.copyOf(pages)));
        return new State(1, seed, slot, nextPage, characteristics, List.copyOf(environments.values()),
                List.copyOf(connections.values()), Map.copyOf(occupants), Map.copyOf(history),
                Map.copyOf(outcomes), reservedEscape);
    }

    public synchronized Environment environment(int page) { return environments.get(page); }
    public synchronized boolean freightLinked(int a, int b) {
        var service = connections.get(new Exit(a, "freight_lift"));
        if (service == null || service.destination() != b) {
            service = connections.get(new Exit(b, "freight_lift"));
            if (service == null || service.destination() != a) return false;
        }
        return pairedFreight(service);
    }

    public synchronized Integer location(UUID player) { return occupants.get(player); }

    public synchronized void generation(int page, Generation status) {
        var node = requireEnvironment(page);
        environments.put(page, new Environment(node.region(), node.definition(), node.family(), node.seed(),
                node.depth(), Objects.requireNonNull(status), node.objectives(), node.environmentState(), node.encounters()));
    }

    public synchronized void objective(int page, String objective, String state) {
        setObjective(requireEnvironment(page), objective, state, Map.of());
    }

    /** Applies a custom interaction's state transition and environment effects as one mutation. */
    public synchronized boolean advanceObjective(int page, String objective, String expected, String next,
                                                Map<String, String> prerequisites, Map<String, String> effects) {
        var node = requireEnvironment(page);
        if (!Objects.equals(expected, node.objectives().get(objective))
                || !node.objectives().entrySet().containsAll(prerequisites.entrySet())) return false;
        setObjective(node, objective, next, effects);
        return true;
    }

    private void setObjective(Environment node, String objective, String state, Map<String, String> effects) {
        if (!registry.get(node.definition()).objectives().contains(objective)) {
            throw new IllegalArgumentException("Incompatible objective " + objective);
        }
        var updated = new HashMap<>(node.objectives());
        updated.put(objective, state);
        var properties = new HashMap<>(node.environmentState());
        properties.putAll(effects);
        environments.put(node.region().page(), new Environment(node.region(), node.definition(), node.family(), node.seed(),
                node.depth(), node.generation(), updated, properties, node.encounters()));
    }

    public synchronized void encounter(int page, String encounter, String state) {
        var node = requireEnvironment(page);
        var encounters = new HashMap<>(node.encounters());
        encounters.put(encounter, state);
        environments.put(page, new Environment(node.region(), node.definition(), node.family(), node.seed(),
                node.depth(), node.generation(), node.objectives(), node.environmentState(), encounters));
    }

    /**
     * Checks a direct, authored escape route without allocating its destination.
     * Longer escape chains need an authored planner that can prove their intermediate steps.
     */
    public synchronized Result checkReservedEscape(Exit exit, Rule rule, Collection<UUID> riders,
                                                    Predicate<Pocket> unavailable) {
        if (reservedEscape == null || !rule.escapeRoute() || rule.direction() != Direction.FORWARD) {
            return Result.INVALID;
        }
        var source = requireEnvironment(exit.source());
        var existing = connections.get(exit);
        if (existing != null) {
            if (!requireEnvironment(existing.destination()).definition().equals(reservedEscape)) return Result.INVALID;
            var blocked = eligibility(source, existing.rule(), riders, existing);
            return blocked == null ? Result.RESOLVED : blocked;
        }
        var blocked = eligibility(source, rule, riders, null);
        if (blocked != null) return blocked;
        if (rejection(registry.get(reservedEscape), rule) != null) return Result.EXHAUSTED;
        return availablePage(unavailable) <= Pocket.MAX_PAGE ? Result.RESOLVED : Result.NO_REGION;
    }

    /** Allocation and family reservation occur in the same critical section. */
    public synchronized Decision allocate(Exit exit, Rule rule, Collection<UUID> riders,
                                          Predicate<Pocket> unavailable, boolean trace) {
        var source = requireEnvironment(exit.source());
        var existing = connections.get(exit);
        Rule active = existing == null ? rule : existing.rule();
        var rejection = eligibility(source, active, riders, existing);
        if (rejection != null) return new Decision(rejection, null, Map.of());
        if (existing != null) return new Decision(Result.RESOLVED, existing, Map.of());
        if (active.direction() == Direction.RETURN) return new Decision(Result.INVALID, null, Map.of());

        Map<String, String> rejected = trace ? new LinkedHashMap<>() : Map.of();
        var candidates = new ArrayList<Definition>();
        var weights = new ArrayList<Double>();
        double total = 0;
        for (Definition candidate : registry.entries()) {
            String reason = rejection(candidate, active);
            if (reason != null) {
                if (trace) rejected.put(candidate.id(), reason);
                continue;
            }
            double influence = 0;
            for (var entry : new java.util.TreeMap<>(candidate.characteristicWeights()).entrySet()) {
                influence += entry.getValue() * characteristics.getOrDefault(entry.getKey(), 0.0);
            }
            total += candidate.weight() * Math.exp(Math.clamp(influence, -32, 32));
            candidates.add(candidate);
            weights.add(total);
        }
        Map<String, String> reasons = Map.copyOf(rejected);
        if (candidates.isEmpty()) return new Decision(Result.EXHAUSTED, null, reasons);
        int page = availablePage(unavailable);
        if (page > Pocket.MAX_PAGE) return new Decision(Result.NO_REGION, null, reasons);

        long exitSeed = source.seed();
        for (int index = 0; index < exit.name().length(); index++) {
            exitSeed = (exitSeed ^ exit.name().charAt(index)) * 0x100000001b3L;
        }
        var random = new SplittableRandom(exitSeed);
        double draw = random.nextDouble(total);
        int selected = 0;
        while (draw >= weights.get(selected)) selected++;
        var definition = candidates.get(selected);
        var destination = environment(definition, new Pocket(slot, page), random.nextLong(), source.depth() + 1);
        var connection = new Connection(exit, page, active);
        nextPage = page + 1;
        environments.put(page, destination);
        families.add(destination.family());
        install(connection);
        return new Decision(Result.RESOLVED, connection, reasons);
    }

    private int availablePage(Predicate<Pocket> unavailable) {
        int page = nextPage;
        while (page <= Pocket.MAX_PAGE && unavailable.test(new Pocket(slot, page))) page++;
        return page;
    }

    private String rejection(Definition candidate, Rule rule) {
        if (families.contains(candidate.family())) return "family allocated";
        if (candidate.entryOnly()) return "entry only";
        if (!rule.destinations().isEmpty() && !rule.destinations().contains(candidate.id())) return "destination constraint";
        if (reservedEscape == null) return null;
        var reserved = registry.get(reservedEscape);
        if (reserved.family().equals(candidate.family()) && (!rule.escapeRoute() || !candidate.id().equals(reservedEscape))) {
            return "reserved escape family";
        }
        if (rule.escapeRoute() && !candidate.id().equals(reservedEscape)) return "escape route constraint";
        return null;
    }

    public synchronized Result connect(Exit exit, int destination, Rule rule, Collection<UUID> riders) {
        var source = requireEnvironment(exit.source());
        var target = requireEnvironment(destination);
        if (exit.source() == destination || connections.containsKey(exit)
                || !rule.destinations().isEmpty() && !rule.destinations().contains(target.definition())) {
            return Result.INVALID;
        }
        var connection = new Connection(exit, destination, rule);
        var rejection = eligibility(source, rule, riders, connection);
        if (rejection != null) return rejection;
        install(connection);
        return Result.RESOLVED;
    }

    private void install(Connection connection) {
        requireEnvironment(connection.exit().source());
        requireEnvironment(connection.destination());
        if (connection.exit().source() == connection.destination()
                || connections.putIfAbsent(connection.exit(), connection) != null) {
            throw new IllegalArgumentException("Invalid or duplicate connection");
        }
    }

    private Result eligibility(Environment source, Rule rule, Collection<UUID> riders, Connection connection) {
        if (riders.size() != new HashSet<>(riders).size() || riders.size() < rule.minimumRiders()
                || riders.size() > rule.maximumRiders()
                || riders.stream().anyMatch(player -> !Integer.valueOf(source.region().page()).equals(occupants.get(player)))
                || !source.objectives().entrySet().containsAll(rule.prerequisites().entrySet())) {
            return Result.BLOCKED;
        }
        if (connection != null) {
            for (UUID player : riders) {
                boolean visited = explored.getOrDefault(player, Set.of()).contains(connection.destination());
                if (rule.direction() == Direction.RETURN) {
                    if (!visited) return Result.VISITED_CONFLICT;
                } else if (visited && !pairedFreight(connection)) return Result.VISITED_CONFLICT;
            }
        }
        return null;
    }

    // A car with an installed reverse service remains usable after backtracking.
    // This exception cannot allocate a duplicate family or authorize a new edge.
    private boolean pairedFreight(Connection outbound) {
        if (outbound.rule().escapeRoute() || !outbound.rule().kind().equals("freight_lift")
                || !outbound.exit().name().equals("freight_lift")
                || !outbound.equals(connections.get(outbound.exit()))) return false;
        var back = connections.get(new Exit(outbound.destination(), "freight_return"));
        return back != null && back.destination() == outbound.exit().source()
                && back.rule().kind().equals("freight_lift") && back.rule().direction() == Direction.RETURN;
    }

    public synchronized Result canTraverse(Exit exit, Collection<UUID> riders) {
        var connection = connections.get(exit);
        if (connection == null) return Result.INVALID;
        var rejection = eligibility(requireEnvironment(exit.source()), connection.rule(), riders, connection);
        if (rejection != null) return rejection;
        return requireEnvironment(connection.destination()).generation() == Generation.READY
                ? Result.RESOLVED : Result.NOT_READY;
    }

    public synchronized Result traverse(Exit exit, Collection<UUID> riders) {
        var result = canTraverse(exit, riders);
        if (result == Result.RESOLVED) {
            int destination = connections.get(exit).destination();
            riders.forEach(player -> enter(player, destination));
        }
        return result;
    }

    /** Entry and recovery from authoritative world coordinates, including migrated vanilla player data. */
    public synchronized void enter(UUID player, int page) {
        requireEnvironment(page);
        if (outcomes.containsKey(player)) return;
        occupants.put(player, page);
        explored.computeIfAbsent(player, ignored -> new HashSet<>()).add(page);
    }

    /** Voluntary withdrawal preserves exploration history for a later invitation. */
    public synchronized void leave(UUID player) {
        occupants.remove(player);
    }

    public synchronized boolean terminal(UUID player) {
        return outcomes.containsKey(player);
    }

    public synchronized boolean finish(UUID player, Outcome outcome) {
        Objects.requireNonNull(outcome);
        Integer page = occupants.get(player);
        if (page == null || outcome == Outcome.ESCAPED && !registry.get(requireEnvironment(page).definition()).escapeEligible()) {
            return false;
        }
        occupants.remove(player);
        outcomes.put(player, outcome);
        return true;
    }

    public synchronized boolean escapeReservationIntact() {
        if (reservedEscape == null) return false;
        var reserved = registry.get(reservedEscape);
        return !families.contains(reserved.family())
                || environments.values().stream().anyMatch(node -> node.definition().equals(reservedEscape));
    }

    private Environment requireEnvironment(int page) {
        var node = environments.get(page);
        if (node == null) throw new IllegalArgumentException("Unknown environment page " + page);
        return node;
    }

    private static Environment environment(Definition definition, Pocket region, long seed, int depth) {
        return new Environment(region, definition.id(), definition.family(), seed, depth, Generation.ALLOCATED,
                Map.of(), Map.of(), Map.of());
    }

    public enum Generation { ALLOCATED, PREPARING, READY, FAILED }
    public enum Direction { FORWARD, RETURN }
    public enum Outcome { ESCAPED, LOST, ABANDONED }
    public enum Result { RESOLVED, BLOCKED, VISITED_CONFLICT, EXHAUSTED, NO_REGION, NOT_READY, INVALID }

    public record Environment(Pocket region, String definition, String family, long seed, int depth,
                              Generation generation, Map<String, String> objectives,
                              Map<String, String> environmentState, Map<String, String> encounters) {
        public Environment {
            objectives = Map.copyOf(objectives);
            environmentState = Map.copyOf(environmentState);
            encounters = Map.copyOf(encounters);
        }
    }

    public record Exit(int source, String name) {
        public Exit {
            if (source < 0 || Objects.requireNonNull(name).isBlank()) throw new IllegalArgumentException("Invalid exit");
        }
    }
    public record Connection(Exit exit, int destination, Rule rule) {
        public Connection {
            Objects.requireNonNull(exit);
            Objects.requireNonNull(rule);
        }
    }
    public record Rule(String kind, Direction direction, int minimumRiders, int maximumRiders,
                       Map<String, String> prerequisites, Set<String> destinations, boolean escapeRoute) {
        public Rule {
            Objects.requireNonNull(direction);
            if (Objects.requireNonNull(kind).isBlank() || minimumRiders < 1 || maximumRiders < minimumRiders) throw new IllegalArgumentException("Invalid rider limits");
            prerequisites = Map.copyOf(prerequisites);
            destinations = Set.copyOf(destinations);
        }
    }
    public record Decision(Result result, Connection connection, Map<String, String> rejected) {}
    public record State(int schema, long seed, int slot, int nextPage, Map<String, Double> characteristics,
                        List<Environment> environments, List<Connection> connections, Map<UUID, Integer> occupants,
                        Map<UUID, Set<Integer>> explored, Map<UUID, Outcome> outcomes, String reservedEscape) {}
}
