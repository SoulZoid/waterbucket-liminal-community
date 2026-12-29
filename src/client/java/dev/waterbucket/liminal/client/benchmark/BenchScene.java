package dev.waterbucket.liminal.client.benchmark;

import dev.waterbucket.liminal.benchmark.Benchmark;
import dev.waterbucket.liminal.generation.ArchitecturalProfiles;
import dev.waterbucket.liminal.generation.NativeRoom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.List;

final class BenchScene {
    enum Material {
        CERAMIC(.94f, 1, 1), FLOOR(.72f, .77f, .76f),
        CONCRETE(.88f, .88f, .84f), ARCH(.69f, .82f, .80f),
        RAIL(.90f, .91f, .89f), STRIPE(1, .76f, .31f),
        PLASTER(1, 1, 1), CARPET(1, 1, 1),
        FRAME(.75f, .75f, .75f), PRINT(1, 1, 1), PRINT_COOL(1, 1, 1),
        LAMP(1, 1, 1), HALO(1, 1, 1), WATER(1, 1, 1);
        final float r, g, b;

        boolean usesAtlas() { return this != WATER && this != HALO; }
        float atlasU(float u) { return ((ordinal() % 4) * 128 + 4.5f + u * 119) / 512; }
        float atlasV(float v) { return ((ordinal() / 4) * 128 + 4.5f + v * 119) / 512; }
        Material(float r, float g, float b) {
            this.r = r;
            this.g = g;
            this.b = b;
        }
    }

    record Point(float x, float y, float z, int waterIndex) {}
    record Quad(Material material, Point a, Point b, Point c, Point d, float shade, float uMin, float uMax,
                float centerX, float centerY, float centerZ, double radius) {
        Quad(Material material, Point a, Point b, Point c, Point d, float shade, float uMin, float uMax) {
            this(material, a, b, c, d, shade, uMin, uMax, center(a.x(), b.x(), c.x(), d.x()),
                    center(a.y(), b.y(), c.y(), d.y()), center(a.z(), b.z(), c.z(), d.z()),
                    radius(a, b, c, d));
        }

        private static float center(float a, float b, float c, float d) {
            return (Math.min(Math.min(a, b), Math.min(c, d)) + Math.max(Math.max(a, b), Math.max(c, d))) * .5f;
        }

        private static double radius(Point a, Point b, Point c, Point d) {
            double x = extent(a.x(), b.x(), c.x(), d.x());
            double y = extent(a.y(), b.y(), c.y(), d.y());
            double z = extent(a.z(), b.z(), c.z(), d.z());
            return Math.sqrt(x * x + y * y + z * z) * .5;
        }

        private static float extent(float a, float b, float c, float d) {
            return Math.max(Math.max(a, b), Math.max(c, d)) - Math.min(Math.min(a, b), Math.min(c, d));
        }
    }
    record Lamp(float x, float y, float z, float r, float g, float b, float radius, float strength, float halfWidth) {}

    final List<Quad> forms = new ArrayList<>();
    final List<Quad> water = new ArrayList<>();
    private final List<Lamp> lamps = new ArrayList<>();
    private final Map<Point, Point> waterVertices = new HashMap<>();
    final int waterVertexCount;
    final int opaqueCount;
    final Lamp[][] nearby;
    final NativeRoom room;
    final boolean procedural;

    BenchScene() { this(null, null, null, 0, 0, null); }

    BenchScene(NativeRoom room) { this(room, null, null, 0, 0, null); }

    BenchScene(boolean[][] paths, boolean[][] inside, int x, int z, Material wall) {
        this(null, paths, inside, x, z, wall);
    }

    private BenchScene(NativeRoom room, boolean[][] paths, boolean[][] inside, int x, int z, Material wall) {
        this.room = room;
        procedural = room != null || paths != null;
        int length;
        if (room != null) {
            buildExpedition(room);
            length = room.length();
        } else if (paths != null) {
            buildPassage(paths, inside, x, z, wall);
            length = 16;
        } else {
            buildBenchmark();
            length = Benchmark.LENGTH;
        }
        forms.sort(java.util.Comparator.comparing(Quad::material));
        int opaque = forms.size();
        while (opaque > 0 && forms.get(opaque - 1).material() == Material.HALO) opaque--;
        opaqueCount = opaque;
        waterVertexCount = waterVertices.size();
        waterVertices.clear();
        nearby = new Lamp[length + 1][];
        for (int zIndex = 0; zIndex < nearby.length; zIndex++) {
            final int section = zIndex;
            nearby[zIndex] = lamps.stream().filter(lamp -> Math.abs(lamp.z - section) < lamp.radius + 1)
                    .toArray(Lamp[]::new);
        }
    }

