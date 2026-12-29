package dev.waterbucket.liminal.foundation;

import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

/** Server-thread commands. Every leaf shares the assembly's fixed render and scheduling anchor. */
public final class Interactive {
    public record Part(String id, String model, String kind, int axis, double[] pivot, double[] offset,
                       double limit, int ticks, Map<String,Boolean> requires, Map<String,double[]> anchors,
                       String role, String curve, double reach, String sound, boolean reverse, boolean needsPower) {
        double amount(int step) {
            double t = Math.clamp(step,0,ticks) / (double) ticks;
            return limit * ("linear".equals(curve) ? t : t*t*(3-2*t));
        }

        public Pose pose(int step) {
            double amount = amount(step);
            double angle = kind.equals("turn") ? Math.toRadians(amount) : 0;
            return new Pose(this, Math.cos(angle), Math.sin(angle), kind.equals("slide") ? amount : 0);
        }
    }

    public record Pose(Part part, double cos, double sin, double travel) {
        public Vec3 apply(double x, double y, double z, boolean normal) {
            double[] v = {x,y,z};
            int a = part.axis, b = (a+1)%3, c = (a+2)%3;
            if (!normal) for (int i=0;i<3;i++) v[i] += part.offset[i]-part.pivot[i];
            double u = v[b];
            v[b] = cos*u-sin*v[c];
            v[c] = sin*u+cos*v[c];
            if (!normal) {
                v[a] += travel;
                for (int i=0;i<3;i++) v[i] += part.pivot[i];
            }
            return new Vec3(v[0],v[1],v[2]);
        }

        /** Authored ports are in assembly coordinates, unlike mesh vertices. */
        public Vec3 anchor(String name) {
            var point = Objects.requireNonNull(part.anchors.get(name), name);
            return apply(point[0]-part.offset[0],point[1]-part.offset[1],point[2]-part.offset[2],false);
        }

        AABB bounds(double[] box) {
            Vec3 center = apply((box[0]+box[3])/2,(box[1]+box[4])/2,(box[2]+box[5])/2,false);
            double[] d = {box[3]-box[0],box[4]-box[1],box[5]-box[2]};
            int b = (part.axis+1)%3, c = (part.axis+2)%3;
            double u = d[b];
            d[b] = Math.abs(cos)*u+Math.abs(sin)*d[c];
            d[c] = Math.abs(sin)*u+Math.abs(cos)*d[c];
            return AABB.ofSize(center,d[0],d[1],d[2]);
        }
    }

    public record Assembly(String id, String body, String mount, List<Part> components, Map<String,double[]> anchors) {}
    private record Index(List<Assembly> assemblies) {}
    private static final Map<String,Part> PARTS = new HashMap<>();
    public static final Map<String,Assembly> CATALOG = load();

    private static Map<String,Assembly> load() {
        var stream = Interactive.class.getResourceAsStream("/interactive-foundry.json");
        if (stream == null) return Map.of();
        var result = new LinkedHashMap<String,Assembly>();
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            for (var assembly : new Gson().fromJson(reader,Index.class).assemblies) {
                if (result.put(assembly.id,assembly)!=null) throw new IllegalArgumentException(assembly.id);
                for (var part : assembly.components)
                    if (PARTS.put(part.model,part)!=null) throw new IllegalArgumentException(part.model);
            }
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        return Collections.unmodifiableMap(result);
    }

    static Part part(FurnitureInstance member) {
        return member.componentInt("ia_version")==1 ? PARTS.get(member.model().asset().id()) : null;
    }

    public static Pose pose(FurnitureInstance member) {
        var part = part(member);
        return part == null ? null : part.pose(member.componentInt("step"));
    }

