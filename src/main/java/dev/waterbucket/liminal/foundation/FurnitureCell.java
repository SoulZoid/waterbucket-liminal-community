package dev.waterbucket.liminal.foundation;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class FurnitureCell extends BlockEntity {
    static final int MAX_MEMBERS = 32;
    private record Snapshot(List<FurnitureInstance> members, VoxelShape collision, VoxelShape optical) {}
    private volatile Snapshot snapshot = new Snapshot(List.of(), Shapes.empty(), Shapes.empty());

    FurnitureCell(BlockPos pos, BlockState state) {
        super(SharedFurniture.cellType(), pos, state);
    }

    public List<FurnitureInstance> members() { return snapshot.members(); }
    VoxelShape collision() { return snapshot.collision(); }
    VoxelShape optical() { return snapshot.optical(); }

    @Override
    public Object getRenderData() { return snapshot.members(); }

    void replace(List<FurnitureInstance> members) {
        var current = snapshot;
        if (sameGeometry(current.members(), members))
            snapshot = new Snapshot(List.copyOf(members), current.collision(), current.optical());
        else rebuild(members);
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    // Server replacements retain unchanged objects. Goals, locks and motor state
    // change the member snapshot but do not move an interactive leaf.
    private static boolean sameGeometry(List<FurnitureInstance> old, List<FurnitureInstance> next) {
        if (next.isEmpty() || old.size()!=next.size()) return false;
        // SharedFurniture stages a single replacement at the end, preserving
        // the order and identity of all remaining members.
        var leaf = next.getLast();
        if (leaf.componentInt("ia_version")!=1 || Interactive.part(leaf)==null) return false;
        int index = 0;
        boolean found = false;
        for (var prior : old) {
            if (prior.id().equals(leaf.id())) {
                if (found || prior.model()!=leaf.model() || prior.turn()!=leaf.turn()
                        || !prior.position().equals(leaf.position()) || Interactive.part(prior)==null
                        || prior.componentInt("step")!=leaf.componentInt("step")) return false;
                found = true;
            } else if (prior!=next.get(index++)) return false;
        }
        return found;
    }

    private void rebuild(List<FurnitureInstance> members) {
        boolean sharedProxy = members.stream().allMatch(instance -> {
            var asset = instance.model().asset();
            return asset.collision() == asset.occlusion();
        });
        var collisionBoxes = new ArrayList<AABB>();
        var opticalBoxes = sharedProxy ? collisionBoxes : new ArrayList<AABB>();
        var cell = new AABB(worldPosition);
        for (var instance : members) {
            var asset = instance.model().asset();
            var boxes = SharedFurniture.collision(instance);
            append(collisionBoxes, cell, instance, boxes);
            if (!sharedProxy) append(opticalBoxes, cell, instance,
                    SharedFurniture.isOperableOfficeDoor(instance) || asset.occlusion() == asset.collision()
                            ? boxes : asset.occlusion());
        }
        var collision = FurnitureShapes.union(collisionBoxes);
        snapshot = new Snapshot(List.copyOf(members), collision,
                sharedProxy ? collision : FurnitureShapes.union(opticalBoxes));
    }

    private void append(List<AABB> result, AABB cell, FurnitureInstance instance, double[][] boxes) {
        for (var definition : boxes) {
            var box = instance.transform(definition);
            if (box.intersects(cell)) {
                result.add(box.intersect(cell).move(
                        -worldPosition.getX(), -worldPosition.getY(), -worldPosition.getZ()));
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        var entries = new ListTag();
        for (var member : members()) entries.add(member.save());
        tag.put("members", entries);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        var entries = tag.getListOrEmpty("members");
        var members = new ArrayList<FurnitureInstance>();
        for (int i = 0; i < Math.min(entries.size(), MAX_MEMBERS); i++) {
            try {
                var member = FurnitureInstance.load(entries.getCompoundOrEmpty(i));
                if (member.renderBounds().intersects(new AABB(worldPosition))
                        && members.stream().noneMatch(existing -> existing.id().equals(member.id()))) members.add(member);
            } catch (IllegalArgumentException failure) {
                com.mojang.logging.LogUtils.getLogger().warn("Skipping invalid furniture at {}", worldPosition, failure);
            }
        }
        rebuild(members);
        if (level != null && level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
