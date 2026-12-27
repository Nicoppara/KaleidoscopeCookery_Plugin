package com.dirges.kaleidoscope.runtime.item;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import com.dirges.kaleidoscope.runtime.compat.EquipmentChangeCompat;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Levelled;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/**
 * Equipment-driven boot walker enchantment runtime (lava-walking or void-walking) with zero timers.
 */
public final class WalkingEnchantmentEffects implements Listener, AutoCloseable {
    public enum Mode {
        LAVA,
        VOID
    }

    private static final int[][] LAVA_OFFSETS = {
            {1, 0, 1}, {1, 0, 0}, {1, -1, 0}, {1, 0, -1},
            {0, 0, 1}, {0, 0, 0}, {0, -1, 0}, {0, 0, -1},
            {-1, 0, 1}, {-1, 0, 0}, {-1, -1, 0}, {-1, 0, -1}
    };

    private static final class CompatHolder {
        static final Constructor<?> CTOR;
        static final MethodHandle SET_ACTIVE;
        static final MethodHandle UUID_HANDLE;
        static final MethodHandle MOVEMENT_Y;
        static final MethodHandle WITH_Y;
        static final MethodHandle SET_ON_GROUND;
        static final MethodHandle COLLIDE_WITH_BLOCK;

        static {
            try {
                Class<?> compat = Class.forName("com.dirges.kaleidoscope.runtime.item.compat.WalkerCompat");
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                CTOR = compat.getConstructor(String.class, boolean.class, BiFunction.class);
                SET_ACTIVE = lookup.unreflect(compat.getMethod("setActive", boolean.class))
                        .asType(MethodType.methodType(void.class, Object.class, boolean.class));
                UUID_HANDLE = lookup.unreflect(compat.getMethod("entityUuid", Object.class));
                MOVEMENT_Y = lookup.unreflect(compat.getMethod("movementY", Object.class));
                WITH_Y = lookup.unreflect(compat.getMethod("withY", Object.class, double.class));
                SET_ON_GROUND = lookup.unreflect(compat.getMethod("setOnGround", Object.class, boolean.class));
                COLLIDE_WITH_BLOCK = lookup.unreflect(
                        compat.getMethod("collideWithBlock", Object.class, Object.class, int.class, int.class, int.class));
            } catch (ReflectiveOperationException error) {
                throw new ExceptionInInitializerError(error);
            }
        }
    }

    private final Mode mode;
    private final Enchantment enchantment;
    private final AutoCloseable hooks;
    private final Listener equipmentListener;
    private final Map<UUID, LivingEntity> holders = new ConcurrentHashMap<>();
    private boolean hookActive;
    private volatile boolean closed;

    public WalkingEnchantmentEffects(org.bukkit.plugin.Plugin plugin, NamespacedKey enchantmentKey, Mode mode) {
        this.mode = Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(enchantmentKey, "enchantmentKey");
        this.enchantment = Registry.ENCHANTMENT.get(enchantmentKey);
        if (this.enchantment == null) {
            plugin.getLogger().warning("Walker enchantment " + enchantmentKey
                    + " is not registered; walker mechanics are inactive until its datapack is installed in world/datapacks/.");
            this.hooks = null;
            this.equipmentListener = null;
            return;
        }
        BiFunction<Object, Object, Object> callback = this::modify;
        this.hooks = createCompat("kaleidoscope:walker:" + enchantmentKey, mode == Mode.LAVA, callback);
        this.equipmentListener = EquipmentChangeCompat.register(plugin, EquipmentSlot.FEET, this::update);
    }

    private static AutoCloseable createCompat(String key, boolean lava, BiFunction<Object, Object, Object> callback) {
        try {
            return (AutoCloseable) CompatHolder.CTOR.newInstance(key, lava, callback);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot initialize WalkerCompat", error);
        }
    }

    public boolean active() {
        return !this.closed && !this.holders.isEmpty();
    }

    private void syncHookActive() {
        if (this.hooks == null) {
            return;
        }
        synchronized (this.holders) {
            boolean needed = !this.closed && !this.holders.isEmpty();
            if (this.hookActive != needed) {
                this.hookActive = needed;
                try {
                    CompatHolder.SET_ACTIVE.invokeExact((Object) this.hooks, needed);
                } catch (Throwable error) {
                    if (error instanceof Error err) {
                        throw err;
                    }
                    throw new IllegalStateException("Cannot toggle WalkerCompat active state", error);
                }
            }
        }
    }

    private void update(LivingEntity actor) {
        if (this.closed || this.enchantment == null || !Bukkit.isOwnedByCurrentRegion(actor)) {
            return;
        }
        EntityEquipment gear = actor.getEquipment();
        ItemStack boots = gear == null ? null : gear.getBoots();
        if (boots != null && boots.getEnchantmentLevel(this.enchantment) > 0) {
            this.holders.put(actor.getUniqueId(), actor);
        } else {
            this.holders.remove(actor.getUniqueId());
        }
        syncHookActive();
    }

