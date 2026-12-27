package com.dirges.kaleidoscope.end.platform;

import com.dirges.kaleidoscope.runtime.util.Items;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.craftbukkit.enchantments.CraftEnchantment;
import org.bukkit.enchantments.Enchantment;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Multi-version (1.21.1-26.3) Void Conch enchanting table modifier:
 * handles EnchantmentInstance as either class fields (1.21.1-1.21.4) or record accessors (1.21.5+).
 */
final class ConchEnchantingCompat {
    private static final MethodHandle INSTANCE_ENCHANTMENT = resolveEnchantmentAccessor();
    private static final MethodHandle INSTANCE_LEVEL = resolveLevelAccessor();

    private final Field slots;
    private final Field random;
    private final Method getList;
    private final List<Holder<net.minecraft.world.item.enchantment.Enchantment>> extra = new ArrayList<>();
    private final ThreadLocal<Boolean> merging = new ThreadLocal<>();

    private static MethodHandle resolveEnchantmentAccessor() {
        try {
            Method method = EnchantmentInstance.class.getMethod("enchantment");
            return MethodHandles.publicLookup().unreflect(method)
                    .asType(MethodType.methodType(Holder.class, EnchantmentInstance.class));
        } catch (ReflectiveOperationException absentOn1214) {
            try {
                Field field = EnchantmentInstance.class.getField("enchantment");
                return MethodHandles.publicLookup().unreflectGetter(field)
                        .asType(MethodType.methodType(Holder.class, EnchantmentInstance.class));
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Cannot resolve EnchantmentInstance.enchantment", error);
            }
        }
    }

