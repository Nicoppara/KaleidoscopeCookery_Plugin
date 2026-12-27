package com.dirges.kaleidoscope.nether.platform;

import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import net.minecraft.world.entity.LivingEntity;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;

import java.util.function.BooleanSupplier;
import java.util.function.Function;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.returns;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/**
 * Multi-version (1.21.1-26.3) LivingEntity.getBlockSpeedFactor hook via ServerCallbackRegistry dynamic slot & activeMask.
 * Slot stays inactive while 0 entities hold Tropical Strider (~0.5ns idle fast path).
 */
final class NetherSpeedHook implements NetherPlatform.ActiveHook {
    public static final String KEY_SPEED = "kaleidoscope_nether:speed";
    private static final String TARGET = "net.minecraft.world.entity.LivingEntity";

    private final ServerHookManager.SlottedHook hook;
    private final BooleanSupplier activeCheck;

    NetherSpeedHook(Function<Object, Float> callback, BooleanSupplier activeCheck) {
        try {
            LivingEntity.class.getDeclaredMethod("getBlockSpeedFactor");
        } catch (NoSuchMethodException error) {
            throw new IllegalStateException("Native LivingEntity.getBlockSpeedFactor unavailable", error);
        }
        this.activeCheck = activeCheck;
        this.hook = ServerHookManager.installSlotted(
                LivingEntity.class.getClassLoader(),
                KEY_SPEED,
                callback,
                named(TARGET),
                1,
                false,
                activeCheck.getAsBoolean(),
                slot -> (builder, type, loader, module, domain) -> builder.visit(
                        ServerHookManager.adviceForSlot(SpeedAdvice.class, slot)
                                .on(named("getBlockSpeedFactor").and(takesArguments(0)).and(returns(float.class)))));
    }

    @Override
    public void syncActive() {
        this.hook.setActive(this.activeCheck.getAsBoolean());
    }

    @Override
    public void close() {
        this.hook.close();
    }

    public static final class SpeedAdvice {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        @SuppressWarnings({"unchecked", "rawtypes"})
        public static Float enter(@Advice.This Object target, @ServerHookManager.HookSlot int slot) {
            if ((ServerCallbackRegistry.activeMask & (1L << slot)) == 0L) {
                return null;
            }
            Object callback = ServerCallbackRegistry.getSlot(slot);
            return callback instanceof Function function ? (Float) function.apply(target) : null;
        }

        @Advice.OnMethodExit
        public static void exit(@Advice.Enter Float custom, @Advice.Return(readOnly = false) float result) {
            if (custom != null) {
                result = custom;
            }
        }
    }
}
