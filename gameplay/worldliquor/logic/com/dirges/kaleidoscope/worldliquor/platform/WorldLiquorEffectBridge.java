package com.dirges.kaleidoscope.worldliquor.platform;

import com.dirges.kaleidoscope.worldliquor.consumption.RespawnCoordinates;
import com.dirges.kaleidoscope.worldliquor.consumption.GravityHookSession;
import java.util.List;
import java.util.function.BiFunction;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/** Main-side bridge isolating World Liquor NMS / ByteBuddy / Paper 1.21.2+ calls into compat sourceSet. */
public interface WorldLiquorEffectBridge {
    WorldLiquorEffectBridge INSTANCE = new com.dirges.kaleidoscope.worldliquor.platform.WorldLiquorEffectCompat();

    void explodeTnt(LivingEntity entity, double x, double y, double z, float power);

    void playerCrit(Player player, LivingEntity target);

    void sendCritParticles(World world, double x, double y, double z);

    RespawnCoordinates respawnTarget(Player player);

    boolean isRespawnPositionSafe(World world, int x, int y, int z);

    Object adjustWaterWalk(Object nativeActor, Object original, LivingEntity entity);

    Object reverseGravityEye(Object original, double offset);

    double[] entityDeltaMovement(Object actor);

    void setEntityOnGround(Object actor, boolean onGround);

    boolean worldHasCollision(World world, double minX, double minY, double minZ, double maxX, double maxY, double maxZ);

    GravityHookSession installReverseGravity(ClassLoader pluginLoader, BiFunction<Object, Object, Object> handler);

    boolean isEnemy(Entity entity);

    Object sharedFlagsAccessor();

    List<BlockPos> scanChunkLootBlocks(World world, int cx, int cz, BlockPos center);

    boolean isMinecartContainer(Entity entity);

    boolean isUnopenedMinecartContainer(Entity entity);

    int playerInputFlags(Player player);

}
