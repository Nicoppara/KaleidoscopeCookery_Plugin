package com.dirges.kaleidoscope.end.platform;

import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BucketItem;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;
import net.momirealms.craftengine.proxy.minecraft.world.InteractionResultProxy;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.BiFunction;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/**
 * Multi-version (1.21.1 InteractionResultHolder / >=1.21.2 InteractionResult) BucketItem.use hook.
 * Only reached when native empty-bucket air use is permitted by the server.
 */
final class DragonBreathBucketHook implements AutoCloseable {
    public static final String KEY_BREATH_BUCKET = "kaleidoscope_end:breath_bucket";

    private static final LegacyResultHolder LEGACY_HOLDER = VersionHelper.isOrAbove1_21_2 ? null : resolveLegacyHolder();

    private record LegacyResultHolder(MethodHandle fail, MethodHandle sidedSuccess) { }

    private final ClassLoader serverLoader;
    private final ServerHookManager.InstalledHook hook;
    private final BiFunction<Object, Object, Object> wrappedCallback;

    private static LegacyResultHolder resolveLegacyHolder() {
        try {
            Class<?> holderClass = Class.forName("net.minecraft.world.InteractionResultHolder", false, BucketItem.class.getClassLoader());
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MethodHandle fail = lookup.unreflect(holderClass.getMethod("fail", Object.class))
                    .asType(MethodType.methodType(Object.class, Object.class));
            MethodHandle sidedSuccess = lookup.unreflect(holderClass.getMethod("sidedSuccess", Object.class, boolean.class))
                    .asType(MethodType.methodType(Object.class, Object.class, boolean.class));
            return new LegacyResultHolder(fail, sidedSuccess);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot resolve 1.21.1 InteractionResultHolder", error);
        }
    }

    DragonBreathBucketHook(BiFunction<Object, Object, Boolean> collectCallback) {
        this.serverLoader = BucketItem.class.getClassLoader();
        this.wrappedCallback = (player, hand) -> {
            Boolean outcome = collectCallback.apply(player, hand);
            if (outcome == null) {
                return null;
            }
            if (VersionHelper.isOrAbove1_21_2) {
                return outcome ? InteractionResultProxy.INSTANCE.getSuccessServer() : InteractionResultProxy.INSTANCE.getFail();
            }
            Object stack = ((LivingEntity) player).getItemInHand((InteractionHand) hand);
            try {
                return outcome
                        ? LEGACY_HOLDER.sidedSuccess.invokeExact(stack, false)
                        : LEGACY_HOLDER.fail.invokeExact(stack);
            } catch (Throwable error) {
                throw new IllegalStateException("Cannot construct 1.21.1 InteractionResultHolder", error);
            }
        };
        ServerHookManager.bind(this.serverLoader, KEY_BREATH_BUCKET, this.wrappedCallback);
        try {
            this.hook = ServerHookManager.retransform(
                    "Native dragon-breath bucket",
                    named("net.minecraft.world.item.BucketItem"),
                    1,
                    (builder, type, loader, module, domain) -> builder.visit(
                            Advice.to(Use.class).on(named("use").and(takesArguments(3)))));
        } catch (Throwable error) {
            ServerHookManager.unbind(this.serverLoader, KEY_BREATH_BUCKET, this.wrappedCallback);
            throw error;
        }
    }

    @Override
    public void close() {
        try {
            this.hook.close();
        } finally {
            ServerHookManager.unbind(this.serverLoader, KEY_BREATH_BUCKET, this.wrappedCallback);
        }
    }

    public static final class Use {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        @SuppressWarnings({"rawtypes", "unchecked"})
        public static Object enter(@Advice.Argument(1) Object player, @Advice.Argument(2) Object hand) {
            Object callback = ServerCallbackRegistry.get(KEY_BREATH_BUCKET);
            return callback instanceof BiFunction collect ? collect.apply(player, hand) : null;
        }

        @Advice.OnMethodExit
        public static void exit(@Advice.Enter Object result,
                                @Advice.Return(readOnly = false, typing = Assigner.Typing.DYNAMIC) Object returned) {
            if (result != null) {
                returned = result;
            }
        }
    }
}
