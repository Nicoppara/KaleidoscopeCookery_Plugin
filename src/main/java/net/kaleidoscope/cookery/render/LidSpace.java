package net.kaleidoscope.cookery.render;

import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.SupportTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.CollisionContextProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.VoxelShapeProxy;

public final class LidSpace {
    private LidSpace() {}

    public static boolean sideClear(BlockEntity entity, int dx, int dz) {
        var pos = entity.pos;
        int x = pos.x() + dx;
        int z = pos.z() + dz;
        // 边界上只查询已加载的邻区块
        if (entity.world.getChunkAtIfLoaded(x >> 4, z >> 4) == null) {
            return false;
        }
        Object world = entity.world.world().minecraftWorld();
        Object neighbor = BlockPosProxy.INSTANCE.newInstance(x, pos.y(), z);
        Object state = BlockGetterProxy.INSTANCE.getBlockState(world, neighbor);
        var blocks = BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE;
        return blocks.isAir(state) || VoxelShapeProxy.INSTANCE.isEmpty(
                blocks.getCollisionShape(state, world, neighbor, CollisionContextProxy.INSTANCE.empty()));
    }

    public static boolean sideSupported(BlockEntity entity, int dx, int dz) {
        if (!sideClear(entity, dx, dz)) {
            return false;
        }
        var pos = entity.pos;
        Object world = entity.world.world().minecraftWorld();
        Object below = BlockPosProxy.INSTANCE.newInstance(pos.x() + dx, pos.y() - 1, pos.z() + dz);
        return BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isFaceSturdy(
                BlockGetterProxy.INSTANCE.getBlockState(world, below), world, below, DirectionProxy.UP, SupportTypeProxy.FULL);
    }
}
