package com.dirges.kaleidoscope.worldliquor.platform;

import com.dirges.kaleidoscope.worldliquor.consumption.RespawnCoordinates;
import com.dirges.kaleidoscope.worldliquor.consumption.GravityHookSession;
import java.util.List;
import java.util.function.BiFunction;
import com.dirges.kaleidoscope.runtime.compat.InputCompat;
import com.dirges.kaleidoscope.runtime.compat.RespawnCompat;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/**
 * Multi-version (1.21.1-26.3) compat facade for World Liquor effects, delegating to focused adapters
 * and shared {@code kaleidoscope-lib} bridges ({@link InputCompat}, {@link RespawnCompat}).
 */
public final class WorldLiquorEffectCompat implements WorldLiquorEffectBridge {
    public WorldLiquorEffectCompat() { }

    @Override
    public void explodeTnt(LivingEntity entity, double x, double y, double z, float power) {
        WorldLiquorCombatCompat.explodeTnt(entity, x, y, z, power);
    }

    @Override
    public void playerCrit(Player player, LivingEntity target) {
        WorldLiquorCombatCompat.playerCrit(player, target);
    }

    @Override
    public void sendCritParticles(World world, double x, double y, double z) {
        WorldLiquorCombatCompat.sendCritParticles(world, x, y, z);
    }

    @Override
    public RespawnCoordinates respawnTarget(Player player) {
        RespawnCompat.RespawnPoint target = RespawnCompat.respawnTarget(player);
        return target == null ? null : new RespawnCoordinates(target.world(), target.x(), target.y(), target.z());
    }

    @Override
    public boolean isRespawnPositionSafe(World world, int x, int y, int z) {
        return RespawnCompat.isPositionSafe(world, x, y, z);
    }

    @Override
    public Object adjustWaterWalk(Object nativeActor, Object original, LivingEntity entity) {
        return WorldLiquorCombatCompat.adjustWaterWalk(nativeActor, original, entity);
    }

    @Override
    public Object reverseGravityEye(Object original, double offset) {
        return InvertedGravityHooks.reverseGravityEye(original, offset);
    }

    @Override
    public double[] entityDeltaMovement(Object actor) {
        return InvertedGravityHooks.entityDeltaMovement(actor);
    }

    @Override
    public void setEntityOnGround(Object actor, boolean onGround) {
        InvertedGravityHooks.setEntityOnGround(actor, onGround);
    }

    @Override
    public boolean worldHasCollision(World world, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        return InvertedGravityHooks.worldHasCollision(world, minX, minY, minZ, maxX, maxY, maxZ);
    }

    @Override
    public GravityHookSession installReverseGravity(ClassLoader pluginLoader, BiFunction<Object, Object, Object> handler) {
        return InvertedGravityHooks.install(pluginLoader, handler);
    }

    @Override
    public boolean isEnemy(Entity entity) {
        return WorldLiquorSensingCompat.isEnemy(entity);
    }

    @Override
    public Object sharedFlagsAccessor() {
        return WorldLiquorSensingCompat.sharedFlagsAccessor();
    }

    @Override
    public List<BlockPos> scanChunkLootBlocks(World world, int cx, int cz, BlockPos center) {
        return WorldLiquorSensingCompat.scanChunkLootBlocks(world, cx, cz, center);
    }

    @Override
    public boolean isMinecartContainer(Entity entity) {
        return WorldLiquorSensingCompat.isMinecartContainer(entity);
    }

    @Override
    public boolean isUnopenedMinecartContainer(Entity entity) {
        return WorldLiquorSensingCompat.isUnopenedMinecartContainer(entity);
    }

    @Override
    public int playerInputFlags(Player player) {
        return InputCompat.jumpForwardFlags(player);
    }
}
