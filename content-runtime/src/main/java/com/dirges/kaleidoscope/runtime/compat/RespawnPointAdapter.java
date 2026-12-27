package com.dirges.kaleidoscope.runtime.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import com.dirges.kaleidoscope.runtime.scheduler.SafeScheduler;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Multi-version (MC 1.21.1-26.3) NMS implementation backing {@link RespawnCompat}.
 */
public final class RespawnPointAdapter {
    private RespawnPointAdapter() { }

    private interface Finder {
        ServerPlayer.RespawnPosAngle find(ServerLevel level);
    }

    private record SnapshotImpl(Location hintBlock, Finder finder) implements RespawnCompat.RespawnSnapshot {
        @Override
        public void resolve(Plugin plugin, Consumer<Location> onFound) {
            if (this.hintBlock == null || !this.hintBlock.isWorldLoaded() || !plugin.isEnabled()) {
                return;
            }
            World world = this.hintBlock.getWorld();
            int x = this.hintBlock.getBlockX() >> 4;
            int z = this.hintBlock.getBlockZ() >> 4;
            Runnable loaded = () -> {
                if (plugin.isEnabled() && Bukkit.getWorld(world.getUID()) == world) {
                    SafeScheduler.runRegionOrNow(plugin, world, x, z, () -> validate(plugin, world, x, z, onFound));
                }
            };
            if (VersionHelper.isOrAbove1_21_5) {
                world.getChunksAtAsync(x - 1, z - 1, x + 1, z + 1, false, loaded);
            } else {
                CompletableFuture<?>[] chunks = new CompletableFuture<?>[9];
                int i = 0;
                for (int cx = x - 1; cx <= x + 1; cx++) {
                    for (int cz = z - 1; cz <= z + 1; cz++) {
                        chunks[i++] = world.getChunkAtAsync(cx, cz);
                    }
                }
                CompletableFuture.allOf(chunks).thenRun(loaded).exceptionally(error -> {
                    plugin.getLogger().log(java.util.logging.Level.WARNING, "Cannot load respawn destination chunks", error);
                    return null;
                });
            }
        }

        private void validate(Plugin plugin, World world, int x, int z, Consumer<Location> onFound) {
            if (!plugin.isEnabled()
                    || Bukkit.getWorld(world.getUID()) != world
                    || !Bukkit.isOwnedByCurrentRegion(world, x, z, 1)) {
                return;
            }
            for (int cx = x - 1; cx <= x + 1; cx++) {
                for (int cz = z - 1; cz <= z + 1; cz++) {
                    if (!world.isChunkLoaded(cx, cz)) {
                        return;
                    }
                }
            }
            ServerLevel level = (ServerLevel) CraftWorldProxy.INSTANCE.getWorld(world);
            ServerPlayer.RespawnPosAngle result = this.finder.find(level);
            if (result != null) {
                Vec3 pos = result.position();
                onFound.accept(new Location(world, pos.x, pos.y, pos.z));
            }
        }
    }

    @SuppressWarnings("deprecation")
    public static RespawnCompat.RespawnSnapshot snapshot(Player player) {
        ServerPlayer handle = (ServerPlayer) CraftEntityProxy.INSTANCE.getEntity(player);
        Finder finder = VersionHelper.isOrAbove1_21_5 ? Modern.snapshot(handle) : Legacy.snapshot(handle);
        if (finder == null) {
            return null;
        }
        Location block = VersionHelper.isOrAbove1_21_6
                ? player.getRespawnLocation()
                : player.getPotentialBedLocation();
        return new SnapshotImpl(block, finder);
    }

    @SuppressWarnings("unchecked")
    public static RespawnCompat.RespawnPoint respawnTarget(Player player) {
        MinecraftServer server = MinecraftServer.getServer();
        ServerPlayer nativePlayer = (ServerPlayer) CraftEntityProxy.INSTANCE.getEntity(player);
        try {
            if (RawAccess.GET_RESPAWN_CONFIG != null) {
                Object cfg = RawAccess.GET_RESPAWN_CONFIG.invoke(nativePlayer);
                Object data = (cfg == null || RawAccess.CFG_RESPAWN_DATA == null)
                        ? cfg
                        : RawAccess.CFG_RESPAWN_DATA.invoke(cfg);
                ServerLevel level = data == null
                        ? server.overworld()
                        : server.getLevel((ResourceKey<Level>) RawAccess.DATA_DIMENSION.invoke(data));
                if (level == null) {
                    return null;
                }
                BlockPos pos;
                if (data != null) {
                    pos = (BlockPos) RawAccess.DATA_POS.invoke(data);
                } else if (RawAccess.LEVEL_RESPAWN_DATA != null && RawAccess.DATA_POS != null) {
                    pos = (BlockPos) RawAccess.DATA_POS.invoke(RawAccess.LEVEL_RESPAWN_DATA.invoke(level));
                } else {
                    pos = (BlockPos) RawAccess.LEVEL_SHARED_SPAWN_POS.invoke(level);
                }
                return new RespawnCompat.RespawnPoint(level.getWorld(), pos.getX(), pos.getY(), pos.getZ());
            }
            ResourceKey<Level> dimension = RawAccess.LEGACY_DIMENSION != null
                    ? (ResourceKey<Level>) RawAccess.LEGACY_DIMENSION.invoke(nativePlayer)
                    : null;
            BlockPos respawnPos = RawAccess.LEGACY_POS != null
                    ? (BlockPos) RawAccess.LEGACY_POS.invoke(nativePlayer)
                    : null;
            ServerLevel level = dimension == null ? server.overworld() : server.getLevel(dimension);
            if (level == null) {
                return null;
            }
            BlockPos pos = respawnPos != null
                    ? respawnPos
                    : (BlockPos) RawAccess.LEVEL_SHARED_SPAWN_POS.invoke(level);
            return new RespawnCompat.RespawnPoint(level.getWorld(), pos.getX(), pos.getY(), pos.getZ());
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot read raw player respawn point", error);
        }
    }

