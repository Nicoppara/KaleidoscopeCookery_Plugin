package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager.HookSlot;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import static com.dirges.kaleidoscope.runtime.compat.ServerHookManager.adviceForSlot;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** Native use ticks keep the original food and cancellation paths. */
public final class HotFoodUseBridge implements AutoCloseable {
    // Inlined advice can only reference the server registry and JDK/Bukkit types.
    private static final int ACTOR = 0, HANDLE = 1, PRIMARY = 2, CLOCK = 3;
    private final ConcurrentMap<UUID, Integer> clock = new ConcurrentHashMap<>();
    private final ServerHookManager.SlottedHook hook;

    HotFoodUseBridge(KaleidoscopeGrillingPlugin plugin, BiFunction<String, Object[], Object> handler) {
        var gameplay = NativeGameplay.bridge();
        Function<Object, LivingEntity> actor = raw -> plugin.isEnabled() && raw != null
                && gameplay.bukkitEntity(raw) instanceof LivingEntity living ? living : null;
        BiPredicate<Object, Object> primary = gameplay::isUsingItem;
        hook = ServerHookManager.installSlotted(EntityProxy.CLASS.getClassLoader(), "grilling:hot_food_use",
                new Object[]{actor, handler, primary, clock},
                namedOneOf("net.minecraft.world.entity.LivingEntity", "net.minecraft.world.item.ItemStack"), 2,
                slot -> (builder, type, loader, module, domain) -> visitor(builder, type.getName(), slot));
    }

