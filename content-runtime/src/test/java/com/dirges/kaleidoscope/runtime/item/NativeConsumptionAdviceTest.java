package com.dirges.kaleidoscope.runtime.item;

import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.SuperMethodCall;
import org.junit.jupiter.api.Test;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static org.junit.jupiter.api.Assertions.*;

public class NativeConsumptionAdviceTest {
    public static class Stack {
        public int calls;
        public Stack finishUsingItem(Stack remainder, Object actor) {
            calls++;
            if (remainder == null) throw new IllegalStateException("interrupted");
            return remainder;
        }
    }

    @Test void completesExactlyOnceAndKeepsVanillaCancellationAndExceptions() throws Exception {
        int slot = ServerCallbackRegistry.allocateSlot("test:consume");
        var stack = new ByteBuddy().subclass(Stack.class).method(named("finishUsingItem"))
                .intercept(ServerHookManager.adviceForSlot(NativeConsumptionBridge.FinishAdvice.class, slot)
                        .wrap(SuperMethodCall.INSTANCE))
                .make().load(getClass().getClassLoader()).getLoaded().getConstructor().newInstance();
        var remainder = new Stack();
        var actor = new Object();
        var completed = new AtomicInteger();
        BiFunction<Object, Object, Object> prepare = (raw, entity) -> {
            assertSame(stack, raw);
            return entity == actor ? (Runnable) completed::incrementAndGet : Boolean.FALSE;
        };
        ServerCallbackRegistry.bindSlot(slot, prepare);
        try {
            assertSame(remainder, stack.finishUsingItem(remainder, actor));
            assertEquals(1, completed.get());
            assertSame(stack, stack.finishUsingItem(remainder, new Object()));
            assertEquals(1, stack.calls);
            assertThrows(IllegalStateException.class, () -> stack.finishUsingItem(null, actor));
            assertEquals(2, stack.calls);
            assertEquals(1, completed.get());
        } finally {
            ServerCallbackRegistry.unbindSlot(slot, prepare);
        }
        assertSame(remainder, stack.finishUsingItem(remainder, new Object()));
        assertEquals(3, stack.calls);
        assertEquals(1, completed.get());
    }
}
