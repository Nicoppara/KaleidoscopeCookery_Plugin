package com.dirges.kaleidoscope.nether.platform;

import org.bukkit.block.Block;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.inventory.ItemStack;

import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * Strongly typed boundary between Paper-1.21.1-clean main code and multi-version NMS/ByteBuddy compat adapters.
 */
public interface NetherPlatform {
    interface ActiveHook extends AutoCloseable {
        void syncActive();

        @Override
        void close();
    }

    static NetherPlatform load() {
        return new com.dirges.kaleidoscope.nether.platform.NetherPlatformImpl();
    }

    boolean inNether(LivingEntity actor);

    void tickStarBlessingHealing(Player player);

    int nativeTickCount(LivingEntity actor);

    int armor(Object nativeLivingEntity);

    LivingEntity attacker(Object nativeDamageSource);

    boolean horizontal(LivingEntity actor);

    boolean suppressSliding(LivingEntity actor);

    boolean isFireDamage(DamageSource source);

    Block below(LivingEntity actor, boolean affectsMovement);

    float friction(Block block);

    void stopTargeting(Mob mob);

    void igniteForSeconds(Player player, float seconds);

    boolean hasItemCooldown(Player player, ItemStack stack);

    void setItemCooldown(Player player, ItemStack stack, int ticks);

    boolean isAffectedByPotions(LivingEntity target);

    boolean canReceiveEffect(Object nativeLivingEntity, Object nativeMobEffectInstance);

    void setCloudOwner(AreaEffectCloud cloud, Object nativeOwner);

    void shootFromRotation(Snowball projectile, Object nativeShooter, float pitch, float yaw, float roll, float speed, float divergence);

    boolean dispatchBlazeSuperHit(Object rawProjectile, Object hitResult);

    ActiveHook installSpeedHook(Function<Object, Float> speedCallback, BooleanSupplier speedActive);

    ActiveHook installBlazeHeartHooks(Consumer<Object> tick, BiPredicate<Object, Object> hit,
                                      Predicate<Object> skipEntityHit, BooleanSupplier active);

    AutoCloseable installBlowgunHooks(Function<Object, AutoCloseable> scope, IntFunction<Float> power);

    ActiveHook installPoisonCloudHooks(ClassLoader loader, Predicate<Object> marked, BiPredicate<Object, Object> eligible,
                                       Predicate<Object[]> guard, BiConsumer<Object, Object> effect, BooleanSupplier active);
}
