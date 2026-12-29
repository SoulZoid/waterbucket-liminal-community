package dev.waterbucket.liminal.expedition;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.expedition.ExpeditionDirector.Direction;
import dev.waterbucket.liminal.expedition.ExpeditionDirector.Exit;
import dev.waterbucket.liminal.expedition.ExpeditionDirector.Generation;
import dev.waterbucket.liminal.expedition.ExpeditionDirector.Result;
import dev.waterbucket.liminal.expedition.ExpeditionDirector.Rule;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class OfficeFreightTest {
    private static final Exit OUT = new Exit(0, "freight_lift");
    private static final Rule FORWARD = new Rule("freight_lift", Direction.FORWARD, 1, 6,
            Map.of("main_power", "online", "freight_feed", "online"), Set.of("meridian_annex"), false);
    private static final Rule RETURN = new Rule("freight_lift", Direction.RETURN, 1, 6,
            Map.of("main_power", "online"), Set.of(), false);

    @Test
    void feedUnlocksOneSharedLandingForSeparatedRidersAcrossRestart() {
        var registry = EnvironmentRegistry.builtIn();
        var json = new Gson();
        var roster = IntStream.range(0, 6).mapToObj(i -> new UUID(0, i + 1)).toList();
        int count = Boolean.getBoolean("waterbucket_liminal.expedition_sweep") ? 4096 : 60;
        for (int seed = 0; seed < count; seed++) {
            var group = roster.subList(0, 1 + seed % roster.size());
            var root = new Pocket(seed % Pocket.SLOTS, 0);
            var graph = new ExpeditionDirector(registry, seed, root, "meridian_office", Map.of(), null);
            graph.generation(0, Generation.READY);
            for (var rider : group) graph.enter(rider, 0);
            graph.objective(0, "main_power", "online");
            assertEquals(Result.BLOCKED, graph.allocate(OUT, FORWARD, group, p -> false, true).result());
            assertEquals(1, graph.snapshot().environments().size());
            graph.objective(0, "freight_feed", "online");
            int split = 1 + (seed / roster.size()) % group.size();
            var first = group.subList(0, split);
            var later = group.subList(split, group.size());
            assertEquals(Result.BLOCKED, graph.allocate(OUT, FORWARD, List.of(), p -> false, false).result());
            var departure = graph.allocate(OUT, FORWARD, first, p -> false, true);
            assertEquals(Result.RESOLVED, departure.result());
            int page = departure.connection().destination();
            assertEquals("meridian_annex", graph.environment(page).definition());
            assertEquals("commercial_office", registry.get("meridian_annex").generator());
            assertFalse(registry.get("meridian_annex").escapeEligible());
            assertEquals(Result.NOT_READY, graph.traverse(OUT, first));
            graph.generation(page, Generation.READY);
            graph.objective(page, "main_power", "online");
            assertEquals(Result.RESOLVED, graph.traverse(OUT, first));
            var back = new Exit(page, "freight_return");
            assertEquals(Result.RESOLVED, graph.connect(back, 0, RETURN, first));
            var saved = graph.snapshot();
            var restored = new ExpeditionDirector(registry, json.fromJson(json.toJson(saved), ExpeditionDirector.State.class));
            assertEquals(saved, restored.snapshot());
            if (!later.isEmpty()) {
                assertEquals(Result.BLOCKED, restored.canTraverse(back, group));
                for (var rider : later) assertEquals(0, restored.location(rider));
                assertEquals(departure.connection(), restored.allocate(OUT, FORWARD, later, p -> true, true).connection());
                assertEquals(Result.RESOLVED, restored.traverse(OUT, later));
            }
            assertEquals(Result.RESOLVED, restored.traverse(back, group));
            for (var rider : group) assertEquals(0, restored.location(rider));
            // A returning rider must be able to catch up to a teammate again.
            restored.objective(0, "freight_feed", "offline");
            assertEquals(Result.BLOCKED, restored.canTraverse(OUT, group));
            restored.objective(0, "freight_feed", "online");
            assertEquals(departure.connection(), restored.allocate(OUT, FORWARD, first, p -> true, true).connection());
            assertEquals(Result.RESOLVED, restored.traverse(OUT, first));
            for (var rider : later) assertEquals(0, restored.location(rider));
            if (!later.isEmpty()) assertEquals(Result.RESOLVED, restored.traverse(OUT, later));
            for (var rider : group) assertEquals(page, restored.location(rider));
            assertEquals(2, restored.snapshot().environments().size());
            assertTrue(restored.snapshot().outcomes().isEmpty());
        }
    }
}
