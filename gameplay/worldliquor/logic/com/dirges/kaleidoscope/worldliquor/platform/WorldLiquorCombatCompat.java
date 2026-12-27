package com.dirges.kaleidoscope.worldliquor.platform;

import com.dirges.kaleidoscope.tavern.drinking.WaterSurfaceGeometry;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/** Multi-version combat, explosion, and water-walking NMS operations for World Liquor effects. */
final class WorldLiquorCombatCompat {
    // Level.explode returns Explosion on MC 1.21.1 and void on MC 1.21.2+; adapt return type to void.
    private static final MethodHandle LEVEL_EXPLODE = resolveExplode();

    private WorldLiquorCombatCompat() { }

    static void explodeTnt(LivingEntity entity, double x, double y, double z, float power) {
        Level level = (Level) CraftWorldProxy.INSTANCE.getWorld(entity.getWorld());
        net.minecraft.world.entity.Entity actor = (net.minecraft.world.entity.Entity) CraftEntityProxy.INSTANCE.getEntity(entity);
        try {
            LEVEL_EXPLODE.invokeExact(level, actor, x, y, z, power, false, Level.ExplosionInteraction.TNT);
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot execute World Liquor TNT-mode explosion", error);
        }
    }

    static void playerCrit(Player player, LivingEntity target) {
        ((net.minecraft.world.entity.player.Player) CraftEntityProxy.INSTANCE.getEntity(player))
                .crit((net.minecraft.world.entity.Entity) CraftEntityProxy.INSTANCE.getEntity(target));
    }

    static void sendCritParticles(World world, double x, double y, double z) {
        ServerLevel level = (ServerLevel) CraftWorldProxy.INSTANCE.getWorld(world);
        level.sendParticles(ParticleTypes.CRIT, x, y, z, 0, 0d, -0.1d, 0d, 1d);
    }

    static Object adjustWaterWalk(Object nativeActor, Object original, LivingEntity entity) {
        if (!(nativeActor instanceof net.minecraft.world.entity.LivingEntity actor) || !(original instanceof Vec3 movement)) {
            return original;
        }
        double oldY = movement.y;
        if (!Double.isFinite(oldY) || oldY > 0 || actor.isUnderWater() || actor.isShiftKeyDown()) {
            return original;
        }
        var location = entity.getLocation();
        var world = entity.getWorld();
        var box = entity.getBoundingBox();
        var bounds = new WaterSurfaceGeometry.Bounds(
                box.getMinX() - .5, box.getMinY() - .5, box.getMinZ() - .5,
                box.getMaxX() + .5, box.getMaxY() + .5, box.getMaxZ() + .5);
        Level level = actor.level();
        net.minecraft.core.BlockPos.MutableBlockPos cursor = new net.minecraft.core.BlockPos.MutableBlockPos();
        double nextY = oldY;
        int bx = location.getBlockX(), by = location.getBlockY(), bz = location.getBlockZ();
        int minY = world.getMinHeight(), maxY = world.getMaxHeight();
        int previousX = Integer.MIN_VALUE, previousZ = Integer.MIN_VALUE;
        boolean readable = false;
        for (var offset : WaterSurfaceGeometry.OFFSETS) {
            int x = bx + offset.x(), y = by + offset.y(), z = bz + offset.z();
            if (y < minY || y >= maxY || !WaterSurfaceGeometry.overlapsColumn(bounds, x, z)) continue;
            int cx = x >> 4, cz = z >> 4;
            if (cx != previousX || cz != previousZ) {
                previousX = cx;
                previousZ = cz;
                readable = Bukkit.isOwnedByCurrentRegion(world, cx, cz) && world.isChunkLoaded(cx, cz);
            }
            if (!readable) continue;
            var fluid = level.getFluidState(cursor.set(x, y, z));
            if (fluid.isEmpty() || !fluid.is(FluidTags.WATER)) {
                continue;
            }
            double ownHeight = fluid.getOwnHeight();
            if (WaterSurfaceGeometry.intersectsHeight(bounds, y, ownHeight)) {
                nextY = WaterSurfaceGeometry.raise(nextY, location.getY(), y, ownHeight);
            }
        }
        if (nextY <= oldY) {
            return original;
        }
        actor.setOnGround(true);
        actor.resetFallDistance();
        return new Vec3(movement.x, nextY, movement.z);
    }

    private static MethodHandle resolveExplode() {
        try {
            Method method = Level.class.getMethod("explode",
                    net.minecraft.world.entity.Entity.class, double.class, double.class, double.class,
                    float.class, boolean.class, Level.ExplosionInteraction.class);
            return MethodHandles.publicLookup().unreflect(method).asType(MethodType.methodType(
                    void.class, Level.class, net.minecraft.world.entity.Entity.class,
                    double.class, double.class, double.class, float.class, boolean.class,
                    Level.ExplosionInteraction.class));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot resolve Level.explode", error);
        }
    }
}