    /** Resolve a moving attachment in world space from a single synchronized snapshot. */
    public static Vec3 anchor(FurnitureInstance member, String name) {
        var pose = pose(member);
        if (pose != null) return pose.anchor(name).add(member.position());
        if (member.componentInt("ia_version")==1) {
            for (var assembly : CATALOG.values()) {
                if (!assembly.body.equals(member.model().asset().id())) continue;
                var point = Objects.requireNonNull(assembly.anchors.get(name), name);
                return member.position().add(point[0],point[1],point[2]);
            }
        }
        throw new IllegalArgumentException("Unknown attachment " + name);
    }

    /** A plug or removable drive is seated only while the matching ports coincide.
     * Resolve both from the same current cell so a stale snapshot cannot reconnect it. */
    public static boolean coupled(ServerLevel level, FurnitureInstance leaf, String port) {
        if (leaf==null || part(leaf)==null || !part(leaf).anchors.containsKey(port)
                || leaf.components().contains("goal") || !indexed(level,leaf)) return false;
        for (var body : SharedFurniture.at(level,leaf.anchor())) {
            if (!same(body,leaf) || !body.id().toString().equals(leaf.components().getStringOr("assembly",""))) continue;
            var model = body.model().asset().id();
            for (var assembly : CATALOG.values()) {
                if (assembly.body.equals(model) && assembly.anchors.containsKey(port))
                    return anchor(leaf,port).distanceToSqr(anchor(body,port))<1e-12;
            }
        }
        return false;
    }

    public static void place(ServerLevel level, Vec3 origin, String id) {
        SharedFurniture.placeAll(level,assembly(origin,id,i -> UUID.randomUUID()));
    }

    static List<FurnitureInstance> assembly(Vec3 origin, String id, java.util.function.IntFunction<UUID> ids) {
        var assembly = Objects.requireNonNull(CATALOG.get(id));
        var members = new ArrayList<FurnitureInstance>();
        var data = new CompoundTag();
        data.putInt("ia_version",1);
        var body = ids.apply(0);
        data.putString("assembly",body.toString());
        members.add(new FurnitureInstance(body,FoundationCatalog.get(assembly.body),origin,0,data));
        for (var part : assembly.components)
            members.add(new FurnitureInstance(ids.apply(members.size()),FoundationCatalog.get(part.model),origin,0,data));
        return members;
    }

    /** Remove the complete assembly, including members spanning adjacent cells. */
    public static boolean retire(ServerLevel level, FurnitureInstance member) {
        if (member==null || member.componentInt("ia_version")!=1 || !indexed(level,member)) return false;
        var members = SharedFurniture.at(level,member.anchor()).stream().filter(m -> same(member,m)).toList();
        if (members.isEmpty() || members.stream().anyMatch(m -> !indexed(level,m))) return false;
        SharedFurniture.replaceAll(level,members,List.of());
        return true;
    }

    public static boolean reachable(FurnitureInstance m, double distance) {
        var p = part(m);
        return p!=null && distance<=p.reach && !m.components().contains("goal");
    }

    public static boolean tray(FurnitureInstance m) {
        var p = part(m);
        return p!=null && p.kind.equals("slide") && p.axis==2 && p.anchors.containsKey("storage");
    }

    public static boolean openTray(FurnitureInstance m) {
        return tray(m) && m.componentInt("step")==part(m).ticks && !m.components().contains("goal");
    }

