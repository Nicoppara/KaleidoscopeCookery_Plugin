package com.dirges.kaleidoscope.runtime.compat;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolves NMS classes that moved between subpackages or were renamed across MC 1.21.1-26.3.
 */
public final class EntityClassResolver {
    // NMS classes are fixed for the lifetime of this server loader. Cache misses too,
    // so optional lookups do not repeatedly throw for names from other MC versions.
    private static final Map<String, Optional<Class<?>>> CACHE = new ConcurrentHashMap<>();

    private EntityClassResolver() { }

    private static Optional<Class<?>> lookup(String name) {
        try {
            return Optional.of(Class.forName(name, false, EntityClassResolver.class.getClassLoader()));
        } catch (ClassNotFoundException missing) {
            return Optional.empty();
        }
    }

    public static Class<?> resolve(String... candidates) {
        Class<?> found = resolveOptional(candidates);
        if (found != null) return found;
        throw new IllegalStateException("None of the candidate NMS classes exist: " + String.join("|", candidates));
    }

    public static Class<?> resolveOptional(String... candidates) {
        for (String name : candidates) {
            var found = CACHE.computeIfAbsent(name, EntityClassResolver::lookup);
            if (found.isPresent()) return found.get();
        }
        return null;
    }

    public static Class<?> villager() {
        return resolve(
                "net.minecraft.world.entity.npc.villager.Villager",
                "net.minecraft.world.entity.npc.Villager");
    }

    public static Class<?> abstractVillager() {
        return resolve(
                "net.minecraft.world.entity.npc.villager.AbstractVillager",
                "net.minecraft.world.entity.npc.AbstractVillager");
    }

    public static Class<?> villagerData() {
        return resolve(
                "net.minecraft.world.entity.npc.villager.VillagerData",
                "net.minecraft.world.entity.npc.VillagerData");
    }

    public static Class<?> villagerProfession() {
        return resolve(
                "net.minecraft.world.entity.npc.villager.VillagerProfession",
                "net.minecraft.world.entity.npc.VillagerProfession");
    }

    public static Class<?> zombieVillager() {
        return resolve(
                "net.minecraft.world.entity.monster.zombie.ZombieVillager",
                "net.minecraft.world.entity.monster.ZombieVillager");
    }

    public static Class<?> phantom() {
        return resolve(
                "net.minecraft.world.entity.monster.Phantom",
                "net.minecraft.world.entity.monster.phantom.Phantom");
    }

    public static Class<?> cod() {
        return resolve(
                "net.minecraft.world.entity.animal.fish.Cod",
                "net.minecraft.world.entity.animal.Cod");
    }

    public static Class<?> abstractSchoolingFish() {
        return resolve(
                "net.minecraft.world.entity.animal.fish.AbstractSchoolingFish",
                "net.minecraft.world.entity.animal.AbstractSchoolingFish");
    }

    public static Class<?> snowball() {
        return resolve(
                "net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball",
                "net.minecraft.world.entity.projectile.Snowball");
    }

    public static Class<?> throwableItemProjectile() {
        return resolve(
                "net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile",
                "net.minecraft.world.entity.projectile.ThrowableItemProjectile");
    }

    public static Class<?> abstractBoat() {
        return resolve(
                "net.minecraft.world.entity.vehicle.boat.AbstractBoat",
                "net.minecraft.world.entity.vehicle.AbstractBoat",
                "net.minecraft.world.entity.vehicle.Boat");
    }

    public static Class<?> criteriaTriggers() {
        return resolve(
                "net.minecraft.advancements.triggers.CriteriaTriggers",
                "net.minecraft.advancements.CriteriaTriggers",
                "net.minecraft.advancements.criterion.CriteriaTriggers");
    }

    public static Class<?> containerClickType() {
        return resolve(
                "net.minecraft.world.inventory.ContainerInput",
                "net.minecraft.world.inventory.ClickType");
    }

    public static Class<?> itemInstanceOrStack() {
        return resolve(
                "net.minecraft.world.item.ItemInstance",
                "net.minecraft.world.item.ItemStack");
    }

    public static Class<?> dummyLevelAccessor() {
        return resolveOptional(
                "org.bukkit.craftbukkit.util.DummyLevelAccessor",
                "org.bukkit.craftbukkit.util.DummyGeneratorAccess");
    }
}