    public static boolean isPositionSafe(World world, int x, int y, int z) {
        ServerLevel level = (ServerLevel) CraftWorldProxy.INSTANCE.getWorld(world);
        BlockPos feet = new BlockPos(x, y, z);
        BlockPos head = new BlockPos(x, y + 1, z);
        BlockPos floor = new BlockPos(x, y - 1, z);
        if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                || !level.getBlockState(head).getCollisionShape(level, head).isEmpty()) {
            return false;
        }
        BlockState below = level.getBlockState(floor);
        return below.isSolid() || below.liquid();
    }

    private static final class RawAccess {
        // Resolve the version-specific return types once, without invoking a player accessor.
        private static Method optionalMethod(Class<?> owner, String name) {
            if (owner == null) return null;
            try {
                return owner.getMethod(name);
            } catch (NoSuchMethodException absent) {
                return null;
            }
        }

        private static Class<?> resultType(Method method) {
            return method == null ? null : method.getReturnType();
        }

        static final Method GET_RESPAWN_CONFIG = optionalMethod(ServerPlayer.class, "getRespawnConfig");
        static final Method CFG_RESPAWN_DATA = optionalMethod(resultType(GET_RESPAWN_CONFIG), "respawnData");
        private static final Class<?> DATA = resultType(CFG_RESPAWN_DATA != null ? CFG_RESPAWN_DATA : GET_RESPAWN_CONFIG);
        static final Method DATA_DIMENSION = optionalMethod(DATA, "dimension");
        static final Method DATA_POS = optionalMethod(DATA, "pos");
        static final Method LEVEL_RESPAWN_DATA = DATA == null ? null : optionalMethod(ServerLevel.class, "getRespawnData");
        static final Method LEVEL_SHARED_SPAWN_POS = optionalMethod(ServerLevel.class, "getSharedSpawnPos");
        static final Method LEGACY_DIMENSION = DATA != null ? null : optionalMethod(ServerPlayer.class, "getRespawnDimension");
        static final Method LEGACY_POS = DATA != null ? null : optionalMethod(ServerPlayer.class, "getRespawnPosition");
    }

    private static final class Modern {
        static Finder snapshot(ServerPlayer handle) {
            ServerPlayer.RespawnConfig config = handle.getRespawnConfig();
            return config == null
                    ? null
                    : level -> ServerPlayer.findRespawnAndUseSpawnBlock(level, config, false).orElse(null);
        }
    }

    private static final class Legacy {
        private static final MethodHandle POSITION;
        private static final MethodHandle ANGLE;
        private static final MethodHandle FORCED;
        private static final MethodHandle FIND;

        static {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            try {
                POSITION = lookup.findVirtual(ServerPlayer.class, "getRespawnPosition", MethodType.methodType(BlockPos.class));
                ANGLE = lookup.findVirtual(ServerPlayer.class, "getRespawnAngle", MethodType.methodType(float.class));
                FORCED = lookup.findVirtual(ServerPlayer.class, "isRespawnForced", MethodType.methodType(boolean.class));
                FIND = lookup.findStatic(ServerPlayer.class, "findRespawnAndUseSpawnBlock", MethodType.methodType(
                        Optional.class, ServerLevel.class, BlockPos.class, float.class, boolean.class, boolean.class));
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Cannot bind legacy respawn lookup", error);
            }
        }

        static Finder snapshot(ServerPlayer handle) {
            try {
                BlockPos position = (BlockPos) POSITION.invokeExact(handle);
                if (position == null) {
                    return null;
                }
                BlockPos pos = position.immutable();
                float angle = (float) ANGLE.invokeExact(handle);
                boolean forced = (boolean) FORCED.invokeExact(handle);
                return level -> find(level, pos, angle, forced);
            } catch (RuntimeException | Error error) {
                throw error;
            } catch (Throwable error) {
                throw new IllegalStateException("Cannot read legacy respawn configuration", error);
            }
        }

        private static ServerPlayer.RespawnPosAngle find(ServerLevel level, BlockPos pos, float angle, boolean forced) {
            try {
                Optional<?> result = (Optional<?>) FIND.invokeExact(
                        level, pos, angle, forced, !VersionHelper.isOrAbove1_21_2);
                return (ServerPlayer.RespawnPosAngle) result.orElse(null);
            } catch (RuntimeException | Error error) {
                throw error;
            } catch (Throwable error) {
                throw new IllegalStateException("Cannot validate legacy respawn location", error);
            }
        }
    }
}