    public ConcurrentMap<UUID, Integer> clock() {
        return clock;
    }

    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder, String type, int slot) {
        return type.endsWith("ItemStack")
                ? builder.visit(adviceForSlot(FinishAdvice.class, slot).on(named("finishUsingItem").and(takesArguments(2))))
                : builder.visit(adviceForSlot(StartAdvice.class, slot).on(named("startUsingItem").and(takesArguments(2))))
                    .visit(adviceForSlot(CompleteAdvice.class, slot).on(named("completeUsingItem").and(takesArguments(0))))
                    .visit(adviceForSlot(StopAdvice.class, slot).on(named("stopUsingItem").and(takesArguments(0))))
                    .visit(adviceForSlot(ReleaseAdvice.class, slot).on(named("releaseUsingItem").and(takesArguments(0))))
                    .visit(adviceForSlot(ElapsedAdvice.class, slot).on(named("getTicksUsingItem").and(takesArguments(0))));
    }

    @Override public void close() {
        try { hook.close(); }
        finally { clock.clear(); }
    }

    public static final class ElapsedAdvice {
        @Advice.OnMethodExit
        @SuppressWarnings("unchecked")
        public static void exit(@Advice.FieldValue("uuid") UUID actor, @Advice.Return(readOnly = false) int value,
                                @HookSlot int slot) {
            if (value <= 0) return;
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            if (callbacks == null) return;
            var offsets = (ConcurrentMap<UUID, Integer>) callbacks[CLOCK];
            value = Math.max(0, value - offsets.getOrDefault(actor, 0));
        }
    }

    public static final class StartAdvice {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        @SuppressWarnings("unchecked")
        public static boolean enter(@Advice.This Object raw, @Advice.Argument(0) Object hand,
                                     @Advice.Argument(1) boolean force, @HookSlot int slot,
                                     @Advice.Local("actor") LivingEntity actor, @Advice.Local("wasUsing") boolean wasUsing,
                                     @Advice.Local("handler") BiFunction<String, Object[], Object> handler) {
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            if (callbacks == null) return false;
            actor = ((Function<Object, LivingEntity>) callbacks[ACTOR]).apply(raw);
            if (actor == null) return false;
            wasUsing = actor.hasActiveItem();
            handler = (BiFunction<String, Object[], Object>) callbacks[HANDLE];
            return Boolean.TRUE.equals(handler.apply("prepare", new Object[]{actor, ((Enum<?>) hand).name(), force, wasUsing}));
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class)
        public static void exit(@Advice.Enter boolean skipped, @Advice.Argument(1) boolean force,
                                @Advice.Thrown Throwable failure,
                                @Advice.FieldValue(value = "useItemRemaining", readOnly = false) int remaining,
                                @Advice.FieldValue(value = "totalEatTimeTicks", readOnly = false) int total,
                                @Advice.Local("actor") LivingEntity actor, @Advice.Local("wasUsing") boolean wasUsing,
                                @Advice.Local("handler") BiFunction<String, Object[], Object> handler) {
            if (skipped || handler == null) return;
            Object selected = handler.apply("start", new Object[]{actor, wasUsing, force, remaining, failure});
            if (selected instanceof Number ticks && ticks.intValue() > 0) {
                remaining = ticks.intValue();
                total = remaining;
            }
        }
    }

    public static final class CompleteAdvice {
        @Advice.OnMethodEnter
        @SuppressWarnings("unchecked")
        public static Object enter(@Advice.This Object raw, @HookSlot int slot,
                                   @Advice.Local("handler") BiFunction<String, Object[], Object> handler) {
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            if (callbacks == null) return null;
            var actor = ((Function<Object, LivingEntity>) callbacks[ACTOR]).apply(raw);
            if (actor == null) return null;
            handler = (BiFunction<String, Object[], Object>) callbacks[HANDLE];
            return handler.apply("begin", new Object[]{actor});
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class)
        public static void exit(@Advice.Enter Object token, @Advice.Thrown Throwable failure,
                                @Advice.Local("handler") BiFunction<String, Object[], Object> handler) {
            if (handler != null) handler.apply("end", new Object[]{token, failure});
        }
    }

    public static final class StopAdvice {
        @Advice.OnMethodExit
        @SuppressWarnings("unchecked")
        public static void exit(@Advice.This Object raw, @HookSlot int slot) {
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            if (callbacks == null) return;
            var actor = ((Function<Object, LivingEntity>) callbacks[ACTOR]).apply(raw);
            if (actor != null) ((BiFunction<String, Object[], Object>) callbacks[HANDLE]).apply("stop", new Object[]{actor});
        }
    }

    public static final class ReleaseAdvice {
        @Advice.OnMethodEnter
        @SuppressWarnings("unchecked")
        public static void enter(@Advice.This Object raw, @HookSlot int slot) {
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            if (callbacks == null) return;
            var actor = ((Function<Object, LivingEntity>) callbacks[ACTOR]).apply(raw);
            if (actor != null && !(actor instanceof Player)) {
                ((BiFunction<String, Object[], Object>) callbacks[HANDLE]).apply("before_release", new Object[]{actor});
            }
        }
    }

    public static final class FinishAdvice {
        @Advice.OnMethodEnter
        @SuppressWarnings("unchecked")
        public static Object enter(@Advice.This Object stack, @Advice.Argument(1) Object raw, @HookSlot int slot,
                                   @Advice.Local("primary") boolean primary,
                                   @Advice.Local("handler") BiFunction<String, Object[], Object> handler) {
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            if (callbacks == null) return null;
            var actor = ((Function<Object, LivingEntity>) callbacks[ACTOR]).apply(raw);
            if (actor == null) return null;
            primary = ((BiPredicate<Object, Object>) callbacks[PRIMARY]).test(raw, stack);
            handler = (BiFunction<String, Object[], Object>) callbacks[HANDLE];
            return handler.apply("native_enter", new Object[]{actor, stack});
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class)
        public static void exit(@Advice.Return Object result, @Advice.Local("primary") boolean primary,
                                @Advice.Enter Object token, @Advice.Thrown Throwable failure,
                                @Advice.Local("handler") BiFunction<String, Object[], Object> handler) {
            if (handler == null) return;
            try { handler.apply("eat_result", new Object[]{token, result, primary}); }
            finally { handler.apply("native_exit", new Object[]{token, failure}); }
        }
    }
}
