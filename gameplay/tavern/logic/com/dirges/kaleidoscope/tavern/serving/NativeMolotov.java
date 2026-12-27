package com.dirges.kaleidoscope.tavern.serving;

import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BaseFireBlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import org.bukkit.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Snowball;
import java.lang.reflect.Method;

/** Uses native throwing/fire rules, including soul fire, attached fire and portal checks. */
final class NativeMolotov {
    private static final class Access {
        static final Method SHOOT, DIRECTION, FIRE_STATE;
        static {
            try {
                var entity = Class.forName("net.minecraft.world.entity.Entity");
                SHOOT = Class.forName("net.minecraft.world.entity.projectile.Projectile").getMethod("shootFromRotation", entity, float.class, float.class, float.class, float.class, float.class);
                DIRECTION = entity.getMethod("getDirection");
                FIRE_STATE = Class.forName("net.minecraft.world.level.block.BaseFireBlock").getMethod("getState", Class.forName("net.minecraft.world.level.BlockGetter"), Class.forName("net.minecraft.core.BlockPos"));
            } catch (ReflectiveOperationException error) { throw new ExceptionInInitializerError(error); }
        }
    }
    private NativeMolotov() { }
    static void shoot(Snowball projectile, LivingEntity shooter) {
        try {
            Location direction = shooter.getLocation();
            Access.SHOOT.invoke(CraftEntityProxy.INSTANCE.getEntity(projectile), CraftEntityProxy.INSTANCE.getEntity(shooter), direction.getPitch(), direction.getYaw(), 0f, .8f, 1f);
        } catch (ReflectiveOperationException error) { throw new IllegalStateException("Cannot apply native molotov launch", error); }
    }
    static Object facing(Snowball projectile) {
        try { return Access.DIRECTION.invoke(CraftEntityProxy.INSTANCE.getEntity(projectile)); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException("Cannot read native projectile facing", error); }
    }
    private static boolean owns(World world, int x, int z, int radius) {
        int minX = (x - radius) >> 4, maxX = (x + radius) >> 4, minZ = (z - radius) >> 4, maxZ = (z + radius) >> 4;
        for (int cx = minX; cx <= maxX; cx++) for (int cz = minZ; cz <= maxZ; cz++) if (!world.isChunkLoaded(cx, cz)) return false;
        return com.dirges.kaleidoscope.runtime.util.ItemData.owned(world,minX,minZ,maxX,maxZ);
    }
    static BlockData fire(Location location, Object facing) {
        World world = location.getWorld();
        int x = location.getBlockX(), y = location.getBlockY(), z = location.getBlockZ();
        if (y < world.getMinHeight() || y >= world.getMaxHeight() || !owns(world, x, z, 1) || !world.getBlockAt(x, y, z).getType().isAir()) return null;
        Object level = CraftWorldProxy.INSTANCE.getWorld(world), pos = LocationUtils.toBlockPos(x, y, z);
        try {
            Object state = Access.FIRE_STATE.invoke(null, level, pos);
            if (BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.canSurvive(state, level, pos)) return BlockStateUtils.fromBlockData(state);
            // PortalShape scans a full frame; do not force-load or read that frame from a foreign region.
            if (owns(world, x, z, 22) && BaseFireBlockProxy.INSTANCE.canBePlacedAt(level, pos, facing)) return BlockStateUtils.fromBlockData(state);
            return null;
        } catch (ReflectiveOperationException error) { throw new IllegalStateException("Cannot resolve native molotov fire", error); }
    }
}
