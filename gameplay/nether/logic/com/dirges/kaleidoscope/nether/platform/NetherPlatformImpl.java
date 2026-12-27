package com.dirges.kaleidoscope.nether.platform;

import com.dirges.kaleidoscope.nether.consumption.NetherEffectRules;
import com.dirges.kaleidoscope.runtime.combat.ProjectileAttribution;
import com.dirges.kaleidoscope.runtime.compat.EntityClassResolver;
import com.dirges.kaleidoscope.runtime.compat.ItemCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.HitResult;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.damage.CraftDamageSourceProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.inventory.ItemStack;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/** Multi-version (1.21.1-26.3) NMS and ByteBuddy adapter for Kaleidoscope Nether. */
public final class NetherPlatformImpl implements NetherPlatform {
    private static final MethodHandle BLAZE_SUPER_HIT = resolveBlazeSuperHit();
    private static final MethodHandle HIT_CANCELLED = resolveHitCancelled();

    private static MethodHandle resolveBlazeSuperHit() {
        try {
            Class<?> snowball = EntityClassResolver.snowball();
            return MethodHandles.privateLookupIn(snowball, MethodHandles.lookup())
                    .findSpecial(Projectile.class, "onHit", MethodType.methodType(void.class, HitResult.class), snowball)
                    .asType(MethodType.methodType(void.class, Object.class, Object.class));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot bind Projectile.onHit for Snowball", error);
        }
    }

    private static MethodHandle resolveHitCancelled() {
        try {
            return MethodHandles.privateLookupIn(Projectile.class, MethodHandles.lookup())
                    .findGetter(Projectile.class, "hitCancelled", boolean.class)
                    .asType(MethodType.methodType(boolean.class, Object.class));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot bind Projectile.hitCancelled", error);
        }
    }

    private static net.minecraft.world.entity.LivingEntity nativeLiving(LivingEntity actor) {
        return (net.minecraft.world.entity.LivingEntity) BukkitAdaptor.adapt(actor).minecraftEntity();
    }

    @Override
    public boolean inNether(LivingEntity actor) {
        return BukkitAdaptor.adapt(actor).minecraftEntity() instanceof Entity entity
                && entity.level().dimension().equals(Level.NETHER);
    }

    @Override
    public void tickStarBlessingHealing(Player player) {
        if (!Bukkit.isOwnedByCurrentRegion(player) || !player.isValid() || player.isDead()) {
            return;
        }
        net.minecraft.world.entity.LivingEntity actor = nativeLiving(player);
        if (actor.tickCount % 10 != 0) {
            return;
        }
        actor.heal(NetherEffectRules.starBlessingHeal(actor.getMaxHealth()));
    }

    @Override
    public int nativeTickCount(LivingEntity actor) {
        return nativeLiving(actor).tickCount;
    }

    @Override
    public int armor(Object nativeLivingEntity) {
        return ((net.minecraft.world.entity.LivingEntity) nativeLivingEntity).getArmorValue();
    }

    @Override
    public LivingEntity attacker(Object nativeDamageSource) {
        net.minecraft.world.damagesource.DamageSource source = (net.minecraft.world.damagesource.DamageSource) nativeDamageSource;
        Entity actor = source.getEntity();
        if (actor != null && EntityProxy.INSTANCE.getBukkitEntity(actor) instanceof LivingEntity living) {
            return living;
        }
        Entity projectile = source.getDirectEntity();
        if (projectile == null || (actor != null && actor != projectile)
                || !(EntityProxy.INSTANCE.getBukkitEntity(projectile) instanceof org.bukkit.entity.Projectile arrow)) {
            return null;
        }
        return ProjectileAttribution.foreignOwner(arrow);
    }

    @Override
    public boolean horizontal(LivingEntity actor) {
        return nativeLiving(actor).horizontalCollision;
    }

    @Override
    public boolean suppressSliding(LivingEntity actor) {
        return nativeLiving(actor).isSuppressingSlidingDownLadder();
    }

    @Override
    public boolean isFireDamage(DamageSource source) {
        return ((net.minecraft.world.damagesource.DamageSource) CraftDamageSourceProxy.INSTANCE.getHandle(source))
                .is(DamageTypeTags.IS_FIRE);
    }