    @EventHandler
    public void added(EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof LivingEntity actor) {
            update(actor);
        }
    }

    @EventHandler
    public void loaded(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            if (entity instanceof LivingEntity actor) {
                update(actor);
            }
        }
    }

    @EventHandler
    public void removed(EntityRemoveFromWorldEvent event) {
        if (this.holders.remove(event.getEntity().getUniqueId()) != null) {
            syncHookActive();
        }
    }

    private static Block loaded(World world, int x, int y, int z) {
        if (world != null && world.isChunkLoaded(x >> 4, z >> 4) && Bukkit.isOwnedByCurrentRegion(world, x >> 4, z >> 4)) {
            return world.getBlockAt(x, y, z);
        }
        return null;
    }

    public Object modify(Object nativeActor, Object input) {
        UUID entityId;
        try {
            entityId = (UUID) CompatHolder.UUID_HANDLE.invokeExact(nativeActor);
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot resolve walker entity UUID", error);
        }
        LivingEntity actor = this.holders.get(entityId);
        if (actor == null || this.closed || !Bukkit.isOwnedByCurrentRegion(actor)) {
            return null;
        }
        Location location = actor.getLocation();
        World world = location.getWorld();
        if (input instanceof String action) {
            if ("jump".equals(action)) {
                Block below = loaded(world, location.getBlockX(), (int) Math.floor(location.getY() - 0.3), location.getBlockZ());
                return this.mode == Mode.VOID && below != null && below.getType().isAir() ? Boolean.TRUE : null;
            }
            if (this.mode == Mode.LAVA && !actor.isSneaking()) {
                Vector velocity = actor.getVelocity();
                boolean in = actor.isInLava();
                Block below = loaded(world, location.getBlockX(), (int) Math.floor(location.getY() - 0.2), location.getBlockZ());
                boolean ground = actor.isOnGround() && below != null && below.getType() == Material.LAVA;
                if (in && velocity.getY() < 0.3) {
                    actor.setVelocity(velocity.clone().add(new Vector(0.0, 0.1, 0.0)));
                }
                if ((in || ground) && velocity.lengthSquared() > 0.0001 && actor.getTicksLived() % 5 == 0) {
                    world.spawnParticle(Particle.LAVA, location.add(0.0, 0.1, 0.0), 3, 0.2, 0.1, 0.2, 1.5);
                }
            }
            return null;
        }
        if (actor.isSneaking()) {
            return null;
        }
        try {
            if (this.mode == Mode.VOID) {
                int belowY = (int) Math.floor(location.getY() - 0.3);
                Block below = loaded(world, location.getBlockX(), belowY, location.getBlockZ());
                if (below == null || !below.getType().isAir()) {
                    return null;
                }
                return CompatHolder.COLLIDE_WITH_BLOCK.invokeExact(nativeActor, input, location.getBlockX(), belowY, location.getBlockZ());
            }
            double moveY = (double) CompatHolder.MOVEMENT_Y.invokeExact(input);
            if (moveY > 0.0) {
                return null;
            }
            double highest = moveY;
            BoundingBox expanded = actor.getBoundingBox().expand(0.5);
            boolean found = false;
            for (int[] offset : LAVA_OFFSETS) {
                int bx = location.getBlockX() + offset[0];
                int by = location.getBlockY() + offset[1];
                int bz = location.getBlockZ() + offset[2];
                Block block = loaded(world, bx, by, bz);
                if (block == null || block.getType() != Material.LAVA) {
                    continue;
                }
                double height = (8 - (((Levelled) block.getBlockData()).getLevel() & 7)) / 9.0;
                if (expanded.overlaps(new BoundingBox(bx, by + height, bz, bx + 1.0, by + height + 1.0, bz + 1.0))
                        && highest < by + height - location.getY()) {
                    highest = by + height - location.getY();
                    found = true;
                }
            }
            if (!found) {
                return null;
            }
            actor.setFallDistance(0.0f);
            CompatHolder.SET_ON_GROUND.invokeExact(nativeActor, true);
            return CompatHolder.WITH_Y.invokeExact(input, highest);
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot apply walker movement", error);
        }
    }

    @Override
    public void close() {
        this.closed = true;
        if (this.equipmentListener != null) {
            EquipmentChangeCompat.unregister(this.equipmentListener);
        }
        HandlerList.unregisterAll(this);
        this.holders.clear();
        syncHookActive();
        if (this.hooks != null) {
            try {
                this.hooks.close();
            } catch (Exception error) {
                throw new IllegalStateException("Cannot close WalkerCompat", error);
            }
        }
    }
}
