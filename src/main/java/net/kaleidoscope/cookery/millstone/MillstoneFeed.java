package net.kaleidoscope.cookery.millstone;

import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.libraries.nbt.ListTag;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.HumanEntity;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.List;

final class MillstoneFeed implements InventoryHolder {
    private final MillstoneController owner;
    private final Inventory inventory;

    MillstoneFeed(MillstoneController owner, String title) {
        this.owner = owner;
        inventory = Bukkit.createInventory(this, 9, Component.text(title == null ? "石磨供料箱" : title));
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    void onClose(HumanEntity viewer) {
        owner.markChanged();
        if (inventory.getViewers().stream().allMatch(viewer::equals)) {
            owner.feedAvailable(this);
        }
    }

    void close() {
        List.copyOf(inventory.getViewers()).forEach(HumanEntity::closeInventory);
    }

    boolean supply() {
        if (!inventory.getViewers().isEmpty()) {
            return false;
        }
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            int taken = owner.startBatch(ItemStackUtils.wrap(stack));
            if (taken > 0) {
                if (taken == stack.getAmount()) {
                    inventory.clear(slot);
                } else {
                    stack.subtract(taken);
                    inventory.setItem(slot, stack);
                }
                return true;
            }
        }
        return false;
    }

    ListTag save() {
        var entries = new ListTag();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            var entry = new CompoundTag();
            entry.putInt("slot", slot);
            entry.put("item", ItemStackUtils.wrap(stack).toNBT());
            entries.add(entry);
        }
        return entries;
    }

    void load(ListTag entries, int version) {
        if (entries == null) return;
        for (var tag : entries) {
            if (tag instanceof CompoundTag entry) {
                int slot = entry.getInt("slot", -1);
                Object stack = ItemStackUtils.parseMinecraftItem(entry.get("item"), version);
                if (slot >= 0 && slot < inventory.getSize() && stack != null) {
                    inventory.setItem(slot, ItemStackUtils.getBukkitStack(stack));
                }
            }
        }
    }

    void drain(java.util.function.Consumer<Item> destination) {
        for (var stack : inventory.getContents()) {
            if (stack != null && !stack.isEmpty()) {
                destination.accept(ItemStackUtils.wrap(stack));
            }
        }
        inventory.clear();
    }
}
