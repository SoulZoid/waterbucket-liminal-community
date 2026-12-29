package dev.waterbucket.liminal.expedition;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** One file per connection. Live sensors may fall out of readiness. Physical actions latch once. */
public record ObjectiveRoutes(List<Route> routes) {
    public enum Status { BLOCKED, AVAILABLE, COMPLETE }
    public record Stage(String id, List<String> after, boolean sensor) {
        public Stage { after = List.copyOf(after); }
    }
    public record Route(String id, List<Stage> stages) {
        public Route { stages = List.copyOf(stages); }
    }

    public ObjectiveRoutes {
        routes = List.copyOf(routes);
        var keys = new HashSet<String>();
        if (routes.isEmpty()) throw new IllegalArgumentException("Missing route");
        for (var route : routes) {
            if (!keys.add(route.id) || route.stages.isEmpty()) throw new IllegalArgumentException(route.id);
            // Authors specify topological order. Independent siblings may be played in either order.
            var earlier = new HashSet<String>();
            for (var stage : route.stages) {
                if (!keys.add(stage.id) || !earlier.containsAll(stage.after)) throw new IllegalArgumentException(stage.id);
                earlier.add(stage.id);
            }
        }
    }

    public static ObjectiveRoutes load(String name, Collection<String> allowed) {
        try (var stream = Objects.requireNonNull(ObjectiveRoutes.class.getResourceAsStream(
                "/data/waterbucket_liminal/expedition/" + name + ".json"));
             var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            var result = new Gson().fromJson(reader, ObjectiveRoutes.class);
            for (var route : result.routes) for (var stage : route.stages) {
                if (!allowed.contains(stage.id)) throw new IllegalArgumentException(stage.id);
            }
            return result;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    public boolean active(String route, Map<String,String> state) {
        return routes.stream().filter(r -> r.id.equals(route)).anyMatch(r ->
                r.stages.stream().allMatch(s -> "online".equals(state.get(s.id))));
    }

    public boolean ready(Map<String,String> state) {
        return routes.stream().anyMatch(route -> route.stages.stream()
                .allMatch(stage -> "online".equals(state.get(stage.id))));
    }

    public Status status(String id, Map<String, String> state) {
        var stage = stage(id);
        if (stage.sensor) throw new IllegalArgumentException("Sensor is not an actuator: " + id);
        if ("online".equals(state.get(id))) return Status.COMPLETE;
        return stage.after.stream().allMatch(prior -> "online".equals(state.get(prior)))
                ? Status.AVAILABLE : Status.BLOCKED;
    }

    public void sample(ExpeditionDirector graph, int page, String id, boolean active) {
        if (!stage(id).sensor) throw new IllegalArgumentException("Actuator is not a sensor: " + id);
        String next = active ? "online" : "offline";
        var previous = graph.environment(page).objectives().get(id);
        if (!next.equals(previous)) graph.advanceObjective(page, id, previous, next, Map.of(), Map.of());
    }

    /** Checks whether the supplied physical stage capabilities can complete any route. */
    public boolean solvable(Set<String> available) {
        for (var route : routes) {
            var reachable = new HashSet<String>();
            for (var stage : route.stages) {
                if (available.contains(stage.id) && reachable.containsAll(stage.after)) reachable.add(stage.id);
            }
            if (reachable.size() == route.stages.size()) return true;
        }
        return false;
    }

    private Stage stage(String id) {
        return routes.stream().flatMap(route -> route.stages.stream())
                .filter(stage -> stage.id.equals(id)).findFirst().orElseThrow();
    }

    public boolean latch(ExpeditionDirector graph, int page, String id) {
        var stage = stage(id);
        if (stage.sensor) throw new IllegalArgumentException("Sensor is not an actuator: " + id);
        var required = new HashMap<String,String>();
        for (String prior : stage.after) required.put(prior, "online");
        return graph.advanceObjective(page, stage.id, null, "online", required, Map.of());
    }
}
