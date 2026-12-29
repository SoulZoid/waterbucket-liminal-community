package dev.waterbucket.liminal.interaction;

import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.generation.Surface;
import dev.waterbucket.liminal.foundation.Drawer;
import dev.waterbucket.liminal.foundation.DrawerLoot;
import dev.waterbucket.liminal.foundation.Interactive;
import dev.waterbucket.liminal.foundation.FurnitureInstance;
import dev.waterbucket.liminal.foundation.FurnitureCellBlock;
import dev.waterbucket.liminal.foundation.SharedFurniture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public record FieldTarget(Kind kind, BlockPos block, Player teammate, String prompt,
                          FurnitureInstance cabinet, int row) {
    public FieldTarget(Kind kind, BlockPos block, Player teammate, String prompt) {
        this(kind, block, teammate, prompt, null, 0);
    }

    public enum Kind { PANEL, DOOR, LOCKED_DOOR, TEAMMATE, CACHE, DRAWER, CELL, TRAY, PLANT, COMPONENT }

    public record Key(Kind kind, long location) {}

    public Key key() {
        if (cabinet != null) {
            long identity = cabinet.id().getLeastSignificantBits() ^ cabinet.id().getMostSignificantBits();
            identity ^= (long) Drawer.revision(cabinet) << 8;
            return new Key(kind, identity ^ (row << 1) ^ (Drawer.row(cabinet) != 0 ? 1 : 0));
        }
        if (kind == Kind.PLANT) return new Key(kind, block.asLong() ^ ((long) row << 32));
        return new Key(kind, teammate == null ? block.asLong() : teammate.getId());
    }

    public static Key key(FieldTarget target) {
        return target == null ? null : target.key();
    }

    public static FieldTarget resolve(Player player, BlockPos cache) {
        double reach = player.blockInteractionRange();
        var hit = player.pick(reach, 1, false);
        if (player.isCrouching()) {
            var eye = player.getEyePosition();
            var end = eye.add(player.getLookAngle().scale(3));
            var bounds = player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1);
            var entityHit = ProjectileUtil.getEntityHitResult(player, eye, end, bounds,
                    entity -> entity instanceof Player teammate && teammate.isAlive() && !teammate.isSpectator(),
                    Math.min(9, hit.getLocation().distanceToSqr(eye)));
            if (entityHit != null && entityHit.getEntity() instanceof Player teammate) {
                return new FieldTarget(Kind.TEAMMATE, null, teammate, "Assist");
            }
        }
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK
                || !player.canInteractWithBlock(block.getBlockPos(), 0)) return null;
        var pos = block.getBlockPos();
        var state = player.level().getBlockState(pos);
        if (dev.waterbucket.liminal.dimension.PlantBlocks.isControl(state)) {
            int pose = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).hashCode();
            return new FieldTarget(Kind.PLANT, pos, null, "", null, pose);
        }
        if (LiminalBlocks.isOfficeControl(state)) {
            return new FieldTarget(Kind.PANEL, pos, null, "Use panel");
        }
        if (pos.equals(cache)) return new FieldTarget(Kind.CACHE, pos, null, "Collect");
        if (state.is(LiminalBlocks.state(Surface.DOOR_LEAF).getBlock())
                || state.is(LiminalBlocks.state(Surface.DOOR_LEAF_UPPER).getBlock())
                || state.is(net.minecraft.world.level.block.Blocks.IRON_DOOR)) {
            return new FieldTarget(Kind.LOCKED_DOOR, pos, null, "Locked");
        }
        if (state.getBlock() instanceof FurnitureCellBlock) {
            var target = furniture(player, pos);
            if (target != null && Interactive.reachable(target,player.getEyePosition().distanceTo(hit.getLocation()))) {
                if (Interactive.openTray(target)) {
                    if (DrawerLoot.exposed(target,player.getEyePosition(),hit.getLocation()))
                        return new FieldTarget(Kind.CELL,pos,null,"",target,1);
                    if (!DrawerLoot.present(target,1) && net.minecraft.world.phys.AABB.ofSize(
                            Interactive.anchor(target,"storage"),.34,.025,.32).contains(hit.getLocation()))
                        return new FieldTarget(Kind.TRAY,pos,null,"",target,1);
                }
                return new FieldTarget(Kind.COMPONENT,pos,null,"",target,0);
            }
            if (target != null && Drawer.count(target) > 0 && !Drawer.moving(target)) {
                if (DrawerLoot.exposed(target, player.getEyePosition(), hit.getLocation())) {
                    return new FieldTarget(Kind.CELL, pos, null, "", target, Drawer.row(target));
                }
                int open = Drawer.row(target);
                if (open > 0 && !target.components().contains(DrawerLoot.CELL)) {
                    double y = Drawer.base(target, open);
                    if (new net.minecraft.world.phys.AABB(target.transform(.05, y - .01, .695),
                            target.transform(.41, y + .01, 1.05)).contains(hit.getLocation())) {
                        return new FieldTarget(Kind.TRAY, pos, null, "", target, open);
                    }
                }
                int row = DrawerLoot.front(target, hit.getLocation());
                if (row > 0) return new FieldTarget(Kind.DRAWER, pos, null, "", target, row);
            }
            if (target != null && (SharedFurniture.isOfficeDoor(target)
                    || dev.waterbucket.liminal.foundation.LiftFurniture.isLeaf(target))) {
                if (!SharedFurniture.isOperableOfficeDoor(target)) {
                    return new FieldTarget(Kind.LOCKED_DOOR, pos, null, "Locked");
                }
                return new FieldTarget(Kind.DOOR, pos, null,
                        SharedFurniture.isOpenOfficeDoor(target) ? "Close" : "Open");
            }
        }
        if (state.getBlock() instanceof DoorBlock) {
            return new FieldTarget(Kind.DOOR, pos, null,
                    state.getValue(BlockStateProperties.OPEN) ? "Close" : "Open");
        }
        return null;
    }
    public static dev.waterbucket.liminal.foundation.FurnitureInstance furnitureDoor(Player player, BlockPos pos) {
        var target = furniture(player, pos);
        return target != null && (SharedFurniture.isOfficeDoor(target)
                || dev.waterbucket.liminal.foundation.LiftFurniture.isLeaf(target)) ? target : null;
    }

    public static dev.waterbucket.liminal.foundation.FurnitureInstance furniture(Player player, BlockPos pos) {
        var eye = player.getEyePosition();
        var end = eye.add(player.getLookAngle().scale(player.blockInteractionRange()));
        var target = SharedFurniture.target(player.level(), pos, eye, end);
        return target == null ? null : target.instance();
    }

}
