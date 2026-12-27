package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.rack.AdvancedRackFeedbackBridge;
import com.dirges.kaleidoscope.grilling.rack.AdvancedRackFeedback;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager.HookSlot;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;

import static com.dirges.kaleidoscope.runtime.compat.ServerHookManager.adviceForSlot;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** Keep temporary furnace heat and rack feedback scoped to the actual vanilla menu transaction. */
public final class HotFoodStorageBridge implements AutoCloseable {
    private static final int HEAT = 0, RACK_BEGIN = 1, RACK_FINISH = 2, RACK_VALID = 3;
    private final ServerHookManager.SlottedHook hook;

    HotFoodStorageBridge(GameplayNativeBridge gameplay, BiFunction<Object, Object, Runnable> heat) {
        var menus = gameplay.inventoryMenuTypes();
        Function<Object, Runnable> begin = AdvancedRackFeedbackBridge::begin;
        BiConsumer<Runnable, Throwable> finish = AdvancedRackFeedbackBridge::finish;
        Predicate<Object> valid = menu -> AdvancedRackFeedbackBridge.valid(menu, true);
        hook = ServerHookManager.installSlotted(menus.getFirst().getClassLoader(), "grilling:hot_food_storage",
                new Object[]{heat, begin, finish, valid},
                namedOneOf(menus.stream().map(Class::getName).toArray(String[]::new)), menus.size(),
                slot -> (builder, type, loader, module, domain) -> visitor(builder, type.getName(), slot));
    }

    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder, String type, int slot) {
        return type.endsWith("CraftContainer")
                ? builder.visit(adviceForSlot(RackValidity.class, slot).on(named("stillValid").and(takesArguments(1))))
                : type.endsWith("AbstractFurnaceMenu")
                ? builder.visit(adviceForSlot(QuickMoveAdvice.class, slot).on(named("quickMoveStack").and(takesArguments(2))))
                : builder.visit(adviceForSlot(ClickAdvice.class, slot).on(named("clicked").and(takesArguments(4))))
                         .visit(adviceForSlot(RackAdvice.class, slot).on(named("clicked").and(takesArguments(4))));
    }

    @Override public void close() {
        try { hook.close(); }
        finally { AdvancedRackFeedback.clear(); }
    }

    public static final class ClickAdvice {
        @Advice.OnMethodEnter
        @SuppressWarnings("unchecked")
        public static Runnable enter(@Advice.This Object menu, @Advice.Argument(0) int index,
                                     @Advice.Argument(2) Object input, @Advice.Argument(3) Object player,
                                     @HookSlot int slot) {
            String action = ((Enum<?>) input).name();
            if (action.equals("CLONE") || action.equals("QUICK_CRAFT") || index != 2 && !action.equals("PICKUP_ALL")) return null;
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            if (callbacks == null) return null;
            return ((BiFunction<Object, Object, Runnable>) callbacks[HEAT]).apply(menu, player);
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class)
        public static void exit(@Advice.Enter Runnable restore) {
            if (restore != null) restore.run();
        }
    }

    public static final class RackAdvice {
        @Advice.OnMethodEnter
        @SuppressWarnings("unchecked")
        public static Runnable enter(@Advice.This Object menu, @HookSlot int slot,
                                     @Advice.Local("finishRack") BiConsumer<Runnable, Throwable> finish) {
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            if (callbacks == null) return null;
            finish = (BiConsumer<Runnable, Throwable>) callbacks[RACK_FINISH];
            return ((Function<Object, Runnable>) callbacks[RACK_BEGIN]).apply(menu);
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class)
        public static void exit(@Advice.Enter Runnable callback, @Advice.Thrown Throwable failure,
                                @Advice.Local("finishRack") BiConsumer<Runnable, Throwable> finish) {
            if (callback != null) finish.accept(callback, failure);
        }
    }

    public static final class RackValidity {
        @Advice.OnMethodExit
        @SuppressWarnings("unchecked")
        public static void exit(@Advice.This Object menu, @Advice.Return(readOnly = false) boolean valid,
                                @HookSlot int slot) {
            if (!valid) return;
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            if (callbacks != null) valid = ((Predicate<Object>) callbacks[RACK_VALID]).test(menu);
        }
    }

    public static final class QuickMoveAdvice {
        @Advice.OnMethodEnter
        @SuppressWarnings("unchecked")
        public static Runnable enter(@Advice.This Object menu, @Advice.Argument(0) Object player,
                                     @Advice.Argument(1) int index, @HookSlot int slot) {
            if (index != 2) return null;
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            if (callbacks == null) return null;
            return ((BiFunction<Object, Object, Runnable>) callbacks[HEAT]).apply(menu, player);
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class)
        public static void exit(@Advice.Enter Runnable restore) {
            if (restore != null) restore.run();
        }
    }
}