    private static MethodHandle resolveLevelAccessor() {
        try {
            Method method = EnchantmentInstance.class.getMethod("level");
            return MethodHandles.publicLookup().unreflect(method)
                    .asType(MethodType.methodType(int.class, EnchantmentInstance.class));
        } catch (ReflectiveOperationException absentOn1214) {
            try {
                Field field = EnchantmentInstance.class.getField("level");
                return MethodHandles.publicLookup().unreflectGetter(field)
                        .asType(MethodType.methodType(int.class, EnchantmentInstance.class));
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Cannot resolve EnchantmentInstance.level", error);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Holder<net.minecraft.world.item.enchantment.Enchantment> enchantmentOf(EnchantmentInstance instance) {
        try {
            return (Holder<net.minecraft.world.item.enchantment.Enchantment>) INSTANCE_ENCHANTMENT.invokeExact(instance);
        } catch (Throwable error) {
            throw new IllegalStateException("Cannot read EnchantmentInstance enchantment", error);
        }
    }

    private static int levelOf(EnchantmentInstance instance) {
        try {
            return (int) INSTANCE_LEVEL.invokeExact(instance);
        } catch (Throwable error) {
            throw new IllegalStateException("Cannot read EnchantmentInstance level", error);
        }
    }

    ConchEnchantingCompat() {
        try {
            this.slots = EnchantmentMenu.class.getDeclaredField("enchantSlots");
            this.slots.setAccessible(true);
            this.random = EnchantmentMenu.class.getDeclaredField("random");
            this.random.setAccessible(true);
            this.getList = EnchantmentMenu.class.getDeclaredMethod("getEnchantmentList", RegistryAccess.class, ItemStack.class, int.class, int.class);
            this.getList.setAccessible(true);
            for (String id : List.of("void_assault", "void_echo", "void_shot", "void_walker")) {
                Enchantment bukkitEnchantment = Registry.ENCHANTMENT.get(new NamespacedKey("kaleidoscope_end", id));
                if (bukkitEnchantment != null) {
                    this.extra.add(CraftEnchantment.bukkitToMinecraftHolder(bukkitEnchantment));
                }
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Native conch enchantment menu API changed", error);
        }
    }

    @SuppressWarnings("unchecked")
    Object modify(Object menu, Object[] args) {
        if (Boolean.TRUE.equals(this.merging.get())) {
            return args[4];
        }
        try {
            Container enchantSlots = (Container) this.slots.get(menu);
            if (!Items.id(ItemStackUtils.asCraftMirror(enchantSlots.getItem(1))).equals("kaleidoscope_end:void_conch")) {
                return args[4];
            }
            this.merging.set(true);
            try {
                List<EnchantmentInstance> result = new ArrayList<>((List<EnchantmentInstance>) args[4]);
                ItemStack targetStack = (ItemStack) args[1];
                int slot = (Integer) args[2];
                int levelCost = (Integer) args[3];
                List<EnchantmentInstance> second = (List<EnchantmentInstance>) this.getList.invoke(menu, args[0], targetStack, slot + 1, levelCost);
                mergeSecondRoll(result, second);
                RandomSource rng = (RandomSource) this.random.get(menu);
                maybeApplyExtraVoidEnchant(result, targetStack, levelCost, rng);
                return result;
            } finally {
                this.merging.remove();
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot apply source void-conch enchantments", error);
        }
    }

    private static void mergeSecondRoll(List<EnchantmentInstance> result, List<EnchantmentInstance> second) {
        for (EnchantmentInstance candidate : second) {
            Holder<net.minecraft.world.item.enchantment.Enchantment> holder = enchantmentOf(candidate);
            boolean merged = false;
            for (int i = 0; i < result.size(); i++) {
                EnchantmentInstance old = result.get(i);
                if (!enchantmentOf(old).equals(holder)) {
                    continue;
                }
                int newer = levelOf(candidate);
                int previous = levelOf(old);
                int maxLevel = holder.value().getMaxLevel();
                if (newer > previous) {
                    result.set(i, candidate);
                } else if (newer == previous && newer < maxLevel) {
                    result.set(i, new EnchantmentInstance(holder, newer + 1));
                }
                merged = true;
                break;
            }
            if (!merged && compatibleWith(result, holder)) {
                result.add(candidate);
            }
        }
    }

    private void maybeApplyExtraVoidEnchant(List<EnchantmentInstance> result, ItemStack targetStack, int levelCost, RandomSource rng) {
        if (rng.nextFloat() > 0.6f) {
            return;
        }
        // 26.x erases ItemInstance.is(T) to is(Object); 1.21.x only has is(Item).
        boolean isBook = targetStack.getItem() == net.minecraft.world.item.Items.BOOK;
        List<Holder<net.minecraft.world.item.enchantment.Enchantment>> eligible = new ArrayList<>();
        for (Holder<net.minecraft.world.item.enchantment.Enchantment> holder : this.extra) {
            if ((isBook || holder.value().canEnchant(targetStack)) && compatibleWith(result, holder)) {
                eligible.add(holder);
            }
        }
        if (eligible.isEmpty()) {
            return;
        }
        Holder<net.minecraft.world.item.enchantment.Enchantment> holder = eligible.get(rng.nextInt(eligible.size()));
        int level = drawWeightedLevel(holder.value(), levelCost, rng);
        if (level > 0) {
            result.add(new EnchantmentInstance(holder, level));
        }
    }

    private static int drawWeightedLevel(net.minecraft.world.item.enchantment.Enchantment definition, int levelCost, RandomSource rng) {
        int maximum = definition.getMaxLevel();
        for (int level = 1; level <= maximum; level++) {
            if (definition.getMinCost(level) > levelCost) {
                maximum = level - 1;
                break;
            }
        }
        if (maximum <= 0) {
            return 0;
        }
        int total = 0;
        for (int level = 1; level <= maximum; level++) {
            total += level + 1;
        }
        int draw = 1 + rng.nextInt(total);
        for (int level = 1; level <= maximum; level++) {
            draw -= level + 1;
            if (draw <= 0) {
                return level;
            }
        }
        return 0;
    }

    private static boolean compatibleWith(List<EnchantmentInstance> values, Holder<net.minecraft.world.item.enchantment.Enchantment> holder) {
        for (EnchantmentInstance old : values) {
            if (!net.minecraft.world.item.enchantment.Enchantment.areCompatible(holder, enchantmentOf(old))) {
                return false;
            }
        }
        return true;
    }
}
