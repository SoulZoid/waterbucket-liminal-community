package dev.waterbucket.liminal.audio;

import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.generation.Architect;
import dev.waterbucket.liminal.generation.FloorPlan;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** One floor's immutable geometry and revision-scoped routes. Main-thread owned. */
public final class AcousticGraph {
    public record Perception(Vec3 arrival, float gain, float brightness, float length,
                             RoomAcoustics room, boolean routed) {}
    private record Link(int a, int b, double length, BlockPos probe) {
        int other(int node) { return a == node ? b : a; }
    }
    private record Visit(int node, double cost) {}
    private record Route(double cost, double distance, double gain, double brightness, int first) {}
    private final List<Vec3> nodes = new ArrayList<>();
    private final List<Link> links = new ArrayList<>();
    private final List<List<Integer>> adjacency = new ArrayList<>();
    private final FloorPlan plan;
    private final Pocket pocket;
    private final RoomAcoustics[] profiles;
    private final AcousticMaterial[] transmission;
    private final Route[][] cache;
    private final int[][] index = new int[Architect.X_SIZE][Architect.Z_SIZE];
    private long sampledTick = Long.MIN_VALUE;
    private int revision;

    public AcousticGraph(Pocket pocket, FloorPlan plan) {
        this.pocket = pocket;
        this.plan = plan;
        profiles = new RoomAcoustics[plan.rooms().size()];
        for (var room : plan.rooms()) {
            addNode(point(room.x(), room.z()));
            profiles[room.id()] = RoomAcoustics.forRoom(plan, room);
        }
        for (var passage : plan.passages()) build(passage);
        transmission = new AcousticMaterial[links.size()];
        Arrays.fill(transmission, AcousticMaterial.OPEN);
        cache = new Route[nodes.size()][];
        for (int x = 0; x < index.length; x++) {
            for (int z = 0; z < index[x].length; z++) {
                double best = Double.POSITIVE_INFINITY;
                for (int i = 0; i < nodes.size(); i++) {
                    Vec3 node = nodes.get(i);
                    double distance = Math.abs(node.x - pocket.x() - x - .5)
                            + Math.abs(node.z - pocket.z() - z - .5);
                    if (distance < best) {
                        best = distance;
                        index[x][z] = i;
                    }
                }
            }
        }
        for (var room : plan.rooms()) {
            for (int x = Math.max(0, room.left() + 1); x < Math.min(index.length, room.right()); x++) {
                for (int z = Math.max(0, room.north() + 1); z < Math.min(index[x].length, room.south()); z++) {
                    index[x][z] = room.id();
                }
            }
        }
    }

    private Vec3 point(int x, int z) {
        return new Vec3(pocket.x() + x + .5, Pocket.BASE_Y + 1.4, pocket.z() + z + .5);
    }

    private int addNode(Vec3 position) {
        nodes.add(position);
        adjacency.add(new ArrayList<>());
        return nodes.size() - 1;
    }

    private void link(int a, int b, BlockPos probe) {
        int id = links.size();
        links.add(new Link(a, b, nodes.get(a).distanceTo(nodes.get(b)), probe));
        adjacency.get(a).add(id);
        adjacency.get(b).add(id);
    }

    private void build(FloorPlan.Passage passage) {
        var a = plan.rooms().get(passage.a());
        var b = plan.rooms().get(passage.b());
        if (plan.architecture() != null) {
            var ap = plan.architecture().primary(a.id());
            var bp = plan.architecture().primary(b.id());
            Vec3 entry = point(ap.x(), ap.z()), exit = point(bp.x(), bp.z());
            int first = addNode(entry), last = addNode(exit);
            int near = addNode(point(ap.x(), passage.bend())), far = addNode(point(bp.x(), passage.bend()));
            link(a.id(), first, BlockPos.containing(entry));
            link(first, near, BlockPos.containing(entry.lerp(nodes.get(near), .5)));
            link(near, far, BlockPos.containing(nodes.get(near).lerp(nodes.get(far), .5)));
            link(far, last, BlockPos.containing(exit.lerp(nodes.get(far), .5)));
            link(last, b.id(), BlockPos.containing(exit));
            return;
        }
        boolean eastWest = passage.b() - passage.a() == 1;
        Vec3 entry = eastWest ? point(a.right(), a.z()) : point(a.x(), a.south());
        Vec3 exit = eastWest ? point(b.left(), b.z()) : point(b.x(), b.north());
        int first = addNode(entry);
        int last = addNode(exit);
        link(a.id(), first, BlockPos.containing(entry));
        if (passage.bend() < 0) {
            link(first, last, BlockPos.containing(entry.lerp(exit, .5)));
        } else {
            int bend = passage.bend();
            int near = addNode(eastWest ? point(bend, a.z()) : point(a.x(), bend));
            int far = addNode(eastWest ? point(bend, b.z()) : point(b.x(), bend));
            link(first, near, BlockPos.containing(entry.lerp(nodes.get(near), .5)));
            link(near, far, BlockPos.containing(nodes.get(near).lerp(nodes.get(far), .5)));
            link(far, last, BlockPos.containing(nodes.get(far).lerp(exit, .5)));
        }
        link(last, b.id(), BlockPos.containing(exit));
    }

