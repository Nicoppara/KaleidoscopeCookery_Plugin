package com.dirges.kaleidoscope.tavern.serving;

import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager.HookSlot;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.Bukkit;

import static com.dirges.kaleidoscope.runtime.compat.ServerHookManager.adviceForSlot;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

import java.util.function.Consumer;
import java.util.function.Predicate;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Projectile;
import org.bukkit.persistence.PersistentDataType;

/** Only tagged snowballs skip damage. Fire runs after native block interaction. */
public final class NativeMolotovHitBridge implements AutoCloseable {
    private static final NamespacedKey MARKER = new NamespacedKey("kaleidoscope_tavern", "molotov_projectile");
    private final ServerHookManager.SlottedHook hook;

    NativeMolotovHitBridge(Consumer<Projectile> onHit) {
        String revision=com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().revision();
        String name = "net.minecraft.world.entity.projectile."+(java.util.Set.of("v1_21_R2","v1_21_R3","v1_21_R4","v1_21_R5","v1_21_R6").contains(revision)?"":"throwableitemprojectile.")+"Snowball";
        Predicate<Object> tagged = raw -> carrier(raw) != null;
        Consumer<Object> hit = raw -> {
            Projectile projectile = carrier(raw);
            if (projectile != null) onHit.accept(projectile);
        };
        hook = ServerHookManager.installSlotted(EntityProxy.CLASS.getClassLoader(), "tavern:molotov_hit",
                new Object[]{tagged, hit}, named(name), 1,
                slot -> (builder, type, loader, module, domain) -> builder
                        .visit(adviceForSlot(DamageAdvice.class, slot).on(named("onHitEntity").and(takesArguments(1))))
                        .visit(adviceForSlot(HitAdvice.class, slot).on(named("onHit").and(takesArguments(1)))));
    }

    private static Projectile carrier(Object raw) {
        return EntityProxy.INSTANCE.getBukkitEntity(raw) instanceof Projectile projectile
                && projectile.getPersistentDataContainer().has(MARKER, PersistentDataType.BYTE) ? projectile : null;
    }

    @Override public void close() { hook.close(); }

    public static final class DamageAdvice {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        @SuppressWarnings("unchecked")
        public static boolean enter(@Advice.This Object entity, @HookSlot int slot) {
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            return callbacks != null && ((Predicate<Object>) callbacks[0]).test(entity);
        }
    }

    public static final class HitAdvice {
        @Advice.OnMethodExit
        @SuppressWarnings("unchecked")
        public static void exit(@Advice.This Object entity, @HookSlot int slot) {
            try {
                Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
                if (callbacks != null) ((Consumer<Object>) callbacks[1]).accept(entity);
            } catch (Throwable error) {
                Bukkit.getLogger().log(java.util.logging.Level.SEVERE, "Native molotov hit callback failed", error);
            }
        }
    }
}
