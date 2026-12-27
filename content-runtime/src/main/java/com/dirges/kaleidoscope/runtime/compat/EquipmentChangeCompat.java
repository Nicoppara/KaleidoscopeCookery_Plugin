package com.dirges.kaleidoscope.runtime.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.Plugin;

/**
 * Multi-version (1.21.1-26.3) equipment-change listener bridge:
 * registers Paper 1.21.4+ EntityEquipmentChangedEvent dynamically when available,
 * and falls back to standard Bukkit inventory/hand events on Paper 1.21.1-1.21.3.
 */
public final class EquipmentChangeCompat {
    private EquipmentChangeCompat() { }

    public static Listener register(Plugin plugin, EquipmentSlot filterSlot, Consumer<LivingEntity> onChange) {
        Set<EquipmentSlot> slots = filterSlot == null ? null : EnumSet.of(filterSlot);
        return register(plugin, slots, onChange);
    }

    public static Listener register(Plugin plugin, Set<EquipmentSlot> filterSlots, Consumer<LivingEntity> onChange) {
        Listener listener = tryRegisterNative(plugin, filterSlots, onChange);
        if (listener != null) return listener;
        Listener fallback = new Listener() {
            @org.bukkit.event.EventHandler(priority = EventPriority.MONITOR)
            public void held(PlayerItemHeldEvent event) {
                onChange.accept(event.getPlayer());
            }

            @org.bukkit.event.EventHandler(priority = EventPriority.MONITOR)
            public void swap(PlayerSwapHandItemsEvent event) {
                onChange.accept(event.getPlayer());
            }

            @org.bukkit.event.EventHandler(priority = EventPriority.MONITOR)
            public void close(InventoryCloseEvent event) {
                if (event.getPlayer() instanceof Player player) {
                    onChange.accept(player);
                }
            }

            @org.bukkit.event.EventHandler(priority = EventPriority.MONITOR)
            public void interact(PlayerInteractEvent event) {
                onChange.accept(event.getPlayer());
            }
        };
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,fallback);
        return fallback;
    }

    /** Returns null on legacy servers so callers with an existing fallback can keep it. */
    @SuppressWarnings("unchecked")
    public static Listener tryRegisterNative(Plugin plugin, Set<EquipmentSlot> filterSlots, Consumer<LivingEntity> onChange) {
        EquipmentSlot[] slots = (filterSlots == null || filterSlots.isEmpty())
                ? null
                : filterSlots.toArray(EquipmentSlot[]::new);
        try {
            Class<? extends Event> eventClass = (Class<? extends Event>)
                    Class.forName("io.papermc.paper.event.entity.EntityEquipmentChangedEvent");
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MethodHandle getEntity = lookup.unreflect(eventClass.getMethod("getEntity"))
                    .asType(MethodType.methodType(Object.class, Event.class));
            MethodHandle getChanges = slots == null
                    ? null
                    : lookup.unreflect(eventClass.getMethod("getEquipmentChanges"))
                            .asType(MethodType.methodType(Map.class, Event.class));
            Listener listener = new Listener() { };
            Bukkit.getPluginManager().registerEvent(
                    eventClass,
                    listener,
                    EventPriority.MONITOR,
                    (ignored, event) -> {
                        if (!eventClass.isInstance(event)) {
                            return;
                        }
                        try {
                            if (getChanges != null) {
                                Map<?, ?> changes = (Map<?, ?>) getChanges.invokeExact(event);
                                if (changes == null || !matchesAny(changes, slots)) {
                                    return;
                                }
                            }
                            Object entity = getEntity.invokeExact(event);
                            if (entity instanceof LivingEntity living) {
                                onChange.accept(living);
                            }
                        } catch (Throwable error) {
                            if (error instanceof Error err) {
                                throw err;
                            }
                            throw new IllegalStateException("Cannot dispatch EntityEquipmentChangedEvent", error);
                        }
                    },
                    plugin,
                    false
            );
            return listener;
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException legacy1211) {
            return null;
        }
    }

    private static boolean matchesAny(Map<?, ?> changes, EquipmentSlot[] slots) {
        for (EquipmentSlot slot : slots) {
            if (changes.containsKey(slot)) {
                return true;
            }
        }
        return false;
    }

    public static void unregister(Listener listener) {
        if (listener != null) {
            HandlerList.unregisterAll(listener);
        }
    }
}
