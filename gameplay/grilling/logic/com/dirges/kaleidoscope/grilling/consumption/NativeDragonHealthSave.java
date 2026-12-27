package com.dirges.kaleidoscope.grilling.consumption;

import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager.HookSlot;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.Bukkit;

import static com.dirges.kaleidoscope.runtime.compat.ServerHookManager.adviceForSlot;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

import java.util.function.Function;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;
import org.bukkit.entity.LivingEntity;

final class NativeDragonHealthSave implements AutoCloseable {
    private final ServerHookManager.SlottedHook hook;

    NativeDragonHealthSave(Function<LivingEntity, Runnable> prepare) {
        hook = ServerHookManager.installSlotted(EntityProxy.CLASS.getClassLoader(), "grilling:dragon_health_save",
                prepare, named("net.minecraft.world.entity.Entity"), 1,
                slot -> (builder, type, loader, module, domain) ->
                        builder.visit(adviceForSlot(Save.class, slot).on(named("saveWithoutId"))));
    }

    public static final class Save {
        @Advice.OnMethodEnter(suppress = Throwable.class)
        @SuppressWarnings("unchecked")
        public static Runnable enter(@Advice.FieldValue(value = "bukkitEntity", typing = Assigner.Typing.DYNAMIC) Object entity,
                                     @HookSlot int slot) {
            if (!(entity instanceof LivingEntity living) || !Bukkit.isOwnedByCurrentRegion(living)) return null;
            var prepare = (Function<LivingEntity, Runnable>) ServerCallbackRegistry.getSlot(slot);
            return prepare == null ? null : prepare.apply(living);
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class, suppress = Throwable.class)
        public static void exit(@Advice.Enter Runnable restore) {
            if (restore != null) restore.run();
        }
    }

    @Override public void close() { hook.close(); }
}
