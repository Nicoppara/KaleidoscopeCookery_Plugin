package com.dirges.kaleidoscope.runtime.item;

import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.logging.Level;
import net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/** One runtime instance serves all modules. The server-loader hook sees only JDK callbacks. */
public final class NativeConsumptionBridge implements AutoCloseable {
    private static volatile Control shared;
    private final Plugin owner;
    private final BiConsumer<LivingEntity, ItemStack> callback;
    private final BiConsumer<LivingEntity, ItemStack> nested;
    private final BiPredicate<LivingEntity, ItemStack> permission;
    private final Control control;
    private volatile boolean closed;

    private NativeConsumptionBridge(Plugin owner, BiConsumer<LivingEntity, ItemStack> callback,
                                    BiConsumer<LivingEntity, ItemStack> nested, BiPredicate<LivingEntity, ItemStack> permission,
                                    Control control) {
        this.owner = owner;
        this.callback = callback;
        this.nested = nested;
        this.permission = permission;
        this.control = control;
    }

    public static NativeConsumptionBridge register(Plugin owner, BiConsumer<LivingEntity, ItemStack> callback) {
        return register(owner, callback, callback);
    }

    public static NativeConsumptionBridge register(Plugin owner, BiConsumer<LivingEntity, ItemStack> callback,
                                                   BiConsumer<LivingEntity, ItemStack> nested) {
        return register(owner, callback, nested, null);
    }

    public static synchronized NativeConsumptionBridge register(Plugin owner, BiConsumer<LivingEntity, ItemStack> callback,
                                                                 BiConsumer<LivingEntity, ItemStack> nested,
                                                                 BiPredicate<LivingEntity, ItemStack> permission) {
        Objects.requireNonNull(owner);
        Objects.requireNonNull(callback);
        Objects.requireNonNull(nested);
        if (shared == null) shared = new Control();
        var registration = new NativeConsumptionBridge(owner, callback, nested, permission, shared);
        shared.handlers.add(registration);
        return registration;
    }

    public BiConsumer<LivingEntity, ItemStack> nativeDispatcher() { return control.installed ? control : null; }
    public BiConsumer<LivingEntity, ItemStack> nativeHandler() { return enabled() ? callback : null; }
    public Function<LivingEntity, AutoCloseable> nativeNesting() { return control.installed ? control::beginNested : null; }
    public BiFunction<LivingEntity, ItemStack, Boolean> nativeGate() { return control.installed ? control::gate : null; }

    private boolean enabled() {
        return !closed && owner.isEnabled();
    }

    public static AutoCloseable nested(LivingEntity actor) {
        var current = shared;
        return current == null ? () -> {} : current.beginNested(actor);
    }

    /** Bags and ingredient containers must check the real meal before debiting their inventory. */
    public static boolean canConsume(LivingEntity actor, ItemStack food) {
        var current = shared;
        if (current == null) return true;
        for (var handler : current.handlers) {
            if (handler.permission == null || !handler.enabled()) continue;
            try {
                if (!handler.permission.test(actor, food)) return false;
            } catch (RuntimeException | LinkageError error) {
                handler.owner.getLogger().log(Level.SEVERE, "Food permission check failed, consumption denied", error);
                return false;
            }
        }
        return true;
    }

    static void nestedProfiles(LivingEntity actor, ItemStack food) {
        var current = shared;
        if (current == null) return;
        for (var handler : current.handlers) {
            if (handler.enabled()) handler.nested.accept(actor, food);
        }
    }

    @Override public void close() {
        synchronized (NativeConsumptionBridge.class) {
            if (closed) return;
            closed = true;
            control.handlers.remove(this);
            if (control.handlers.isEmpty()) {
                shared = null;
                control.installed = false;
                control.hook.close();
            }
        }
    }

