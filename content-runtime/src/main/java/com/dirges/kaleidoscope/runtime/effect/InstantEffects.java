package com.dirges.kaleidoscope.runtime.effect;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import org.bukkit.entity.LivingEntity;
import org.bukkit.potion.PotionEffectType;
import java.lang.reflect.Method;

/** Drink effects must invoke native instantaneous effects once, never add a repeating potion. */
final class InstantEffects {
    private static final Method TO_NATIVE;
    private static final Method APPLY;
    private static final Method LEVEL;
    static {
        try {
            Class<?> entity = Class.forName("net.minecraft.world.entity.Entity");
            TO_NATIVE = Class.forName("org.bukkit.craftbukkit.potion.CraftPotionEffectType").getMethod("bukkitToMinecraft", PotionEffectType.class);
            APPLY = Class.forName("net.minecraft.world.effect.MobEffect").getMethod("applyInstantaneousEffect",
                    Class.forName("net.minecraft.server.level.ServerLevel"), entity, entity,
                    Class.forName("net.minecraft.world.entity.LivingEntity"), int.class, double.class);
            LEVEL = entity.getMethod("level");
        } catch (ReflectiveOperationException error) { throw new ExceptionInInitializerError(error); }
    }
    private InstantEffects() { }
    static void apply(LivingEntity target, PotionEffectType type, int amplifier) {
        try {
            Object entity = BukkitAdaptor.adapt(target).minecraftEntity();
            APPLY.invoke(TO_NATIVE.invoke(null, type), LEVEL.invoke(entity), entity, entity, entity, amplifier, 1.0);
        } catch (ReflectiveOperationException error) { throw new IllegalStateException("Native instant drink effect failed: " + type.getKey(), error); }
    }
}
