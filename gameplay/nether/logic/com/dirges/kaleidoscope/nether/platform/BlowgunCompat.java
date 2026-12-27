package com.dirges.kaleidoscope.nether.platform;

import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;

import java.util.function.Function;
import java.util.function.IntFunction;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/** Multi-version (1.21.1-26.3) BowItem charge-curve hook for Blowgun via ServerCallbackRegistry. */
final class BlowgunCompat implements AutoCloseable {
    public static final String KEY_SCOPE = "kaleidoscope_nether:blowgun_scope";
    public static final String KEY_POWER = "kaleidoscope_nether:blowgun_power";

    private final ClassLoader serverLoader;
    private final ServerHookManager.InstalledHook hook;
    private final Function<Object, AutoCloseable> scopeCallback;
    private final IntFunction<Float> powerCallback;

    BlowgunCompat(Function<Object, AutoCloseable> scope, IntFunction<Float> power) {
        try {
            BowItem.class.getMethod("getPowerForTime", int.class);
            BowItem.class.getMethod("releaseUsing", ItemStack.class, Level.class, LivingEntity.class, int.class);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Native blowgun bow API changed", error);
        }
        this.serverLoader = BowItem.class.getClassLoader();
        this.scopeCallback = scope;
        this.powerCallback = power;
        ServerHookManager.bind(this.serverLoader, KEY_SCOPE, scope);
        ServerHookManager.bind(this.serverLoader, KEY_POWER, power);
        try {
            this.hook = ServerHookManager.retransform(
                    "Native blowgun charge",
                    named("net.minecraft.world.item.BowItem"),
                    1,
                    (builder, type, loader, module, domain) -> builder
                            .visit(Advice.to(Release.class).on(named("releaseUsing").and(takesArguments(4))))
                            .visit(Advice.to(Power.class).on(named("getPowerForTime").and(takesArguments(int.class)))));
        } catch (Throwable error) {
            ServerHookManager.unbind(this.serverLoader, KEY_SCOPE, scope);
            ServerHookManager.unbind(this.serverLoader, KEY_POWER, power);
            throw error;
        }
    }

    @Override
    public void close() {
        try {
            this.hook.close();
        } finally {
            ServerHookManager.unbind(this.serverLoader, KEY_SCOPE, this.scopeCallback);
            ServerHookManager.unbind(this.serverLoader, KEY_POWER, this.powerCallback);
        }
    }

    public static final class Release {
        @Advice.OnMethodEnter
        @SuppressWarnings({"rawtypes", "unchecked"})
        public static AutoCloseable enter(@Advice.Argument(0) Object stack) {
            Object callback = ServerCallbackRegistry.get(KEY_SCOPE);
            return callback instanceof Function scope ? (AutoCloseable) scope.apply(stack) : null;
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class)
        public static void exit(@Advice.Enter AutoCloseable scope) throws Exception {
            if (scope != null) {
                scope.close();
            }
        }
    }

    public static final class Power {
        @Advice.OnMethodExit
        @SuppressWarnings({"rawtypes", "unchecked"})
        public static void exit(@Advice.Argument(0) int ticks, @Advice.Return(readOnly = false) float result) {
            Object callback = ServerCallbackRegistry.get(KEY_POWER);
            if (callback instanceof IntFunction power) {
                Object value = power.apply(ticks);
                if (value instanceof Float changed) {
                    result = changed;
                }
            }
        }
    }
}
