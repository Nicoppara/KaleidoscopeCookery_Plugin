package com.dirges.kaleidoscope.worldliquor.platform;

import com.dirges.kaleidoscope.worldliquor.consumption.WorldLiquorRules;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import com.dirges.kaleidoscope.runtime.compat.EntityClassResolver;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.entity.DecoratedPotBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.World;
import org.bukkit.entity.Entity;

/** Multi-version hostile detection and unopened loot-container sensing NMS adapter. */
final class WorldLiquorSensingCompat {
    // Loading hostile detection should not resolve archaeology or vehicle internals.
    private static final class Cart {
        static final Class<?> TYPE = EntityClassResolver.resolve(
                "net.minecraft.world.entity.vehicle.minecart.AbstractMinecartContainer",
                "net.minecraft.world.entity.vehicle.AbstractMinecartContainer");
        static final MethodHandle LOOT = firstPublicMethod(TYPE, "getContainerLootTable", "getLootTable")
                .asType(MethodType.methodType(Object.class, Object.class));
    }

    private static final class DigSite {
        static final MethodHandle LOOT = brushLootGetter();
    }

    private WorldLiquorSensingCompat() { }

    static boolean isEnemy(Entity entity) {
        return CraftEntityProxy.INSTANCE.getEntity(entity) instanceof Enemy;
    }

    static Object sharedFlagsAccessor() {
        try {
            return declaredField(net.minecraft.world.entity.Entity.class, "DATA_SHARED_FLAGS_ID").get(null);
        } catch (IllegalAccessException error) {
            throw new IllegalStateException("Missing native entity flags", error);
        }
    }

    static List<BlockPos> scanChunkLootBlocks(World world, int cx, int cz, BlockPos center) {
        ServerLevel level = (ServerLevel) BukkitAdaptor.adapt(world).minecraftWorld();
        LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null) return List.of();
        List<BlockPos> found = null;
        for (BlockEntity candidate : chunk.getBlockEntities().values()) {
            if (candidate.isRemoved()) continue;
            var pos = candidate.getBlockPos();
            // Eliminate distant blocks before any platform lookup or CE conversion.
            if (!WorldLiquorRules.treasure(center, pos.getX(), pos.getY(), pos.getZ())) continue;
            if (!unopened(candidate)) continue;
            if (found == null) found = new ArrayList<>();
            found.add(LocationUtils.fromBlockPos(pos));
        }
        return found == null ? List.of() : found;
    }

    private static boolean unopened(BlockEntity entity) {
        if (entity instanceof RandomizableContainerBlockEntity container) return container.getLootTable() != null;
        if (entity instanceof DecoratedPotBlockEntity pot) return pot.getLootTable() != null;
        return entity instanceof BrushableBlockEntity brush && readBrushLoot(brush) != null;
    }

    static boolean isMinecartContainer(Entity entity) {
        return Cart.TYPE.isInstance(CraftEntityProxy.INSTANCE.getEntity(entity));
    }

    static boolean isUnopenedMinecartContainer(Entity entity) {
        Object handle = CraftEntityProxy.INSTANCE.getEntity(entity);
        if (!Cart.TYPE.isInstance(handle)) {
            return false;
        }
        try {
            return Cart.LOOT.invokeExact(handle) != null;
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot inspect minecart loot table", error);
        }
    }

    private static Field declaredField(Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    private static MethodHandle brushLootGetter() {
        try {
            Field field = BrushableBlockEntity.class.getDeclaredField("lootTable");
            field.setAccessible(true);
            return MethodHandles.lookup().unreflectGetter(field)
                    .asType(MethodType.methodType(Object.class, BrushableBlockEntity.class));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    private static Object readBrushLoot(BrushableBlockEntity brush) {
        try {
            return DigSite.LOOT.invokeExact(brush);
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot inspect brushable loot table", error);
        }
    }

    private static MethodHandle firstPublicMethod(Class<?> owner, String... names) {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        for (String name : names) {
            try {
                return lookup.unreflect(owner.getMethod(name));
            } catch (NoSuchMethodException missing) {
                // Try fallback MC version method name
            } catch (IllegalAccessException error) {
                throw new IllegalStateException(error);
            }
        }
        throw new IllegalStateException("None of " + String.join("/", names) + " found on " + owner.getName());
    }
}
