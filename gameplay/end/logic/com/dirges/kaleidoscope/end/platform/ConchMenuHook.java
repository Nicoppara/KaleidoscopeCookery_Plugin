package com.dirges.kaleidoscope.end.platform;

import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;

import java.util.List;
import java.util.function.BiFunction;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.returns;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/** Multi-version (1.21.1-26.3) EnchantmentMenu.getEnchantmentList hook via ServerCallbackRegistry. */
final class ConchMenuHook implements AutoCloseable {
    public static final String KEY_CONCH = "kaleidoscope_end:conch";

    private final ClassLoader serverLoader;
    private final ServerHookManager.InstalledHook hook;
    private final BiFunction<Object, Object[], Object> callback;

    ConchMenuHook(BiFunction<Object, Object[], Object> callback) {
        this.serverLoader = EnchantmentMenu.class.getClassLoader();
        this.callback = callback;
        ServerHookManager.bind(this.serverLoader, KEY_CONCH, callback);
        try {
            this.hook = ServerHookManager.retransform(
                    "Native conch menu",
                    named("net.minecraft.world.inventory.EnchantmentMenu"),
                    1,
                    (builder, type, loader, module, domain) -> builder.visit(
                            Advice.to(EnchantList.class).on(named("getEnchantmentList").and(takesArguments(4)).and(returns(List.class)))));
        } catch (Throwable error) {
            ServerHookManager.unbind(this.serverLoader, KEY_CONCH, callback);
            throw error;
        }
    }

    @Override
    public void close() {
        try {
            this.hook.close();
        } finally {
            ServerHookManager.unbind(this.serverLoader, KEY_CONCH, this.callback);
        }
    }

    public static final class EnchantList {
        @Advice.OnMethodExit
        @SuppressWarnings({"rawtypes", "unchecked"})
        public static void exit(@Advice.This Object menu, @Advice.AllArguments Object[] args, @Advice.Return(readOnly = false) List result) {
            Object callback = ServerCallbackRegistry.get(KEY_CONCH);
            if (callback instanceof BiFunction modify) {
                result = (List) modify.apply(menu, new Object[]{args[0], args[1], args[2], args[3], result});
            }
        }
    }
}
