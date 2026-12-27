package com.dirges.kaleidoscope.runtime.compat;

import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftItemStackProxy;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Stack-specific cooldowns keep independent custom groups on a shared material. */
public final class ItemCompat {
    private ItemCompat() { }

    public static Object unwrap(ItemStack bukkitStack) {
        return ItemStackUtils.unwrap(bukkitStack);
    }

    public static Object asNMSCopy(ItemStack bukkitStack) {
        return CraftItemStackProxy.INSTANCE.asNMSCopy(bukkitStack);
    }

    public static ItemStack asCraftMirror(Object nmsStack) {
        return ItemStackUtils.asCraftMirror(nmsStack);
    }

    public static ItemStack asBukkitCopy(Object nmsStack) {
        return nmsStack == null ? null : NativeGameplay.bridge().copyItem(nmsStack);
    }

    public static boolean hasCooldown(Player player, ItemStack item) {
        return player != null && item != null && !item.isEmpty() && player.hasCooldown(item);
    }

    public static int getCooldown(Player player, ItemStack item) {
        return player == null || item == null || item.isEmpty() ? 0 : player.getCooldown(item);
    }

    public static void setCooldown(Player player, ItemStack item, int ticks) {
        if (player != null && item != null && !item.isEmpty()) player.setCooldown(item, ticks);
    }
}
