package com.dirges.kaleidoscope.grilling.consumption;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import java.util.function.BiFunction;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.entity.LivingEntity;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/** Replaces the item-specific finish body while preserving native cooldown and remainder processing. */
public final class GrillingItemFinishBridge implements AutoCloseable {
    private final ServerHookManager.SlottedHook hook;

    public GrillingItemFinishBridge(KaleidoscopeGrillingPlugin plugin) {
        var gameplay = NativeGameplay.bridge();
        BiFunction<Object, Object, Object> finish = (raw, stack) -> {
            var handler = plugin.itemFinishHandler();
            return handler != null && gameplay.bukkitEntity(raw) instanceof LivingEntity actor
                    ? handler.apply(actor, stack) : null;
        };
        hook = ServerHookManager.installSlotted(EntityProxy.CLASS.getClassLoader(), "grilling:item_finish",
                finish, named("net.minecraft.world.item.Item"), 1,
                slot -> (builder, type, loader, module, domain) -> builder.visit(
                        ServerHookManager.adviceForSlot(FinishAdvice.class, slot)
                                .on(named("finishUsingItem").and(takesArguments(3)))));
    }

    @Override public void close() {
        hook.close();
    }

    public static final class FinishAdvice {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        @SuppressWarnings("unchecked")
        public static Object enter(@Advice.Argument(0) Object stack, @Advice.Argument(2) Object actor,
                                   @ServerHookManager.HookSlot int slot) {
            var finish = (BiFunction<Object, Object, Object>) ServerCallbackRegistry.getSlot(slot);
            return finish == null ? null : finish.apply(actor, stack);
        }

        @Advice.OnMethodExit
        public static void exit(@Advice.Enter Object itemResult,
                                @Advice.Return(readOnly = false, typing = Assigner.Typing.DYNAMIC) Object result) {
            if (itemResult != null) result = itemResult;
        }
    }
}