    static void use(ServerLevel level, Player player, BlockPos pos) {
        if (player.isSpectator() || !player.isAlive()) return;
        var eye = player.getEyePosition();
        var end = eye.add(player.getLookAngle().scale(player.blockInteractionRange()));
        var hit = level.clip(new ClipContext(eye,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
        if (hit.getType()!=HitResult.Type.BLOCK || !hit.getBlockPos().equals(pos)) return;
        var target = SharedFurniture.target(level,pos,eye,end);
        if (target == null) return;
        var p = part(target.instance());
        if (p != null && eye.distanceTo(hit.getLocation()) <= (p.reach>0 ? p.reach : 2.5))
            toggle(level,target.instance());
    }

    public static FurnitureInstance find(ServerLevel level, Vec3 origin, String name) {
        for (var m : SharedFurniture.at(level,BlockPos.containing(origin)))
            if (m.position().equals(origin) && part(m)!=null && part(m).id.equals(name)) return m;
        return null;
    }

    private static boolean same(FurnitureInstance a, FurnitureInstance b) {
        return a.components().getStringOr("assembly","").equals(b.components().getStringOr("assembly","-"));
    }

    private static boolean disabled(Part p, CompoundTag data) {
        return data.getBooleanOr("locked",false) || data.getBooleanOr("damaged",false)
                || (p.needsPower && !data.getBooleanOr("powered",true));
    }

    /** Freeze at the current physical pose. Restoring service never starts unattended motion. */
    public static boolean condition(ServerLevel level, FurnitureInstance m, boolean powered,
                                    boolean locked, boolean damaged) {
        if (m==null || part(m)==null || !indexed(level,m)) return false;
        var data = m.components();
        data.putBoolean("powered",powered);
        data.putBoolean("locked",locked);
        data.putBoolean("damaged",damaged);
        if (disabled(part(m),data)) data.remove("goal");
        SharedFurniture.setComponents(level,m.anchor(),m.id(),data);
        return true;
    }

    public static boolean toggle(ServerLevel level, FurnitureInstance m) {
        if (m==null || part(m)==null || !indexed(level,m)) return false;
        var tag = m.components();
        var p = part(m);
        if (tag.contains("goal") || disabled(p,tag)) return false;
        int step = m.componentInt("step");
        if (step < 0 || step > p.ticks) return false;
        int goal = step==0 || (step<p.ticks && m.componentInt("direction")==-1) ? p.ticks : 0;
        int matched = 0;
        for (var other : SharedFurniture.at(level,m.anchor())) {
            var q = part(other);
            if (q==null || !same(m,other)) continue;
            if (p.requires.containsKey(q.id)) {
                if (other.components().contains("goal") || other.componentInt("step")!=(p.requires.get(q.id)?q.ticks:0)) return false;
                matched++;
            }
            if (q.requires.containsKey(p.id) && (other.componentInt("step")!=0 || other.components().contains("goal"))
                    && q.requires.get(p.id)!=(goal!=0)) return false;
        }
        if (matched!=p.requires.size()) return false;
        Drawer.touch(tag);
        tag.putInt("goal",goal);
        tag.putInt("direction",goal==0?-1:1);
        tag.remove("obstructed");
        SharedFurniture.setComponents(level,m.anchor(),m.id(),tag);
        schedule(level,m.anchor(),1);
        return true;
    }

    private static boolean indexed(ServerLevel level,FurnitureInstance m) {
        for (var pos : SharedFurniture.cells(m))
            if (!level.hasChunkAt(pos) || !SharedFurniture.at(level,pos).contains(m)) return false;
        return true;
    }

    private static void schedule(ServerLevel level,BlockPos pos,int delay) {
        level.scheduleTick(pos,level.getBlockState(pos).getBlock(),delay);
    }

    public interface Listener { void changed(ServerLevel level, FurnitureInstance member, Part definition, boolean open); }
    public static final List<Listener> EVENTS = new ArrayList<>();

    static void tick(ServerLevel level,BlockPos pos) {
        for (var m : SharedFurniture.at(level,pos)) {
            var p = part(m);
            if (p==null || !m.anchor().equals(pos)) continue;
            int goal = m.componentInt("goal",-1);
            if (goal<0 || goal>p.ticks) continue;
            if (!indexed(level,m)) { schedule(level,pos,10); continue; }
            int step = m.componentInt("step");
            int next = step+Integer.compare(goal,step);
            var data = m.components();
            if (disabled(p,data) || step<0 || step>p.ticks) {
                data.remove("goal");
                SharedFurniture.setComponents(level,pos,m.id(),data);
                continue;
            }
            data.putInt("step",next);
            if (next==goal) data.remove("goal");
            var moved = new FurnitureInstance(m.id(),m.model(),m.position(),0,data);
            if (!clear(level,m,moved)) {
                data.putInt("step",step);
                data.remove("goal");
                data.putBoolean("obstructed",true);
                if (p.reverse && step!=0 && step!=p.ticks) {
                    data.putInt("goal",goal==0?p.ticks:0);
                    data.putInt("direction",goal==0?1:-1);
                    data.remove("obstructed");
                    schedule(level,pos,1);
                }
                SharedFurniture.setComponents(level,pos,m.id(),data);
                continue;
            }
            SharedFurniture.replace(level,m,moved);
            if (next!=goal) schedule(level,pos,1);
            else {
                if (!"silent".equals(p.sound)) level.playSound(null,pos,
                        "metal".equals(p.sound)?net.minecraft.sounds.SoundEvents.IRON_DOOR_CLOSE:
                        net.minecraft.sounds.SoundEvents.STONE_BUTTON_CLICK_ON, net.minecraft.sounds.SoundSource.BLOCKS,.35f,1f);
                for (var listener : EVENTS) listener.changed(level,moved,p,goal!=0);
            }
        }
    }

    // A rotating corner can cross a cardinal direction between server ticks.
    // Include those extrema without inflating the fixed hinge axis.
    static AABB sweep(Part part, double[] box, int from, int to) {
        var bounds = part.pose(from).bounds(box).minmax(part.pose(to).bounds(box));
        if (!"turn".equals(part.kind)) return bounds;
        int b = (part.axis+1)%3, c = (part.axis+2)%3;
        double start = Math.toRadians(part.amount(from)), end = Math.toRadians(part.amount(to));
        double quarter = Math.PI/2;
        for (int i=0;i<4;i++) {
            double u = box[b+3*(i&1)]+part.offset[b]-part.pivot[b];
            double v = box[c+3*(i>>1)]+part.offset[c]-part.pivot[c];
            double initial = Math.atan2(v,u);
            double low = initial+Math.min(start,end), high = initial+Math.max(start,end);
            for (int k=(int)Math.ceil(low/quarter); k*quarter<high; k++) {
                double angle = k*quarter-initial;
                bounds = bounds.minmax(new Pose(part,Math.cos(angle),Math.sin(angle),0).bounds(box));
            }
        }
        return bounds;
    }

    private static boolean clear(ServerLevel level,FurnitureInstance old,FurnitureInstance next) {
        var sweeps = new ArrayList<AABB>();
        for (var box : old.model().asset().collision()) {
            var sweep = sweep(part(old),box,old.componentInt("step"),next.componentInt("step")).move(old.position());
            if (!level.getEntities((Entity)null,sweep,e->e.isAlive()&&!e.isSpectator()).isEmpty()) return false;
            sweeps.add(sweep);
        }
        var cells = new HashSet<>(SharedFurniture.cells(next));
        cells.addAll(SharedFurniture.cells(old));
        // A fast slide can cross a cell containing neither endpoint.
        for (var sweep : sweeps) {
            for (var cell : BlockPos.betweenClosed(BlockPos.containing(sweep.minX,sweep.minY,sweep.minZ),
                    BlockPos.containing(Math.nextDown(sweep.maxX),Math.nextDown(sweep.maxY),Math.nextDown(sweep.maxZ))))
                cells.add(cell.immutable());
        }
        for (var pos : cells) {
            if (!level.isInWorldBounds(pos)||!level.hasChunkAt(pos)) return false;
            if (level.isEmptyBlock(pos)) continue;
            if (!(level.getBlockEntity(pos) instanceof FurnitureCell cell)) return false;
            if (cell.members().size()>=FurnitureCell.MAX_MEMBERS && !cell.members().contains(old)) return false;
            for (var other : cell.members()) {
                if (same(old,other)) continue;
                for (var box : Drawer.collision(other))
                    for (var sweep : sweeps) if (other.transform(box).intersects(sweep)) return false;
            }
        }
        return true;
    }
}