    private static final class Control implements BiConsumer<LivingEntity, ItemStack> {
        private final CopyOnWriteArrayList<NativeConsumptionBridge> handlers = new CopyOnWriteArrayList<>();
        private final Plugin schedulerOwner = Objects.requireNonNull(ModulePlugin.find("CraftEngine"));
        private final GameplayNativeBridge gameplay = NativeGameplay.bridge();
        private final ThreadLocal<Set<UUID>> processing = ThreadLocal.withInitial(HashSet::new);
        private final ServerHookManager.SlottedHook hook;
        private volatile boolean installed;

        Control() {
            BiFunction<Object, Object, Object> prepare = this::prepare;
            hook = ServerHookManager.installSlotted(net.minecraft.world.item.ItemStack.class.getClassLoader(),
                    "kaleidoscope:consumption", prepare, named("net.minecraft.world.item.ItemStack"), 1,
                    slot -> (builder, type, loader, module, domain) -> builder.visit(
                            ServerHookManager.adviceForSlot(FinishAdvice.class, slot)
                                    .on(named("finishUsingItem").and(takesArguments(2)))));
            installed = true;
        }

        Object prepare(Object nativeStack, Object nativeActor) {
            if (!installed || !(gameplay.bukkitEntity(nativeActor) instanceof LivingEntity actor)) return null;
            ItemStack snapshot = gameplay.copyItem(nativeStack);
            if (!gate(actor, snapshot)) return Boolean.FALSE;
            return (Runnable) () -> accept(actor, snapshot);
        }

        AutoCloseable beginNested(LivingEntity actor) {
            Set<UUID> active = processing.get();
            UUID id = actor.getUniqueId();
            boolean added = active.add(id);
            return () -> {
                if (added) active.remove(id);
                if (active.isEmpty()) processing.remove();
            };
        }

        boolean gate(LivingEntity actor, ItemStack food) {
            if (!Bukkit.isOwnedByCurrentRegion(actor) || !canConsume(actor, food)) return false;
            if (actor instanceof Player) return true;
            Set<UUID> active = processing.get();
            UUID id = actor.getUniqueId();
            if (!active.add(id)) return true;
            try {
                return ConsumptionFunctions.run(actor, food);
            } catch (RuntimeException error) {
                schedulerOwner.getLogger().log(Level.SEVERE, "CE non-player consume function failed", error);
                return true;
            } finally {
                active.remove(id);
                if (active.isEmpty()) processing.remove();
            }
        }

        @Override public void accept(LivingEntity actor, ItemStack food) {
            if (!installed) return;
            if (!Bukkit.isOwnedByCurrentRegion(actor)) {
                ModuleTasks.entity(actor).run(schedulerOwner, task -> accept(actor, food), null);
                return;
            }
            Set<UUID> active = processing.get();
            UUID id = actor.getUniqueId();
            if (!active.add(id)) return; // Nested ingredients settle their own profiles.
            try {
                for (var handler : handlers) {
                    if (!handler.enabled()) continue;
                    try {
                        handler.callback.accept(actor, food.asOne());
                    } catch (RuntimeException error) {
                        handler.owner.getLogger().log(Level.SEVERE, "Food completion callback failed", error);
                    }
                }
            } finally {
                active.remove(id);
                if (active.isEmpty()) processing.remove();
            }
        }
    }

    public static final class FinishAdvice {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        @SuppressWarnings("unchecked")
        public static boolean enter(@Advice.This Object stack, @Advice.Argument(1) Object actor,
                                    @ServerHookManager.HookSlot int slot,
                                    @Advice.Local("completion") Object completion) {
            var prepare = (BiFunction<Object, Object, Object>) ServerCallbackRegistry.getSlot(slot);
            if (prepare == null) return false;
            completion = prepare.apply(stack, actor);
            return completion == Boolean.FALSE;
        }

        @Advice.OnMethodExit
        public static void exit(@Advice.This Object stack, @Advice.Enter boolean cancelled,
                                @Advice.Return(readOnly = false, typing = Assigner.Typing.DYNAMIC) Object result,
                                @Advice.Local("completion") Object completion) {
            if (cancelled) result = stack;
            else if (completion instanceof Runnable callback) callback.run();
        }
    }
}
