package dev.waterbucket.liminal.client.rendering;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import net.minecraft.client.renderer.block.model.BakedQuad;

/** Rejoins imported rectangles for the subdivided flashlight pass when their diagonal is redundant. */
final class PlanarReceivers {
    private PlanarReceivers() {}

    static List<BakedQuad> join(List<BakedQuad> source) {
        var output = new ArrayList<BakedQuad>(source.size());
        var edges = new HashMap<Edge, Integer>();
        for (var triangle : source) {
            var data = triangle.vertices();
            if (!Vertex.at(data, 2).equals(Vertex.at(data, 3))) {
                output.add(triangle);
                continue;
            }
            Integer joined = null;
            for (int corner = 0; corner < 3 && joined == null; corner++) {
                var edge = Edge.at(data, corner);
                Integer index = edges.get(edge.reverse());
                if (index == null) continue;
                var other = output.get(index);
                if (other.sprite() != triangle.sprite() || other.lightEmission() != triangle.lightEmission()) continue;
                for (int candidate = 0; candidate < 3; candidate++) {
                    if (!Edge.at(other.vertices(), candidate).equals(edge.reverse())) continue;
                    var rectangle = combine(triangle, corner, other, candidate);
                    if (rectangle == null) break;
                    for (int j = 0; j < 3; j++) edges.remove(Edge.at(other.vertices(), j), index);
                    output.set(index, rectangle);
                    joined = index;
                    break;
                }
            }
            if (joined == null) {
                for (int edge = 0; edge < 3; edge++) edges.putIfAbsent(Edge.at(data, edge), output.size());
                output.add(triangle);
            }
        }
        return List.copyOf(output);
    }

    private static BakedQuad combine(BakedQuad first, int firstEdge, BakedQuad second, int secondEdge) {
        int[] a = first.vertices(), b = second.vertices();
        int one = (firstEdge + 2) % 3, two = (secondEdge + 2) % 3;
        int[] quad = new int[32];
        System.arraycopy(a, one * 8, quad, 0, 8);
        System.arraycopy(a, firstEdge * 8, quad, 8, 8);
        System.arraycopy(b, two * 8, quad, 16, 8);
        System.arraycopy(a, ((firstEdge + 1) % 3) * 8, quad, 24, 8);
        // A shared edge also occurs at bevels. Require affine position and UV coordinates
        // and leave smooth or split-normal surfaces as triangles.
        for (int component : new int[]{0, 1, 2, 4, 5}) {
            double difference = (double) Float.intBitsToFloat(quad[component])
                    + Float.intBitsToFloat(quad[16 + component]) - Float.intBitsToFloat(quad[8 + component])
                    - Float.intBitsToFloat(quad[24 + component]);
            if (Math.abs(difference) > .00002) return null;
        }
        if (quad[7] != quad[15] || quad[7] != quad[23] || quad[7] != quad[31]) return null;
        return new BakedQuad(quad, first.tintIndex(), first.direction(), first.sprite(),
                first.shade(), first.lightEmission());
    }

    private record Edge(Vertex from, Vertex to) {
        static Edge at(int[] quad, int corner) {
            return new Edge(Vertex.at(quad, corner), Vertex.at(quad, (corner + 1) % 3));
        }

        Edge reverse() { return new Edge(to, from); }
    }

    private record Vertex(int x, int y, int z, int color, int u, int v, int normal) {
        static Vertex at(int[] quad, int corner) {
            int i = corner * 8;
            return new Vertex(quad[i], quad[i + 1], quad[i + 2], quad[i + 3],
                    quad[i + 4], quad[i + 5], quad[i + 7]);
        }
    }
}
