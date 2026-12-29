package dev.waterbucket.liminal.expedition;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.expedition.EnvironmentRegistry.Definition;
import dev.waterbucket.liminal.expedition.ExpeditionDirector.Direction;
import dev.waterbucket.liminal.expedition.ExpeditionDirector.Exit;
import dev.waterbucket.liminal.expedition.ExpeditionDirector.Generation;
import dev.waterbucket.liminal.expedition.ExpeditionDirector.Outcome;
import dev.waterbucket.liminal.expedition.ExpeditionDirector.Result;
import dev.waterbucket.liminal.expedition.ExpeditionDirector.Rule;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class ExpeditionDirectorTest {
    private static final UUID FIRST = new UUID(0, 1);
    private static final UUID SECOND = new UUID(0, 2);
    private static final EnvironmentRegistry.Footprint FOOTPRINT = new EnvironmentRegistry.Footprint(16, 16, 128);

    private static Definition definition(String id, String family, boolean escape) {
        return new Definition(id, family, "test_only", FOOTPRINT, 1, id.equals("root"), escape,
                List.of("circuit"), List.of("passage"), Map.of(), Map.of("quiet", .5));
    }

    private static EnvironmentRegistry registry() {
        return new EnvironmentRegistry(List.of(definition("root", "root", false), definition("east", "east", false),
                definition("west", "west", false), definition("west_variant", "west", false),
                definition("exit", "escape", true)));
    }

    private static ExpeditionDirector graph(EnvironmentRegistry registry, long seed, int slot) {
        var graph = new ExpeditionDirector(registry, seed, new Pocket(slot, 0), "root", Map.of("quiet", .6), "exit");
        graph.generation(0, Generation.READY);
        graph.enter(FIRST, 0);
        graph.enter(SECOND, 0);
        return graph;
    }

    private static Rule forward(String... destinations) {
        return new Rule("passage", Direction.FORWARD, 1, 6, Map.of(), Set.of(destinations), false);
    }

    private static int prepare(ExpeditionDirector graph, Exit exit, Rule rule, UUID player) {
        var decision = graph.allocate(exit, rule, List.of(player), ignored -> false, true);
        assertEquals(Result.RESOLVED, decision.result());
        int page = decision.connection().destination();
        assertEquals(Generation.ALLOCATED, graph.environment(page).generation());
        assertEquals(Result.NOT_READY, graph.traverse(exit, List.of(player)));
        graph.generation(page, Generation.READY);
        return page;
    }

    @Test
    void branchesIndependentlyAndConvergesOnlyForUnexploredRiders() {
        var graph = graph(registry(), 42, 0);
        var east = new Exit(0, "east");
        var west = new Exit(0, "west");
        int eastPage = prepare(graph, east, forward("east"), FIRST);
        int westPage = prepare(graph, west, forward("west"), SECOND);
        assertEquals(Result.RESOLVED, graph.traverse(east, List.of(FIRST)));
        assertEquals(0, graph.location(SECOND));
        assertEquals(Result.RESOLVED, graph.traverse(west, List.of(SECOND)));

        var converge = new Exit(westPage, "converge");
        assertEquals(Result.RESOLVED, graph.connect(converge, eastPage, forward(), List.of(SECOND)));
        assertEquals(Result.RESOLVED, graph.traverse(converge, List.of(SECOND)));
        var back = new Exit(eastPage, "return");
        var returnRule = new Rule("passage", Direction.RETURN, 1, 6, Map.of(), Set.of(), false);
        assertEquals(Result.RESOLVED, graph.connect(back, westPage, returnRule, List.of(SECOND)));
        assertEquals(Result.VISITED_CONFLICT, graph.traverse(back, List.of(FIRST, SECOND)));
        assertEquals(Result.RESOLVED, graph.traverse(back, List.of(SECOND)));
        assertEquals(Result.VISITED_CONFLICT, graph.traverse(converge, List.of(SECOND)));
        assertEquals(eastPage, graph.location(FIRST));
        assertEquals(westPage, graph.location(SECOND));
    }

    @Test
    void concurrentAllocationIsIdempotentAndNeverDuplicatesFamilies() throws Exception {
        var graph = graph(registry(), 42, 0);
        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            var gate = new CyclicBarrier(24);
            var tasks = new ArrayList<java.util.concurrent.Future<ExpeditionDirector.Decision>>();
            for (int index = 0; index < 24; index++) {
                var exit = new Exit(0, "route" + index % 3);
                tasks.add(threads.submit(() -> {
                    gate.await();
                    return graph.allocate(exit, forward("west", "west_variant"), List.of(FIRST), ignored -> false, true);
                }));
            }
            var connections = new HashSet<>();
            int successes = 0;
            for (var task : tasks) {
                var result = task.get(5, java.util.concurrent.TimeUnit.SECONDS);
                if (result.result() == Result.RESOLVED) {
                    successes++;
                    connections.add(result.connection());
                } else {
                    assertEquals(Result.EXHAUSTED, result.result());
                    assertEquals("family allocated", result.rejected().get("west"));
                }
            }
            assertEquals(8, successes);
            assertEquals(1, connections.size());
            assertEquals(2, graph.snapshot().environments().size());
        }
    }

    @Test
    void conditionalObjectiveRoutesAndInterruptedPreparationSurviveSerialization() {
        var registry = registry();
        var graph = graph(registry, 42, 1);
        var route = new Exit(0, "route");
        var rule = new Rule("door", Direction.FORWARD, 2, 2, Map.of("circuit", "isolated"), Set.of("west"), false);
        assertEquals(Result.BLOCKED, graph.allocate(route, rule, List.of(FIRST, SECOND), ignored -> false, true).result());
        assertTrue(graph.advanceObjective(0, "circuit", null, "tested", Map.of(), Map.of()));
        assertTrue(graph.advanceObjective(0, "circuit", "tested", "isolated", Map.of(), Map.of("lights", "off")));
        assertFalse(graph.advanceObjective(0, "circuit", "tested", "overloaded", Map.of(), Map.of()));
        assertEquals("off", graph.environment(0).environmentState().get("lights"));
        assertEquals(Result.BLOCKED, graph.allocate(route, rule, List.of(FIRST), ignored -> false, true).result());
        var people = List.of(FIRST, SECOND);
        var decision = graph.allocate(route, rule, people, pocket -> pocket.page() == 1, true);
        assertEquals(Result.RESOLVED, decision.result());
        int page = decision.connection().destination();
        assertEquals(2, page);
        assertEquals("west", graph.environment(page).definition());
        graph.generation(page, Generation.PREPARING);

        var json = new Gson();
        var saved = graph.snapshot();
        var restored = new ExpeditionDirector(registry, json.fromJson(json.toJson(saved), ExpeditionDirector.State.class));
        assertEquals(saved, restored.snapshot());
        assertEquals(Result.NOT_READY, restored.traverse(route, people));
        restored.generation(page, Generation.FAILED);
        assertEquals(decision.connection(), restored.allocate(route, rule, people, ignored -> false, true).connection());
        restored.generation(page, Generation.READY);
        graph.objective(0, "circuit", "overloaded");
        assertEquals(Result.BLOCKED, graph.canTraverse(route, people));
        assertEquals(Result.RESOLVED, restored.traverse(route, people));
    }

    @Test
    void mutuallyExclusiveObjectiveOutcomesLeadToDifferentEnvironments() {
        var registry = registry();
        var isolate = new Exit(0, "isolate");
        var reroute = new Exit(0, "reroute");
        var isolated = new Rule("stairwell", Direction.FORWARD, 1, 6, Map.of("circuit", "isolated"), Set.of("east"), false);
        var rerouted = new Rule("maintenance_door", Direction.FORWARD, 1, 6, Map.of("circuit", "rerouted"), Set.of("west"), false);
        var first = graph(registry, 42, 0);
        var second = graph(registry, 42, 1);
        assertTrue(first.advanceObjective(0, "circuit", null, "isolated", Map.of(), Map.of()));
        assertTrue(second.advanceObjective(0, "circuit", null, "rerouted", Map.of(), Map.of()));
        assertEquals(Result.BLOCKED, first.allocate(reroute, rerouted, List.of(FIRST), ignored -> false, false).result());
        assertEquals(Result.BLOCKED, second.allocate(isolate, isolated, List.of(FIRST), ignored -> false, false).result());
        assertEquals("east", first.environment(prepare(first, isolate, isolated, FIRST)).definition());
        assertEquals("west", second.environment(prepare(second, reroute, rerouted, FIRST)).definition());
    }

    @Test
    void reservesEscapeAndSupportsPartialAndFullOutcomes() {
        var graph = graph(registry(), 42, 0);
        assertTrue(graph.escapeReservationIntact());
        assertEquals(Result.EXHAUSTED, graph.allocate(new Exit(0, "diversion"), forward("exit"),
                List.of(FIRST), ignored -> false, true).result());
        assertFalse(graph.finish(FIRST, Outcome.ESCAPED));
        var exit = new Exit(0, "escape");
        prepare(graph, exit, new Rule("escape", Direction.FORWARD, 1, 6, Map.of(), Set.of(), true), FIRST);
        assertEquals(Result.RESOLVED, graph.traverse(exit, List.of(FIRST)));
        assertTrue(graph.finish(FIRST, Outcome.ESCAPED));
        assertEquals(Map.of(FIRST, Outcome.ESCAPED), graph.snapshot().outcomes());
        assertEquals(0, graph.location(SECOND));
        assertEquals(Result.RESOLVED, graph.traverse(exit, List.of(SECOND)));
        assertTrue(graph.finish(SECOND, Outcome.ESCAPED));
        assertEquals(Map.of(FIRST, Outcome.ESCAPED, SECOND, Outcome.ESCAPED), graph.snapshot().outcomes());
    }

    @Test
    void officeCannotReallocateItselfAcrossDedicatedRegions() {
        var registry = EnvironmentRegistry.builtIn();
        for (int slot = 0; slot < Pocket.SLOTS; slot++) {
            var location = new Pocket(slot, 0);
            var graph = new ExpeditionDirector(registry, 42, location, "meridian_office", Map.of(), null);
            graph.enter(FIRST, 0);
            var decision = graph.allocate(new Exit(0, "freight_lift"), forward("meridian_office"), List.of(FIRST), ignored -> false, true);
            assertEquals(Result.EXHAUSTED, decision.result());
            assertEquals("family allocated", decision.rejected().get("meridian_office"));
            assertEquals(location, graph.environment(0).region());
            assertEquals(slot, graph.snapshot().slot());
        }
    }

    @Test
    void simulatesThousandsOfLazyGraphs() {
        var definitions = new ArrayList<Definition>();
        definitions.add(definition("root", "root", false));
        definitions.add(definition("exit", "escape", true));
        for (int index = 0; index < 320; index++) {
            definitions.add(definition("environment_" + index, "family_" + index / 2, false));
        }
        var registry = new EnvironmentRegistry(definitions);
        int expeditions = 2000;
        int allocated = 0;
        int maximum = 0;
        int minimum = Integer.MAX_VALUE;
        int uniquenessViolations = 0;
        int escapeFailures = 0;
        var runtime = Runtime.getRuntime();
        long initialHeap = runtime.totalMemory() - runtime.freeMemory();
        long peakSampledHeap = initialHeap;
        long started = System.nanoTime();
        for (int index = 0; index < expeditions; index++) {
            var graph = graph(registry, index, index % Pocket.SLOTS);
            simulate(graph, index);
            var state = graph.snapshot();
            int size = state.environments().size();
            allocated += size;
            maximum = Math.max(maximum, size);
            minimum = Math.min(minimum, size);
            if (state.environments().stream().map(ExpeditionDirector.Environment::family).distinct().count() != size) {
                uniquenessViolations++;
            }
            if (!graph.escapeReservationIntact() || state.outcomes().get(FIRST) != Outcome.ESCAPED) escapeFailures++;
            if (index % 100 == 0) {
                var rerun = graph(registry, index, index % Pocket.SLOTS);
                simulate(rerun, index);
                assertEquals(state, rerun.snapshot());
            }
            peakSampledHeap = Math.max(peakSampledHeap, runtime.totalMemory() - runtime.freeMemory());
        }
        double seconds = (System.nanoTime() - started) / 1e9;
        System.out.printf(java.util.Locale.ROOT,
                "Director simulation: %d definitions, %d expeditions, %d nodes, min=%d max=%d mean=%.1f, "
                        + "uniqueness violations=%d escape failures=%d time=%.3fs max sampled used heap=%.1f MiB "
                        + "(initial %.1f MiB)%n", definitions.size(), expeditions, allocated, minimum, maximum,
                (double) allocated / expeditions, uniquenessViolations, escapeFailures, seconds,
                peakSampledHeap / 1048576.0, initialHeap / 1048576.0);
        assertEquals(0, uniquenessViolations);
        assertEquals(0, escapeFailures);
    }

    private static void simulate(ExpeditionDirector graph, int seed) {
        var escape = new Exit(0, "planned escape");
        var escapeRule = new Rule("escape", Direction.FORWARD, 1, 6, Map.of(), Set.of(), true);
        assertEquals(Result.RESOLVED, graph.checkReservedEscape(escape, escapeRule, List.of(FIRST, SECOND), ignored -> false));
        for (int branch = 0; branch < 2; branch++) {
            UUID player = branch == 0 ? FIRST : SECOND;
            int page = 0;
            for (int step = 0; step < 12 + seed % 25; step++) {
                var exit = new Exit(page, "branch_" + branch);
                int next = prepare(graph, exit, forward(), player);
                var back = new Exit(next, "return");
                assertEquals(Result.RESOLVED, graph.traverse(exit, List.of(player)));
                assertEquals(Result.RESOLVED, graph.connect(back, page,
                        new Rule("stairs", Direction.RETURN, 1, 6, Map.of(), Set.of(), false), List.of(player)));
                page = next;
            }
            while (page != 0) {
                assertEquals(Result.RESOLVED, graph.traverse(new Exit(page, "return"), List.of(player)));
                page = graph.location(player);
            }
        }
        prepare(graph, escape, escapeRule, FIRST);
        for (UUID player : List.of(FIRST, SECOND)) {
            assertEquals(Result.RESOLVED, graph.traverse(escape, List.of(player)));
            assertTrue(graph.finish(player, Outcome.ESCAPED));
        }
    }
}
