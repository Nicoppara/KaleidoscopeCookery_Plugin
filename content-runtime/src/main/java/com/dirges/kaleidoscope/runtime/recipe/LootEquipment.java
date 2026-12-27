package com.dirges.kaleidoscope.runtime.recipe;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import java.util.EnumSet;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.dirges.kaleidoscope.runtime.compat.EquipmentChangeCompat;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.scheduler.SafeScheduler;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import org.bukkit.Bukkit;
import com.dirges.kaleidoscope.runtime.util.LoadedEntityScanner;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Publishes owner-region equipment snapshots so foreign loot callbacks never read live cross-region inventories.
 * Use {@link #acquire(Plugin)} / {@link #release(Plugin)} so all addons share a single listener and snapshot cache.
 */
public final class LootEquipment implements Listener, AutoCloseable {
    public record Gear(LivingEntity actor, String hand, String head, int looting) { }

    private static final Set<EquipmentSlot> WATCHED_SLOTS = EnumSet.of(EquipmentSlot.HAND, EquipmentSlot.HEAD);
    private static final Object SHARED_LOCK = new Object();
    private static final Set<Plugin> SHARED_OWNERS = new LinkedHashSet<>();
    private static LootEquipment sharedInstance;

    private final boolean shared;
    private volatile Plugin hostPlugin;
    private final Map<UUID, Gear> snapshots = new ConcurrentHashMap<>();
    private Listener equipmentListener;
    private volatile boolean closed;

    public LootEquipment(JavaPlugin plugin) {
        this(plugin, false);
    }

    private LootEquipment(Plugin plugin, boolean shared) {
        this.shared = shared;
        attach(plugin);
        seedLoaded();
    }

    private static boolean canHost(Plugin plugin) {
        // During Lib shutdown a sibling module can still be active after Bukkit disables its owner.
        return plugin != null && plugin.isEnabled()
                && (!(plugin instanceof ModulePlugin module) || module.owner().isEnabled());
    }

    public static LootEquipment acquire(Plugin owner) {
        if (owner == null) {
            throw new IllegalArgumentException("LootEquipment owner cannot be null");
        }
        synchronized (SHARED_LOCK) {
            if (!canHost(owner)) throw new IllegalStateException("LootEquipment requires an enabled host");
            if (sharedInstance == null || sharedInstance.closed) {
                sharedInstance = new LootEquipment(owner, true);
            } else if (!canHost(sharedInstance.hostPlugin)) {
                sharedInstance.rebind(owner);
            }
            SHARED_OWNERS.add(owner);
            return sharedInstance;
        }
    }

    public static void release(Plugin owner) {
        if (owner == null) {
            return;
        }
        synchronized (SHARED_LOCK) {
            if (!SHARED_OWNERS.remove(owner) || sharedInstance == null) {
                return;
            }
            if (SHARED_OWNERS.isEmpty()) {
                LootEquipment closing = sharedInstance;
                sharedInstance = null;
                closing.shutdownInternal();
            } else if (sharedInstance.hostPlugin == owner) {
                Plugin nextHost = null;
                for (Plugin candidate : SHARED_OWNERS) {
                    if (canHost(candidate)) {
                        nextHost = candidate;
                        break;
                    }
                }
                if (nextHost != null) {
                    sharedInstance.rebind(nextHost);
                } else {
                    LootEquipment closing = sharedInstance;
                    sharedInstance = null;
                    SHARED_OWNERS.clear();
                    closing.shutdownInternal();
                }
            }
        }
    }

    private void attach(Plugin plugin) {
        this.hostPlugin = plugin;
        ModulePlugin.listen(plugin,this);
        this.equipmentListener = EquipmentChangeCompat.register(plugin, WATCHED_SLOTS, this::capture);
    }

    private void rebind(Plugin nextHost) {
        EquipmentChangeCompat.unregister(this.equipmentListener);
        HandlerList.unregisterAll(this);
        attach(nextHost);
        seedLoaded();
    }

    private void seedLoaded() {
        Plugin host = this.hostPlugin;
        if (this.closed || !canHost(host)) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            SafeScheduler.runEntity(host, player, () -> capture(player));
        }
        LoadedEntityScanner.scan(host, entity -> {
            if (!closed && host == hostPlugin && entity instanceof LivingEntity actor && !(actor instanceof Player)) {
                capture(actor);
            }
        });
    }

    private Gear capture(LivingEntity actor) {
        if (this.closed || !Bukkit.isOwnedByCurrentRegion(actor)) {
            return null;
        }
        EntityEquipment equipment = actor.getEquipment();
        ItemStack hand = equipment == null ? null : equipment.getItemInMainHand();
        Gear value = new Gear(
                actor,
                Items.id(hand),
                Items.id(equipment == null ? null : equipment.getHelmet()),
                hand == null ? 0 : hand.getEnchantmentLevel(Enchantment.LOOTING)
        );
        if ("minecraft:air".equals(value.hand()) && "minecraft:air".equals(value.head()) && value.looting() == 0) {
            this.snapshots.remove(actor.getUniqueId());
        } else {
            this.snapshots.put(actor.getUniqueId(), value);
        }
        return value;
    }

    public Gear read(LivingEntity actor) {
        if (this.closed || actor == null) {
            return null;
        }
        if (Bukkit.isOwnedByCurrentRegion(actor)) {
            return capture(actor);
        }
        Gear value = this.snapshots.get(actor.getUniqueId());
        return value != null && value.actor() == actor ? value : null;
    }

    private void forget(Entity entity) {
        this.snapshots.computeIfPresent(entity.getUniqueId(), (id, value) -> value.actor() == entity ? null : value);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void added(EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof LivingEntity actor) {
            capture(actor);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void unloaded(EntitiesUnloadEvent event) {
        for (Entity entity : event.getEntities()) {
            if (Bukkit.isOwnedByCurrentRegion(entity)) {
                forget(entity);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void removed(EntityRemoveFromWorldEvent event) {
        if (Bukkit.isOwnedByCurrentRegion(event.getEntity())) {
            forget(event.getEntity());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void joined(PlayerJoinEvent event) {
        capture(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void world(PlayerChangedWorldEvent event) {
        capture(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void quit(PlayerQuitEvent event) {
        forget(event.getPlayer());
    }

    @EventHandler
    public void reload(CraftEngineReloadEvent event) {
        seedLoaded();
    }

    private void shutdownInternal() {
        this.closed = true;
        EquipmentChangeCompat.unregister(this.equipmentListener);
        this.equipmentListener = null;
        HandlerList.unregisterAll(this);
        this.snapshots.clear();
        this.hostPlugin = null;
    }

    @Override
    public void close() {
        if (!this.shared) {
            shutdownInternal();
        }
    }
}