    public int revision() { return revision; }
    public int portalCount() { return links.size(); }
    public List<BlockPos> probes() { return links.stream().map(Link::probe).toList(); }

    public void refresh(long tick, Function<BlockPos, AcousticMaterial> sample) {
        if (sampledTick == tick) return;
        sampledTick = tick;
        boolean dirty = false;
        for (int i = 0; i < links.size(); i++) {
            AcousticMaterial material = sample.apply(links.get(i).probe());
            if (transmission[i] == material) continue;
            transmission[i] = material;
            dirty = true;
        }
        if (dirty) {
            revision++;
            Arrays.fill(cache, null);
        }
    }

    private int anchor(Vec3 point) {
        int x = (int) Math.floor(point.x - pocket.x()), z = (int) Math.floor(point.z - pocket.z());
        return x >= 0 && x < index.length && z >= 0 && z < index[x].length ? index[x][z] : -1;
    }

    public RoomAcoustics profile(Vec3 point) {
        int node = anchor(point);
        if (node >= 0 && node < profiles.length) return profiles[node];
        return new RoomAcoustics("CORRIDOR", 1.1f, .18f, 36);
    }

    /** Direct transmission and the strongest corridor route contribute to the received signal. */
    public Perception hear(Vec3 listener, Vec3 source, AcousticMaterial direct, float intensity) {
        int from = anchor(listener), to = anchor(source);
        double distance = listener.distanceTo(source);
        RoomAcoustics room = profile(listener);
        double clear = intensity * direct.gain * falloff(distance);
        if (from < 0 || to < 0 || from == to || direct == AcousticMaterial.OPEN) {
            return new Perception(source, (float) clear, (float) direct.brightness, (float) distance, room, false);
        }
        Route route = routes(from)[to];
        if (route == null) {
            return new Perception(source, (float) clear, (float) direct.brightness, (float) distance, room, false);
        }
        double length = listener.distanceTo(nodes.get(from)) + route.distance + nodes.get(to).distanceTo(source);
        double path = intensity * route.gain * falloff(length) * .79;
        double sum = clear + path;
        double mix = sum == 0 ? 0 : path / sum;
        Vec3 arrival = source.lerp(nodes.get(route.first).add(0, listener.y - Pocket.BASE_Y - 1.4, 0), mix);
        return new Perception(arrival, (float) Math.hypot(clear, path),
                (float) (direct.brightness + (route.brightness - direct.brightness) * mix),
                (float) (distance + (length - distance) * mix), room, path > clear);
    }

    private static double falloff(double distance) {
        double scaled = distance / 9;
        return 1 / (1 + scaled * scaled);
    }

    private Route[] routes(int from) {
        if (cache[from] != null) return cache[from];
        Route[] result = new Route[nodes.size()];
        result[from] = new Route(0, 0, 1, 1, from);
        var queue = new PriorityQueue<Visit>(Comparator.comparingDouble(Visit::cost));
        queue.add(new Visit(from, 0));
        while (!queue.isEmpty()) {
            var visit = queue.remove();
            var prior = result[visit.node];
            if (visit.cost > prior.cost) continue;
            for (int edge : adjacency.get(visit.node)) {
                var material = transmission[edge];
                if (material.gain == 0) continue;
                var link = links.get(edge);
                int next = link.other(visit.node);
                double cost = prior.cost + link.length + 16 * -Math.log(material.gain);
                if (result[next] != null && result[next].cost <= cost) continue;
                result[next] = new Route(cost, prior.distance + link.length, prior.gain * material.gain,
                        prior.brightness * material.brightness * .91, visit.node == from ? next : prior.first);
                queue.add(new Visit(next, cost));
            }
        }
        return cache[from] = result;
    }
}
