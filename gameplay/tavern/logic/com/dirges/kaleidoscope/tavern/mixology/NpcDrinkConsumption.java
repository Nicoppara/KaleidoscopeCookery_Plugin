package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.runtime.item.NativeConsumptionBridge;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager.HookSlot;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.inventory.EquipmentSlot;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;
import org.bukkit.*;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes;
import com.dirges.kaleidoscope.runtime.item.component.ItemUseAnimation;
import java.util.*;
import java.util.function.*;
import java.util.logging.Level;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** Source IHasContainer keeps NPC drinks; retain the existing native effects and shared finish bridge. */
public final class NpcDrinkConsumption implements AutoCloseable {
    private static final int BEGIN = 0, PRESERVE = 1, SHAKE = 2;
    private static final StackWalker CALLERS = StackWalker.getInstance();

    private static final class Use {
        final LivingEntity actor;
        final Object stack;
        final EquipmentSlot hand;
        final AutoCloseable guard;
        boolean ended;

        Use(LivingEntity actor, Object stack, EquipmentSlot hand, boolean nested) {
            this.actor = actor;
            this.stack = stack;
            this.hand = hand;
            guard = nested ? NativeConsumptionBridge.nested(actor) : null;
        }
    }

    private final KaleidoscopeTavernPlugin plugin;
    private final ShakerListener shaker;
    private final GameplayNativeBridge gameplay = NativeGameplay.bridge();
    private final long activation;
    private final ThreadLocal<Deque<Use>> uses = new ThreadLocal<>();
    private ServerHookManager.SlottedHook hook;
    private volatile boolean closed;

