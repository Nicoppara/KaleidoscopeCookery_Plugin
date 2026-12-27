package com.dirges.kaleidoscope.runtime.combat.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.Function;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/**
 * Multi-version (1.21.1-26.3) native ByteBuddy hook for LivingEntity armor and magic damage absorption,
 * dispatching through {@link ServerCallbackRegistry#activeMask} and zero-alloc {@link MethodHandle} slots.
 */
public final class DamageArmorNativeHook implements AutoCloseable {
    private static final String TARGET = "net.minecraft.world.entity.LivingEntity";
    private static final MethodType HANDLE_TYPE = MethodType.methodType(Float.class, Object.class, Object.class, float.class);

    private final ClassLoader serverLoader;
    private final ServerHookManager.InstalledHook hook;
    private final MethodHandle armorHandle;
    private final MethodHandle magicHandle;
    private boolean armorActive;
    private boolean magicActive;
    private boolean closed;

    private DamageArmorNativeHook(MethodHandle armorHandle, MethodHandle magicHandle, boolean armorActive, boolean magicActive) {
        try {
            LivingEntity.class.getDeclaredMethod("getDamageAfterArmorAbsorb", DamageSource.class, float.class);
            LivingEntity.class.getDeclaredMethod("getDamageAfterMagicAbsorb", DamageSource.class, float.class);
        } catch (NoSuchMethodException error) {
            throw new IllegalStateException("Native LivingEntity armor/magic reduction methods unavailable", error);
        }
        this.serverLoader = LivingEntity.class.getClassLoader();
        this.armorHandle = armorHandle.asType(HANDLE_TYPE);
        this.magicHandle = magicHandle.asType(HANDLE_TYPE);
        this.armorActive = armorActive;
        this.magicActive = magicActive;
        ServerHookManager.bindSlot(this.serverLoader, ServerCallbackRegistry.SLOT_DAMAGE_ARMOR, this.armorHandle);
        ServerHookManager.bindSlot(this.serverLoader, ServerCallbackRegistry.SLOT_DAMAGE_MAGIC, this.magicHandle);
        ServerHookManager.setSlotActive(this.serverLoader, ServerCallbackRegistry.SLOT_DAMAGE_ARMOR, armorActive);
        ServerHookManager.setSlotActive(this.serverLoader, ServerCallbackRegistry.SLOT_DAMAGE_MAGIC, magicActive);
        try {
            this.hook = ServerHookManager.retransform(
                    "DamageArmorNativeHook",
                    named(TARGET),
                    1,
                    (builder, type, loader, module, domain) -> builder
                            .visit(Advice.to(ArmorAdvice.class).on(named("getDamageAfterArmorAbsorb").and(takesArguments(2))))
                            .visit(Advice.to(MagicAdvice.class).on(named("getDamageAfterMagicAbsorb").and(takesArguments(2)))));
        } catch (Throwable error) {
            ServerHookManager.unbindSlot(this.serverLoader, ServerCallbackRegistry.SLOT_DAMAGE_ARMOR, this.armorHandle);
            ServerHookManager.unbindSlot(this.serverLoader, ServerCallbackRegistry.SLOT_DAMAGE_MAGIC, this.magicHandle);
            throw error;
        }
    }

    public static AutoCloseable install(MethodHandle armorHandle, MethodHandle magicHandle, boolean armorActive, boolean magicActive) {
        return new DamageArmorNativeHook(armorHandle, magicHandle, armorActive, magicActive);
    }

    public static AutoCloseable install(
            Function<Object[], Float> armorCallback,
            Function<Object[], Float> magicCallback) {
        return new DamageArmorNativeHook(adaptLegacy(armorCallback), adaptLegacy(magicCallback), true, true);
    }

    private static MethodHandle adaptLegacy(Function<Object[], Float> callback) {
        try {
            MethodHandle target = MethodHandles.lookup().findStatic(
                    DamageArmorNativeHook.class,
                    "invokeLegacy",
                    MethodType.methodType(Float.class, Function.class, Object.class, Object.class, float.class));
            return target.bindTo(callback);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot adapt legacy DamageArmorNativeHook callback", error);
        }
    }

    @SuppressWarnings("unused")
    private static Float invokeLegacy(Function<Object[], Float> callback, Object target, Object source, float damage) {
        return callback.apply(new Object[] {target, source, damage});
    }

    public synchronized void setActive(boolean armorActive, boolean magicActive) {
        if (this.closed) {
            return;
        }
        if (this.armorActive != armorActive) {
            this.armorActive = armorActive;
            ServerHookManager.setSlotActive(this.serverLoader, ServerCallbackRegistry.SLOT_DAMAGE_ARMOR, armorActive);
        }
        if (this.magicActive != magicActive) {
            this.magicActive = magicActive;
            ServerHookManager.setSlotActive(this.serverLoader, ServerCallbackRegistry.SLOT_DAMAGE_MAGIC, magicActive);
        }
    }

    @Override
    public synchronized void close() {
        if (this.closed) {
            return;
        }
        this.closed = true;
        this.armorActive = false;
        this.magicActive = false;
        ServerHookManager.unbindSlot(this.serverLoader, ServerCallbackRegistry.SLOT_DAMAGE_ARMOR, this.armorHandle);
        ServerHookManager.unbindSlot(this.serverLoader, ServerCallbackRegistry.SLOT_DAMAGE_MAGIC, this.magicHandle);
        this.hook.close();
    }

    public static final class ArmorAdvice {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        public static Float enter(@Advice.This Object target,
                                  @Advice.Argument(0) Object source,
                                  @Advice.Argument(1) float damage) throws Throwable {
            if ((ServerCallbackRegistry.activeMask & (1L << ServerCallbackRegistry.SLOT_DAMAGE_ARMOR)) == 0L) {
                return null;
            }
            Object callback = ServerCallbackRegistry.getSlot(ServerCallbackRegistry.SLOT_DAMAGE_ARMOR);
            if (callback instanceof MethodHandle handle) {
                return (Float) handle.invokeExact(target, source, damage);
            }
            return null;
        }

        @Advice.OnMethodExit
        public static void exit(@Advice.Enter Float replacement, @Advice.Return(readOnly = false) float result) {
            if (replacement != null) {
                result = replacement;
            }
        }
    }

    public static final class MagicAdvice {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        public static Float enter(@Advice.This Object target,
                                  @Advice.Argument(0) Object source,
                                  @Advice.Argument(1) float damage) throws Throwable {
            if ((ServerCallbackRegistry.activeMask & (1L << ServerCallbackRegistry.SLOT_DAMAGE_MAGIC)) == 0L) {
                return null;
            }
            Object callback = ServerCallbackRegistry.getSlot(ServerCallbackRegistry.SLOT_DAMAGE_MAGIC);
            if (callback instanceof MethodHandle handle) {
                return (Float) handle.invokeExact(target, source, damage);
            }
            return null;
        }

        @Advice.OnMethodExit
        public static void exit(@Advice.Enter Float replacement, @Advice.Return(readOnly = false) float result) {
            if (replacement != null) {
                result = replacement;
            }
        }
    }
}