    @Override
    public org.bukkit.block.Block below(LivingEntity actor, boolean affectsMovement) {
        net.minecraft.world.entity.LivingEntity nativeActor = nativeLiving(actor);
        BlockPos pos = affectsMovement ? nativeActor.getBlockPosBelowThatAffectsMyMovement() : nativeActor.getOnPos();
        Location location = new Location(actor.getWorld(), pos.getX(), pos.getY(), pos.getZ());
        return Bukkit.isOwnedByCurrentRegion(location) && actor.getWorld().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)
                ? location.getBlock()
                : null;
    }

    @Override
    public float friction(org.bukkit.block.Block block) {
        return ((Block) BlockStateUtils.getBlockOwner(BlockStateUtils.blockDataToBlockState(block.getBlockData()))).getFriction();
    }

    @Override
    public void stopTargeting(Mob mob) {
        mob.setTarget(null);
        net.minecraft.world.entity.Mob nativeMob = (net.minecraft.world.entity.Mob) nativeLiving(mob);
        for (WrappedGoal goal : nativeMob.targetSelector.getAvailableGoals()) {
            goal.stop();
        }
        nativeMob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
    }

    @Override
    public void igniteForSeconds(Player player, float seconds) {
        ((Entity) CraftEntityProxy.INSTANCE.getEntity(player)).igniteForSeconds(seconds);
    }

    @Override
    public boolean hasItemCooldown(Player player, ItemStack stack) {
        return ItemCompat.hasCooldown(player, stack);
    }

    @Override
    public void setItemCooldown(Player player, ItemStack stack, int ticks) {
        ItemCompat.setCooldown(player, stack, ticks);
    }

    @Override
    public boolean isAffectedByPotions(LivingEntity target) {
        return ((net.minecraft.world.entity.LivingEntity) CraftEntityProxy.INSTANCE.getEntity(target)).isAffectedByPotions();
    }

    @Override
    public boolean canReceiveEffect(Object nativeLivingEntity, Object nativeMobEffectInstance) {
        return ((net.minecraft.world.entity.LivingEntity) nativeLivingEntity)
                .canBeAffected((MobEffectInstance) nativeMobEffectInstance);
    }

    @Override
    public void setCloudOwner(AreaEffectCloud cloud, Object nativeOwner) {
        if (nativeOwner instanceof net.minecraft.world.entity.LivingEntity livingOwner) {
            ((net.minecraft.world.entity.AreaEffectCloud) CraftEntityProxy.INSTANCE.getEntity(cloud)).setOwner(livingOwner);
        }
    }

    @Override
    public void shootFromRotation(Snowball projectile, Object nativeShooter, float pitch, float yaw, float roll, float speed, float divergence) {
        ((Projectile) BukkitAdaptor.adapt(projectile).minecraftEntity())
                .shootFromRotation((Entity) nativeShooter, pitch, yaw, roll, speed, divergence);
    }

    @Override
    public boolean dispatchBlazeSuperHit(Object rawProjectile, Object hitResult) {
        try {
            BLAZE_SUPER_HIT.invokeExact(rawProjectile, hitResult);
            return (boolean) HIT_CANCELLED.invokeExact(rawProjectile);
        } catch (Throwable error) {
            throw new IllegalStateException("Cannot dispatch source projectile hit", error);
        }
    }

    @Override
    public ActiveHook installSpeedHook(Function<Object, Float> speedCallback, BooleanSupplier speedActive) {
        return new NetherSpeedHook(speedCallback, speedActive);
    }

    @Override
    public ActiveHook installBlazeHeartHooks(Consumer<Object> tick, BiPredicate<Object, Object> hit,
                                             Predicate<Object> skipEntityHit, BooleanSupplier active) {
        return new BlazeHeartCompat(tick, hit, skipEntityHit, active);
    }

    @Override
    public AutoCloseable installBlowgunHooks(Function<Object, AutoCloseable> scope, IntFunction<Float> power) {
        return new BlowgunCompat(scope, power);
    }

    @Override
    public ActiveHook installPoisonCloudHooks(ClassLoader loader, Predicate<Object> marked, BiPredicate<Object, Object> eligible,
                                              Predicate<Object[]> guard, BiConsumer<Object, Object> effect, BooleanSupplier active) {
        return new PoisonCloudHooks(loader, marked, eligible, guard, effect, active);
    }
}