    public NpcDrinkConsumption(KaleidoscopeTavernPlugin plugin, ShakerListener shaker) {
        this.plugin = plugin;
        this.shaker = shaker;
        activation = plugin.activation();
    }

    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder, int slot) {
        return builder
                .visit(ServerHookManager.adviceForSlot(FinishAdvice.class, slot)
                        .on(named("finishUsingItem").and(takesArguments(2))))
                .visit(ServerHookManager.adviceForSlot(PortionAdvice.class, slot)
                        .on(named("consume").and(takesArguments(2)).and(takesArgument(0, int.class))
                                .and(takesArgument(1, named("net.minecraft.world.entity.LivingEntity")))))
                .visit(ServerHookManager.adviceForSlot(TickAdvice.class, slot)
                        .on(named("onUseTick").and(takesArguments(3))));
    }

    public void install() {
        if (hook != null || closed) throw new IllegalStateException("NPC drink bridge already installed or closed");
        BiFunction<Object, Object, Function<Throwable, Object>> begin = this::begin;
        BiPredicate<Object, Object> preserve = this::preserve;
        BiConsumer<Object, Object> shake = (raw, stack) -> {
            var tick = shaker.nativeUseTick();
            if (tick != null && gameplay.bukkitEntity(raw) instanceof Player player) tick.accept(player, stack);
        };
        hook = ServerHookManager.installSlotted(EntityProxy.CLASS.getClassLoader(), "tavern:drinks",
                new Object[]{begin, preserve, shake}, named("net.minecraft.world.item.ItemStack"), 1,
                slot -> (builder, type, loader, module, domain) -> visitor(builder, slot));
    }

    private boolean enabled() {
        return !closed && plugin.isEnabled() && plugin.activation() == activation;
    }

    private Function<Throwable, Object> begin(Object raw, Object stack) {
        if (!enabled() || !(gameplay.bukkitEntity(raw) instanceof LivingEntity actor)
                || actor instanceof Player || !Bukkit.isOwnedByCurrentRegion(actor)) return null;
        ItemStack item = gameplay.mirrorItem(stack);
        if (item.isEmpty()) return null;
        var consumable = com.dirges.kaleidoscope.runtime.item.component.Components.get(item, DataComponentTypes.CONSUMABLE);
        if (consumable == null || consumable.animation() != ItemUseAnimation.DRINK) return null;
        String id = Items.id(item);
        if (!id.startsWith(plugin.namespace() + ":") && !DrinkData.isDrink(id)) return null;
        EquipmentSlot hand = gameplay.heldItem(actor, EquipmentSlot.HAND) == stack ? EquipmentSlot.HAND
                : gameplay.heldItem(actor, EquipmentSlot.OFF_HAND) == stack ? EquipmentSlot.OFF_HAND : null;
        Deque<Use> active = uses.get();
        if (active == null) { active = new ArrayDeque<>(); uses.set(active); }
        boolean nested = false;
        for (Use parent : active) {
            if (parent.actor == actor) {
                nested = true;
                break;
            }
        }
        Use use = new Use(actor, stack, hand, nested);
        active.push(use);
        return failure -> end(use, failure);
    }

    private boolean preserve(Object raw, Object stack) {
        Deque<Use> active = uses.get();
        Use use = active == null ? null : active.peek();
        if (use == null || use.stack != stack || !enabled() || use.actor != gameplay.bukkitEntity(raw)
                || !Bukkit.isOwnedByCurrentRegion(use.actor)) return false;
        // Only Consumable's own one-portion debit; standalone consume calls and CE gate functions keep their semantics.
        // A preserved portion cannot also produce a bottle. Native consumption handles
        // remainders for ordinary drinks whose stack really decreased.
        return CALLERS.walk(frames -> {
            var iterator = frames.iterator();
            while (iterator.hasNext()) {
                var frame = iterator.next();
                if (!frame.getClassName().equals("net.minecraft.world.item.ItemStack") || !frame.getMethodName().equals("consume")) continue;
                if (!iterator.hasNext()) return false;
                var caller = iterator.next();
                return caller.getClassName().equals("net.minecraft.world.item.component.Consumable") && caller.getMethodName().equals("onConsume")
                        || caller.getClassName().equals("net.minecraft.world.entity.LivingEntity") && caller.getMethodName().equals("eat");
            }
            return false;
        });
    }

    private Object end(Use use, Throwable failure) {
        if (use.ended) return null;
        use.ended = true;
        try {
            if (failure == null && use.hand != null && Bukkit.isOwnedByCurrentRegion(use.actor)) {
                Object current = gameplay.heldItem(use.actor, use.hand);
                if (current != use.stack) return current;
            }
        } catch (RuntimeException error) {
            plugin.getLogger().log(Level.WARNING, "Cannot check the held item after an NPC drink", error);
        } finally {
            Deque<Use> active = uses.get();
            if (active != null) {
                if (active.peek() == use) active.pop();
                else active.remove(use);
                if (active.isEmpty()) uses.remove();
            }
            if (use.guard != null) try { use.guard.close(); }
            catch (Exception error) { plugin.getLogger().log(Level.WARNING, "Cannot close nested NPC drink scope", error); }
        }
        return null;
    }
    @Override public void close() {
        if (closed) return;
        closed = true;
        if (hook != null) hook.close();
    }

    public static final class FinishAdvice {
        @Advice.OnMethodEnter
        @SuppressWarnings("unchecked")
        public static Function<Throwable, Object> enter(@Advice.This Object stack, @Advice.Argument(1) Object raw,
                                                        @HookSlot int slot) {
            if (raw == null) return null;
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            if (callbacks == null) return null;
            return ((BiFunction<Object, Object, Function<Throwable, Object>>) callbacks[BEGIN]).apply(raw, stack);
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class)
        public static void exit(@Advice.Enter Function<Throwable, Object> end, @Advice.Thrown Throwable failure,
                                @Advice.Return(readOnly = false, typing = Assigner.Typing.DYNAMIC) Object result) {
            if (end == null) return;
            Object replacement = end.apply(failure);
            if (failure == null && replacement != null) result = replacement;
        }
    }

    public static final class PortionAdvice {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        @SuppressWarnings("unchecked")
        public static boolean enter(@Advice.This Object stack, @Advice.Argument(0) int count,
                                    @Advice.Argument(1) Object raw, @HookSlot int slot) {
            if (count != 1 || raw == null) return false;
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            return callbacks != null && ((BiPredicate<Object, Object>) callbacks[PRESERVE]).test(raw, stack);
        }
    }

    public static final class TickAdvice {
        @Advice.OnMethodEnter
        @SuppressWarnings("unchecked")
        public static void enter(@Advice.This Object stack, @Advice.Argument(1) Object raw, @HookSlot int slot) {
            if (raw == null) return;
            Object[] callbacks = (Object[]) ServerCallbackRegistry.getSlot(slot);
            if (callbacks != null) ((BiConsumer<Object, Object>) callbacks[SHAKE]).accept(raw, stack);
        }
    }
}
