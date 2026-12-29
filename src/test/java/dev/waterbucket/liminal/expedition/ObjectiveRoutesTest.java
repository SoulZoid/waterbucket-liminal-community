package dev.waterbucket.liminal.expedition;

import static org.junit.jupiter.api.Assertions.*;
import dev.waterbucket.liminal.electrical.FreightCircuit;
import java.util.*;
import org.junit.jupiter.api.Test;

class ObjectiveRoutesTest {
    private final EnvironmentRegistry registry = EnvironmentRegistry.builtIn();
    private final ObjectiveRoutes routes = ObjectiveRoutes.load("office_routes", registry.get("meridian_office").objectives());

    @Test void liveFeedCanDropAndRecover() {
        var state = new HashMap<String,String>();
        state.put("main_power", "online");
        for (boolean transformer : List.of(true, false)) for (boolean cable : List.of(true, false))
            for (boolean closed : List.of(true, false)) for (int charge : new int[]{-1, 0, 1, 480}) {
                var relay = FreightCircuit.evaluate(transformer, closed, charge, 11, cable);
                state.put("control_bus", relay.busVolts() >= 20 ? "online" : "offline");
                state.put("freight_feed", relay.powered() ? "online" : "offline");
                assertEquals(transformer && closed && cable || charge > 0, routes.active("electrical", state));
            }
        assertFalse(routes.active("electrical", Map.of("freight_feed","online")));
    }

    @Test void anIsolatedRelayCanLeaveTheSupplyStageLive() {
        var graph = new ExpeditionDirector(registry, 3, new dev.waterbucket.liminal.dimension.Pocket(0, 0),
                "meridian_office", Map.of(), null);
        var isolated = FreightCircuit.evaluate(true, true, -1, 11, true, false);
        assertTrue(isolated.busVolts() >= 20);
        assertFalse(isolated.powered());
        routes.sample(graph, 0, "main_power", true);
        routes.sample(graph, 0, "control_bus", true);
        routes.sample(graph, 0, "freight_feed", false);
        assertFalse(routes.active("electrical", graph.environment(0).objectives()));
        routes.sample(graph, 0, "freight_feed", true);
        assertTrue(routes.active("electrical", graph.environment(0).objectives()));
        routes.sample(graph, 0, "control_bus", false);
        assertFalse(routes.active("electrical", graph.environment(0).objectives()));
        assertThrows(IllegalArgumentException.class, () -> routes.sample(graph, 0, "manifest", true));
        assertFalse(routes.solvable(Set.of("main_power", "control_bus", "isolate", "prime")));
        assertTrue(routes.solvable(Set.of("main_power", "control_bus", "freight_feed")));
        assertTrue(routes.solvable(Set.of("isolate", "prime", "service")));
    }

    @Test void rejectCycleAndDuplicateIds() {
        var stage = new ObjectiveRoutes.Stage("x", List.of("x"), false);
        assertThrows(IllegalArgumentException.class, () -> new ObjectiveRoutes(List.of(
                new ObjectiveRoutes.Route("route", List.of(stage)))));
        var valid = routes.routes().getFirst();
        assertThrows(IllegalArgumentException.class, () -> new ObjectiveRoutes(List.of(valid, valid)));
    }

    @Test void bothFallbacksSurviveEveryInterruptionAndShareTheAnnex() {
        var json = new com.google.gson.Gson();
        int count = Boolean.getBoolean("waterbucket_liminal.expedition_sweep") ? 4096 : 60;
        for (int seed = 0; seed < count; seed++) {
            var graph = new ExpeditionDirector(registry, seed, new dev.waterbucket.liminal.dimension.Pocket(0,0),
                    "meridian_office", Map.of(), null);
            graph.generation(0, ExpeditionDirector.Generation.READY);
            graph.objective(0, "main_power", "online");
            graph.objective(0, "freight_feed", "offline");
            var roster = new ArrayList<UUID>();
            for (int i = 0; i <= seed % 6; i++) {
                var player = new UUID(seed, i);
                roster.add(player);
                graph.enter(player, 0);
            }
            assertFalse(routes.latch(graph, 0, "endorse"));
            assertFalse(routes.latch(graph, 0, "service"));
            var order = new ArrayList<>(routes.routes().subList(1,3));
            if (seed % 2 == 0) Collections.reverse(order);
            var exit = new ExpeditionDirector.Exit(0, "freight_lift");
            var rule = new ExpeditionDirector.Rule("freight_lift", ExpeditionDirector.Direction.FORWARD,
                    1, 6, Map.of("main_power","online"), Set.of("meridian_annex"), false);
            for (var route : order) {
                var steps = new ArrayList<>(route.stages());
                if (route.id().equals("maintenance") && seed % 4 < 2) Collections.swap(steps, 0, 1);
                for (var stage : steps) {
                    assertFalse(routes.active(route.id(), graph.environment(0).objectives()));
                    assertTrue(routes.latch(graph, 0, stage.id()));
                    assertFalse(routes.latch(graph, 0, stage.id()));
                    graph = new ExpeditionDirector(registry, json.fromJson(json.toJson(graph.snapshot()), ExpeditionDirector.State.class));
                }
                assertTrue(routes.active(route.id(), graph.environment(0).objectives()));
                assertTrue(routes.ready(graph.environment(0).objectives()));
                assertEquals(ExpeditionDirector.Result.RESOLVED, graph.allocate(exit, rule, roster, p -> false, true).result());
                assertEquals(2, graph.snapshot().environments().size());
            }
        }
    }

    @Test void racingReadersCanOnlyLatchOnce() {
        var graph = new ExpeditionDirector(registry, 42, new dev.waterbucket.liminal.dimension.Pocket(0,0),
                "meridian_office", Map.of(), null);
        assertEquals(1, java.util.stream.IntStream.range(0,64).parallel()
                .filter(i -> routes.latch(graph, 0, "manifest")).count());
    }
}