    private void buildPassage(boolean[][] paths, boolean[][] inside, int ox, int oz, Material wall) {
        Material floor = wall == Material.CONCRETE ? Material.FLOOR : Material.CARPET;
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            int wx = ox + x, wz = oz + z;
            if (!paths[wx][wz]) continue;
            horizontal(forms, floor, x, z, x + 1, z + 1, 1.004f, .90f);
            horizontal(forms, Material.CONCRETE, x, z, x + 1, z + 1, 3.995f, .76f);
            if (!paths[wx - 1][wz] && !inside[wx - 1][wz]) roomSide(wall, x + .006f, z, 3.995f, false);
            if (!paths[wx + 1][wz] && !inside[wx + 1][wz]) roomSide(wall, x + .994f, z, 3.995f, false);
            if (!paths[wx][wz - 1] && !inside[wx][wz - 1]) roomEnd(wall, x, z + .006f, 3.995f, false);
            if (!paths[wx][wz + 1] && !inside[wx][wz + 1]) roomEnd(wall, x, z + .994f, 3.995f, false);
        }
        // Neighboring sections contribute light to the same surface vertices at chunk boundaries.
        for (int wx = Math.max(1, ox - 5); wx < Math.min(paths.length - 1, ox + 21); wx++) {
            for (int wz = Math.max(1, oz - 5); wz < Math.min(paths[0].length - 1, oz + 21); wz++) {
                if (paths[wx][wz] && (wx + wz) % 5 == 0 && paths[wx-1][wz] && paths[wx+1][wz]
                    && paths[wx][wz-1] && paths[wx][wz+1]) {
                    float x = wx - ox + .5f, z = wz - oz + .5f;
                    lamps.add(new Lamp(x, 3.78f, z, .91f, .90f, .81f, 5, .52f, .18f));
                    if (x >= 0 && x < 16 && z >= 0 && z < 16) {
                        box(Material.FRAME, x-.34f, 3.82f, z-.23f, x+.34f, 3.995f, z+.23f);
                        box(Material.LAMP, x-.30f, 3.78f, z-.19f, x+.30f, 3.82f, z+.19f);
                    }
                }
            }
        }
    }

    private void buildBenchmark() {
        for (int z = 0; z < Benchmark.LENGTH; z++) {
            boolean office = z >= Benchmark.OFFICE;
            boolean pool = z >= 27 && z < 49;
            float left = (float) Benchmark.left(z);
            float next = (float) Benchmark.left(z + 1);
            float width = (float) Benchmark.width(z + .25);
            float y = (float) Benchmark.floor(z + .25);
            float roof = (float) Benchmark.ceiling(z + .25);
            Material wall = office ? Material.PLASTER : pool ? Material.ARCH : Material.CERAMIC;
            for (float x = 0; x < width; x += .8f) {
                float end = Math.min(width, x + .8f);
                Material floor = office ? (z < Benchmark.OFFICE+2 || x > 5.5f ? Material.FLOOR : Material.CARPET)
                        : z >= 14 && z < 27 && x > .7f && x < 1.65f ? Material.STRIPE : Material.FLOOR;
                quad(forms, floor, pt(left+x,y,z),pt(next+x,y,z+1),pt(next+end,y,z+1),pt(left+end,y,z), .92f);
                quad(forms, office ? Material.PLASTER : Material.CONCRETE, pt(left+x,roof,z),pt(left+end,roof,z),
                        pt(next+end,roof,z+1),pt(next+x,roof,z+1), .82f);
            }
            for (float h = y; h < roof; h += .65f) {
                float top = Math.min(h + .65f, roof);
                float shade = h < y + .65f || top == roof ? .76f : .92f;
                quad(forms, wall,pt(left,h,z),pt(left,top,z),pt(next,top,z+1),pt(next,h,z+1),shade);
                quad(forms, wall,pt(left+width,h,z),pt(next+width,h,z+1),pt(next+width,top,z+1),pt(left+width,top,z),shade);
            }
            if (z < 27 || z >= 49 && z < Benchmark.OFFICE) {
                float railY = (float) Benchmark.floor(z + 1.25) + .94f;
                rail(left + .17f, next + .17f, y + .94f, railY, z);
                rail(left + width - .17f, next + width - .17f, y + .94f, railY, z);
            }
            if (floorChanges(z,y)) {
                float before = (float) Benchmark.floor(z - .25);
                quad(forms, Material.FLOOR,pt(left,before,z),pt(left+width,before,z),pt(left+width,y,z),pt(left,y,z),.75f);
            }
            float waterline = z < 27 ? .115f : z >= 29 && z < 47 ? .065f : z >= 49 && z < 52 ? .59f : z >= Benchmark.OFFICE && z < Benchmark.OFFICE+5 ? 3.018f : -4;
            if (waterline > y) {
                for (float x = office && z >= Benchmark.OFFICE+2 ? 5.6f : 0; x < width; x += .32f) {
                    float end = Math.min(x+.32f,width);
                    for (int n = 0; n < 3; n++) {
                        float start = n / 3f, finish = (n+1) / 3f;
                        float lo = left + (next-left)*start;
                        float hi = left + (next-left)*finish;
                        quad(water, Material.WATER,waterPoint(lo+x,waterline,z+start),waterPoint(hi+x,waterline,z+finish),
                                waterPoint(hi+end,waterline,z+finish),waterPoint(lo+end,waterline,z+start),1);
                    }
                }
            }
            if (z < 26 && z % 4 == 2) {
                lamp(left+.62f, 2.54f, z+.5f, z < 14 ? 1 : .79f, z < 14 ? .46f : 1, .94f, 5.5f, .75f, .14f);
                lamp(left+width-.62f, 2.54f, z+.5f, z < 14 ? 1 : .79f, z < 14 ? .48f : 1, .92f, 5.5f, .75f, .14f);
                mural(left+.035f, next+.035f, z);
            }
            if (pool && z % 4 == 0) {
                for (int x : new int[]{0,5,10}) arch(x,z);
                box(Material.ARCH,0,4.28f,z,15,4.42f,z+.65f);
                for (int pier : new int[]{5,10}) box(Material.ARCH,pier-.15f,1.48f,z,pier+.15f,4.28f,z+.65f);
                if (z % 8 == 0) lamp(7.5f,6.25f,z+.5f,.36f,.89f,.84f,10,.48f,.35f);
            }
            if (z == 51 || z == 55) lamp(5.7f,4.15f,z+.5f,.61f,.39f,1,6,.78f,.15f);
            if (office && z % 4 == 0) lamp(3.5f,4.93f,z+.5f,.94f,.96f,.9f,6,.82f,.42f);
        }
        plane((float)Benchmark.left(25),2.6f,0,2.85f,25);
        end(0,0,6.8f,2.85f);
        end(Benchmark.LENGTH,3,7,5.2f);
        plane(0,4,3,5.8f,61);
        plane(6,7,3,5.8f,61);
        plane(4,6,5.14f,6.2f,61);
        // Close shoulders and height changes while keeping the center route continuous.
        transition(27, 0, 6.8f, 15, 2.85f, 8);
        transition(49, 0, 7, 15, 6.2f, 8);
        transition(Benchmark.OFFICE, 3, 7, 7, 5.2f, 6.2f);
    }

    private void buildExpedition(NativeRoom spec) {
        int width = spec.width(), length = spec.length();
        float roof = spec.height() + .995f;
        boolean office = spec.family() == NativeRoom.Family.OFFICE;
        boolean pool = spec.family() == NativeRoom.Family.POOL;
        boolean tunnel = spec.family() == NativeRoom.Family.TUNNEL;
        Material wall = office ? Material.PLASTER : spec.family() == NativeRoom.Family.STAIR ? Material.CONCRETE : Material.CERAMIC;
        for (int z = 0; z < length; z++) {
            for (int x = 0; x < width; x++) {
                boolean reserved = spec.markerRoom() && Math.abs(x - width / 2) <= 1 && Math.abs(z - length / 2) <= 1;
                if (!office || !reserved) {
                    Material tile = office ? Material.CARPET : Material.FLOOR;
                    float variation = .87f + .025f * Math.floorMod((x / 3) * 31 + (z / 3) * 17 + spec.detail(), 5);
                    horizontal(forms, tile, x, z, x + 1, z + 1, 1.004f, variation);
                }
                // The block fixtures remain below the finish and render against it.
                Material ceiling = office ? Material.PLASTER : Material.CONCRETE;
                if (!pool) horizontal(forms, ceiling, x, z, x + 1, z + 1, roof, .86f);
                if (office) {
                    horizontal(forms, Material.FRAME, x, z, x + 1, z + .016f, roof - .004f, .78f);
                    horizontal(forms, Material.FRAME, x, z, x + .016f, z + 1, roof - .004f, .78f);
                }
                if (pool && x > 0 && x < spec.bayWidth() && z > 0 && z < spec.bayLength()) {
                    for (int ix = 0; ix < 3; ix++) for (int iz = 0; iz < 3; iz++) {
                        horizontal(water, Material.WATER, x + ix / 3f, z + iz / 3f,
                                x + (ix + 1) / 3f, z + (iz + 1) / 3f, spec.waterLayers() + .898f, 1);
                    }
                }
            }
            if (!tunnel) {
                roomSide(wall, .006f, z, roof, open(spec, 1, z, length));
                roomSide(wall, width - .006f, z, roof, open(spec, 2, z, length));
            }
            if (tunnel) {
                for (int side : new int[]{1, 2}) {
                    boolean east = side == 2;
                    boolean doorway = open(spec, side, z, length);
                    tunnelWall(spec, wall, z, roof, east, doorway);
                    if (!doorway) rail(tunnelEdge(spec, z, east) + (east ? -.17f : .17f),
                            tunnelEdge(spec, z + 1, east) + (east ? -.17f : .17f), 1.93f, 1.93f, z);
                }
                // A thin surface finish produces reflected fixture highlights without changing movement.
                if (z > 0 && z < length - 1) {
                    for (int x = 2; x < (width - 1) * 2; x++) for (int row = 0; row < 2; row++) {
                        horizontal(water, Material.WATER, x / 2f, z + row / 2f, (x + 1) / 2f,
                                z + (row + 1) / 2f, 1.011f, .68f);
                    }
                }
                float a = stripe(spec, z), b = stripe(spec, z + 1);
                quad(forms, Material.STRIPE, pt(a,1.007f,z), pt(b,1.007f,z+1),
                        pt(b+.66f,1.007f,z+1), pt(a+.66f,1.007f,z),.94f);
                if (z % 4 == 1 && !open(spec, 1, z, length)) {
                    mural(tunnelEdge(spec, z, false) + .019f, tunnelEdge(spec, z + 1, false) + .019f, z);
                }
            }
        }
        for (int x = 0; x < width; x++) {
            roomEnd(wall, x, .006f, roof, open(spec, 4, x, width));
            roomEnd(wall, x, length - .006f, roof, open(spec, 8, x, width));
        }
        if (office) {
            for (int x = 2; x <= width - 3; x += 4) {
                lamps.add(new Lamp(x+.5f, roof-.15f, length/2+.5f, .95f, .92f, .79f, 6.8f, .57f, .31f));
                if (length >= 11) {
                    lamps.add(new Lamp(x+.5f, roof-.15f, length/2-2.5f, .95f, .92f, .79f, 6.8f, .57f, .31f));
                }
            }
        }
        int count = length >= 13 ? 3 : 2;
        if (!office) for (int i = 0; i < count; i++) {
            float z = (i + 1) * length / (count + 1) + .5f;
            float red = pool ? .40f : tunnel ? 1 : .63f;
            float green = pool ? .86f : tunnel ? .55f + .07f * (spec.detail() % 5) : .48f;
            for (int side : new int[]{-2, 2}) {
                if (tunnel) {
                    float fixtureX = width / 2 + side + .5f;
                    // The lower diffuser covers the neutral block lights mounted immediately above it.
                    if ((i + spec.detail()) % 3 == 0) lamp(fixtureX, roof - .19f, z, .82f, .97f, .95f, 7, .63f, .14f);
                    else lamp(fixtureX, roof - .19f, z, red, green, .96f, 7, .71f, .14f);
                } else {
                    lamps.add(new Lamp(width / 2 + side + .5f, roof - .14f, z, red, green, .96f, 7, .78f, .18f));
                }
            }
        }
        if (spec.family() == NativeRoom.Family.STAIR && width >= 9 && length >= 13) {
            int span = spec.hasRamp() ? ArchitecturalProfiles.RAMP_BLOCKS : 7;
            for (int step = 0; step < span; step++) {
                float y = 1.004f + .25f * (1 + Math.min(step, 6 - step));
                float next = step == 6 ? 1 : 1.004f + .25f * (1 + Math.min(step + 1, 5 - step));
                if (spec.hasRamp()) {
                    y = 1.004f + (float) ArchitecturalProfiles.ramp(step);
                    next = 1.004f + (float) ArchitecturalProfiles.ramp(step + 1);
                    quad(forms, Material.FLOOR, pt(1,y,step+1), pt(1,next,step+2),
                            pt(3,next,step+2), pt(3,y,step+1), .93f);
                    rampSkirt(1, step, 1, y, next);
                    rampSkirt(3, step, 1, y, next);
                } else {
                    horizontal(forms, Material.FLOOR, 1, step + 1, 3, step + 2, y, .93f);
                }
                rail(.95f, .95f, y+.87f, next+.87f, step + 1);
                rail(3.04f, 3.04f, y+.87f, next+.87f, step + 1);
            }
        }
        if (pool) poolVault(width, length, roof);
        if (pool && spec.height() >= 4 && spec.bayWidth() >= 3) {
            lamps.add(new Lamp(spec.poolLampX() + .5f, spec.poolLampHeight() + .84f,
                    spec.poolLampZ() + .5f, .53f, .97f, .91f, 6.2f, .87f, .25f));
            for (int z = 1; z < spec.bayLength(); z += 2) {
                float middle = spec.bayWidth() * .5f + .5f;
                float radius = (spec.bayWidth() - .3f) * .5f;
                for (int side = 0; side < 24; side++) {
                    double a = side * Math.PI / 24, b = (side + 1) * Math.PI / 24;
                    float xa = middle + radius * (float)Math.cos(a), xb = middle + radius * (float)Math.cos(b);
                    float ya = roof - 1.23f + .8f * (float)Math.sin(a);
                    float yb = roof - 1.23f + .8f * (float)Math.sin(b);
                    quad(forms, Material.ARCH, pt(xa,ya,z), pt(xb,yb,z), pt(xb,roof,z), pt(xa,roof,z),.91f);
                    quad(forms, Material.ARCH, pt(xa,ya,z), pt(xa,ya,z+.25f),
                            pt(xb,yb,z+.25f), pt(xb,yb,z),.74f);
                }
            }
        }
    }

    private void poolVault(int width, int length, float roof) {
        // The broad vault meets the perimeter walls and lets the narrower arches
        // over the water read as structure within a single chamber.
        for (int z = 0; z < length; z++) {
            for (int rib = 0; rib < width * 2; rib++) {
                float a = rib * .5f, b = a + .5f;
                float ya = vaultHeight(a, width, roof), yb = vaultHeight(b, width, roof);
                boolean ribCourse = z % 5 == 2;
                quad(forms, Material.ARCH, pt(a,ya,z), pt(b,yb,z), pt(b,yb,z+1), pt(a,ya,z+1),
                        ribCourse ? .69f : .82f);
            }
        }
        for (int x = 0; x < width; x++) for (float z : new float[]{.005f, length - .005f}) {
            // The wall closes the space above the curved end of the tiled ceiling.
            quad(forms, Material.ARCH, pt(x,vaultHeight(x,width,roof),z), pt(x+1,vaultHeight(x+1,width,roof),z),
                    pt(x+1,roof,z), pt(x,roof,z), .78f);
        }
    }

    private static float vaultHeight(float x, int width, float roof) {
        double normalized = Math.abs(2 * x / width - 1);
        return roof - .92f + .91f * (float)Math.sqrt(Math.max(0, 1 - normalized * normalized));
    }

    private void rampSkirt(float x, int step, float base, float near, float far) {
        quad(forms, Material.FLOOR, pt(x,base,step+1), pt(x,near,step+1),
                pt(x,far,step+2), pt(x,base,step+2), .78f);
    }

    private static float stripe(NativeRoom room, int z) {
        return 1.4f + (.27f + .09f * (room.detail() % 4)) * (float) Math.sin(Math.PI * z / room.length());
    }

    private void horizontal(List<Quad> target, Material mat, float x, float z, float xx, float zz, float y, float shade) {
        Point a = pt(x,y,z), b = pt(x,y,zz), c = pt(xx,y,zz), d = pt(xx,y,z);
        if (mat == Material.WATER) {
            a = waterPoint(x,y,z); b = waterPoint(x,y,zz);
            c = waterPoint(xx,y,zz); d = waterPoint(xx,y,z);
        }
        quad(target, mat, a,b,c,d,shade);
    }

    private static boolean open(NativeRoom room, int side, int index, int span) {
        return (room.doors() & side) != 0 && (index == span / 2 || index == span / 2 + 1);
    }

    private static float tunnelEdge(NativeRoom room, float z, boolean east) {
        float inset = .006f + (float) room.tunnelInset(z, east);
        return east ? room.width() - inset : inset;
    }

    private void tunnelWall(NativeRoom room, Material material, int z, float roof, boolean east, boolean door) {
        int splits = tunnelEdge(room, z, east) == tunnelEdge(room, z + 1, east) ? 1 : 4;
        for (int segment = 0; segment < splits; segment++) {
            float a = z + (float) segment / splits, b = z + (float) (segment + 1) / splits;
            float left = tunnelEdge(room, a, east), right = tunnelEdge(room, b, east);
            for (int y = door ? 4 : 1; y < roof; y++) {
                float top = Math.min(y + 1, roof);
                forms.add(new Quad(material, pt(left,y,a), pt(left,top,a), pt(right,top,b), pt(right,y,b), .91f,
                        (float) segment / splits, (float) (segment + 1) / splits));
            }
        }
    }

    private void roomSide(Material mat, float x, int z, float roof, boolean door) {
        for (int y = door ? 4 : 1; y < roof; y++) {
            float yy = Math.min(y + 1, roof);
            quad(forms, mat, pt(x,y,z), pt(x,yy,z), pt(x,yy,z+1), pt(x,y,z+1), .92f);
        }
    }

    private void roomEnd(Material mat, int x, float z, float roof, boolean door) {
        for (int y = door ? 4 : 1; y < roof; y++) {
            float yy = Math.min(y + 1, roof);
            quad(forms, mat, pt(x,y,z), pt(x,yy,z), pt(x+1,yy,z), pt(x+1,y,z), .88f);
        }
    }

    private static boolean floorChanges(int z,float y) {
        return z > 0 && Benchmark.floor(z-.25) != y;
    }

    private void transition(int z,float y,float narrow,float wide,float lower,float upper) {
        if (wide > narrow) plane(narrow, wide, y, upper, z);
        plane(0,narrow,lower,upper,z);
    }

    private void end(int z,float y,float width,float roof) { plane(0,width,y,roof,z); }

    private void plane(float left,float right,float bottom,float top,float z) {
        for (float x=left; x<right;x+=.8f) for(float y=bottom;y<top;y+=.65f) {
            float xx=Math.min(x+.8f,right), yy=Math.min(y+.65f,top);
            quad(forms,Material.CERAMIC,pt(x,y,z),pt(xx,y,z),pt(xx,yy,z),pt(x,yy,z),.74f);
        }
    }

    private void mural(float x,float next,int z) {
        quad(forms, Material.FRAME,pt(x,1.25f,z+.1f),pt(x,2.21f,z+.1f),pt(next,2.21f,z+.89f),pt(next,1.25f,z+.89f),.76f);
        quad(forms, z < 14 ? Material.PRINT : Material.PRINT_COOL,pt(x+.012f,1.32f,z+.15f),pt(x+.012f,2.14f,z+.15f),pt(next+.012f,2.14f,z+.84f),pt(next+.012f,1.32f,z+.84f),.95f);
    }

    private void rail(float x,float next,float y,float nextY,float z) {
        for (int face = 0; face < 8; face++) {
            double a = face * Math.PI / 4, b = (face + 1) * Math.PI / 4;
            float x0 = .032f * (float)Math.cos(a), x1 = .032f * (float)Math.cos(b);
            float y0 = .032f * (float)Math.sin(a), y1 = .032f * (float)Math.sin(b);
            float highlight = y0 + y1 > .02f ? 1.25f : .57f;
            quad(forms,Material.RAIL,pt(x+x0,y+y0,z),pt(next+x0,nextY+y0,z+1),
                    pt(next+x1,nextY+y1,z+1),pt(x+x1,y+y1,z),highlight);
        }
        if ((int)z % 2 == 0) {
            box(Material.RAIL,x-.034f,y-.44f,z+.24f,x+.034f,y,z+.3f);
        }
    }

    private void lamp(float x,float y,float z,float r,float g,float b,float radius,float strength,float width) {
        lamps.add(new Lamp(x,y,z,r,g,b,radius,strength,width));
        box(Material.FRAME,x-width-.05f,y+.042f,z-.74f,x+width+.05f,y+.11f,z+.74f);
        box(Material.LAMP,x-width,y,z-.7f,x+width,y+.044f,z+.7f);
        float halo = width + .24f;
        quad(forms,Material.HALO,pt(x-halo,y-.013f,z-.92f),pt(x+halo,y-.013f,z-.92f),
                pt(x+halo,y-.013f,z+.92f),pt(x-halo,y-.013f,z+.92f),1);
    }

    private void arch(float x,int z) {
        float middle = x+2.5f;
        float rise = 2.45f;
        float shoulder = 1.5f;
        float depth = .65f;
        for (int n = 0; n < 32; n++) {
            double a = Math.PI*n/32, b = Math.PI*(n+1)/32;
            float x0=middle+(float)Math.cos(a)*2.36f, x1=middle+(float)Math.cos(b)*2.36f;
            float y0=shoulder+(float)Math.sin(a)*rise, y1=shoulder+(float)Math.sin(b)*rise;
            quad(forms,Material.ARCH,pt(x0,y0,z),pt(x1,y1,z),pt(x1,y1,z+depth),pt(x0,y0,z+depth),.72f);
            for (float side : new float[]{z,z+depth}) {
                quad(forms,Material.ARCH,pt(x0,y0,side),pt(x1,y1,side),pt(x1,4.28f,side),pt(x0,4.28f,side),.94f);
            }
        }
        box(Material.ARCH,x,-1.25f,z,x+.17f,shoulder,z+depth);
        box(Material.ARCH,x+4.83f,-1.25f,z,x+5,shoulder,z+depth);
    }

    private void box(Material mat,float x,float y,float z,float xx,float yy,float zz) {
        quad(forms,mat,pt(x,y,z),pt(xx,y,z),pt(xx,y,zz),pt(x,y,zz),.8f);
        quad(forms,mat,pt(x,yy,z),pt(x,yy,zz),pt(xx,yy,zz),pt(xx,yy,z),1);
        quad(forms,mat,pt(x,y,z),pt(x,yy,z),pt(xx,yy,z),pt(xx,y,z),.88f);
        quad(forms,mat,pt(x,y,zz),pt(xx,y,zz),pt(xx,yy,zz),pt(x,yy,zz),.88f);
        quad(forms,mat,pt(x,y,z),pt(x,y,zz),pt(x,yy,zz),pt(x,yy,z),.76f);
        quad(forms,mat,pt(xx,y,z),pt(xx,yy,z),pt(xx,yy,zz),pt(xx,y,zz),.76f);
    }

    private static Point pt(float x,float y,float z) { return new Point(x,y,z,-1); }

    private Point waterPoint(float x,float y,float z) {
        return waterVertices.computeIfAbsent(pt(x,y,z), point -> new Point(x,y,z,waterVertices.size()));
    }
    private static void quad(List<Quad> target,Material mat,Point a,Point b,Point c,Point d,float shade) {
        target.add(new Quad(mat,a,b,c,d,shade,0,1));
    }
}
