package com.dirges.kaleidoscope.tavern.rewards;

import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.*;
import java.util.function.*;
import java.util.Set;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

public final class NativeLootGeneration implements AutoCloseable {
    static final String TARGET="net.minecraft.world.level.storage.loot.LootTable";
    static final String CE_TARGET="net.momirealms.craftengine.core.loot.LootTable";
    private static final String BRIDGE="com.dirges.kaleidoscope.tavern.rewards.LootGenerationBridge";
    private final ServerHookManager.CallbackHook<BiFunction<String, Object[], Object>> hook;

    public NativeLootGeneration(ClassLoader pluginLoader,BiFunction<String,Object[],Object> handler) {
        try {
            Class<?> table=Class.forName(TARGET), context=Class.forName("net.minecraft.world.level.storage.loot.LootContext");
            table.getMethod("getRandomItemsRaw",context,Consumer.class);
            Class<?> bridge = ServerHookManager.injectClass(table.getClassLoader(), LootGenerationBridge.class);
            Class<?> ce=Class.forName(CE_TARGET);
            ce.getMethod("getRandomItems",Class.forName("net.momirealms.craftengine.core.loot.LootContext"),Consumer.class);
            if(Class.forName(BRIDGE,false,ce.getClassLoader())!=bridge) throw new IllegalStateException("Native and CE loot must share one server-loader bridge");
            hook = new ServerHookManager.CallbackHook<>(bridge, handler, "Tavern loot", Set.of(TARGET, CE_TARGET),
                    (builder, type, loader, module, domain) -> visitor(builder));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot bind the native loot bridge", error);
        }
    }

    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder) {
        boolean ce=builder.toTypeDescription().getName().equals(CE_TARGET);
        return builder.visit(Advice.to(GenerationAdvice.class).on(named(ce?"getRandomItems":"getRandomItemsRaw")
                .and(takesArguments(2)).and(takesArgument(0,named(ce?"net.momirealms.craftengine.core.loot.LootContext":"net.minecraft.world.level.storage.loot.LootContext")))));
    }
    public static final class GenerationAdvice {
        @Advice.OnMethodEnter @SuppressWarnings("unchecked")
        public static Object[] begin(@Advice.This Object table,@Advice.Argument(0) Object context,@Advice.Argument(value=1,readOnly=false) Consumer<Object> output) {
            Object[] token=LootGenerationBridge.begin(table,context,output);
            if (token!=null) output=(Consumer<Object>)token[2];
            return token;
        }
        @Advice.OnMethodExit(onThrowable=Throwable.class)
        public static void end(@Advice.Enter Object[] token,@Advice.Thrown Throwable failure) { LootGenerationBridge.end(token,failure); }
    }
    @Override public void close() {
        hook.close();
    }
}
