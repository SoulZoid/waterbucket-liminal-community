package dev.waterbucket.liminal.foundation;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Immutable placement data shared by the cells it intersects. */
public record FurnitureInstance(UUID id, FurnitureBlock model, Vec3 position, int turn, CompoundTag components) {
    public FurnitureInstance {
        if (id == null || model == null || !Double.isFinite(position.x) || !Double.isFinite(position.y)
                || !Double.isFinite(position.z) || turn < 0 || turn > 3) {
            throw new IllegalArgumentException("Invalid furniture placement");
        }
        components = components.copy();
    }

    @Override
    public CompoundTag components() { return components.copy(); }

    int componentInt(String key) { return componentInt(key, 0); }
    int componentInt(String key, int fallback) { return components.getIntOr(key, fallback); }

    public BlockPos anchor() { return BlockPos.containing(position); }

    public Vec3 scale() {
        if (!components.contains("width") && !components.contains("height") && !components.contains("depth")) {
            return new Vec3(1, 1, 1);
        }
        return new Vec3(axis("width"), axis("height"), axis("depth"));
    }

    private double axis(String key) {
        double value = components.getDoubleOr(key, 1);
        return Double.isFinite(value) && value > 0 && value <= 4 ? value : 1;
    }

    public AABB renderBounds() {
        var size = model.asset().size();
        var pose = Interactive.pose(this);
        if (pose != null) return pose.bounds(new double[]{0,0,0,size[0],size[1],size[2]}).move(position)
                .minmax(new AABB(position,position.add(.00001,.00001,.00001)));
        double extension = Drawer.extension(this);
        if (extension > 0) return new AABB(transform(0, 0, 0), transform(size[0], size[1], size[2] + extension));
        var scale = scale();
        return new AABB(position, position.add(size[turn % 2 == 0 ? 0 : 2] * scale.x, size[1] * scale.y,
                size[turn % 2 == 0 ? 2 : 0] * scale.z));
    }

    public Vec3 transform(double x, double y, double z) {
        var asset = model.asset();
        var scale = scale();
        return position.add(asset.x(turn, x, z) * scale.x, y * scale.y, asset.z(turn, x, z) * scale.z);
    }

    AABB transform(double[] box) {
        var pose = Interactive.pose(this);
        if (pose != null) return pose.bounds(box).move(position);
        return new AABB(transform(box[0], box[1], box[2]), transform(box[3], box[4], box[5]));
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putString("id", id.toString());
        tag.putString("asset", model.asset().id());
        tag.putDouble("x", position.x);
        tag.putDouble("y", position.y);
        tag.putDouble("z", position.z);
        tag.putInt("turn", turn);
        tag.put("components", components.copy());
        return tag;
    }

    static FurnitureInstance load(CompoundTag tag) {
        var model = FoundationCatalog.get(tag.getStringOr("asset", ""));
        if (model == null) throw new IllegalArgumentException("Unknown furniture asset");
        return new FurnitureInstance(UUID.fromString(tag.getStringOr("id", "")), model,
                new Vec3(tag.getDoubleOr("x", Double.NaN), tag.getDoubleOr("y", Double.NaN),
                        tag.getDoubleOr("z", Double.NaN)), tag.getIntOr("turn", -1),
                tag.getCompoundOrEmpty("components"));
    }
}
