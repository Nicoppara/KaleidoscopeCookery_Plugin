package com.dirges.kaleidoscope.nether.platform;

import com.dirges.kaleidoscope.runtime.compat.EntityClassResolver;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;

import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;

import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.namedOneOf;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/** Tick and both hit callbacks share one activation bit for the same projectile set. */
final class BlazeHeartCompat implements NetherPlatform.ActiveHook {
    private static final String THROWABLE = "net.minecraft.world.entity.projectile.ThrowableProjectile";
    private final ServerHookManager.SlottedHook hook;
    private final BooleanSupplier activeCheck;

    BlazeHeartCompat(Consumer<Object> tick, BiPredicate<Object, Object> hit,
                     Predicate<Object> skipEntityHit, BooleanSupplier activeCheck) {
        Class<?> snowball = EntityClassResolver.snowball();
        // 26.4 moved both hit callbacks to a base shared with other projectiles.
        Class<?> owner = snowball.getSuperclass().getSimpleName().equals("ThrowableBallProjectile")
                ? snowball.getSuperclass() : snowball;
        BiPredicate<Object, Object> onHit = (actor, result) -> snowball.isInstance(actor) && hit.test(actor, result);
        Predicate<Object> onEntity = actor -> snowball.isInstance(actor) && skipEntityHit.test(actor);
        EntityClassResolver.resolve(THROWABLE);
        this.activeCheck = activeCheck;
        this.hook = ServerHookManager.installSlotted(snowball.getClassLoader(), "kaleidoscope_nether:blaze_heart",
                new Object[]{tick, onHit, onEntity}, namedOneOf(THROWABLE, owner.getName()), 2,
                false, activeCheck.getAsBoolean(),
                slot -> (builder, type, loader, module, domain) -> visitor(builder, slot));
    }

    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder, int slot) {
        if (builder.toTypeDescription().getName().equals(THROWABLE)) {
            return builder.visit(ServerHookManager.adviceForSlot(Tick.class, slot)
                    .on(named("tick").and(takesArguments(0))));
        }
        return builder.visit(ServerHookManager.adviceForSlot(Hit.class, slot)
                        .on(named("onHit").and(takesArguments(1))))
                .visit(ServerHookManager.adviceForSlot(EntityHit.class, slot)
                        .on(named("onHitEntity").and(takesArguments(1))));
    }

    @Override public synchronized void syncActive() {
        hook.setActive(activeCheck.getAsBoolean());
    }

    @Override public void close() {
        hook.close();
    }

    public static final class Tick {
        @Advice.OnMethodExit
        @SuppressWarnings({"rawtypes", "unchecked"})
        public static void exit(@Advice.This Object raw, @ServerHookManager.HookSlot int slot) {
            if ((ServerCallbackRegistry.activeMask & (1L << slot)) == 0L) {
                return;
            }
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            if (callbacks != null && callbacks[0] instanceof Consumer tick) {
                tick.accept(raw);
            }
        }
    }

    public static final class Hit {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        @SuppressWarnings({"rawtypes", "unchecked"})
        public static boolean enter(@Advice.This Object raw, @Advice.Argument(0) Object result, @ServerHookManager.HookSlot int slot) {
            if ((ServerCallbackRegistry.activeMask & (1L << slot)) == 0L) {
                return false;
            }
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            return callbacks != null && callbacks[1] instanceof BiPredicate hit && hit.test(raw, result);
        }
    }

    public static final class EntityHit {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        @SuppressWarnings({"rawtypes", "unchecked"})
        public static boolean enter(@Advice.This Object raw, @ServerHookManager.HookSlot int slot) {
            if ((ServerCallbackRegistry.activeMask & (1L << slot)) == 0L) {
                return false;
            }
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            return callbacks != null && callbacks[2] instanceof Predicate hit && hit.test(raw);
        }
    }
}
