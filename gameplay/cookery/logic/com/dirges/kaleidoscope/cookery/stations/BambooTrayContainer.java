package com.dirges.kaleidoscope.cookery.stations;

import java.util.Arrays;
import java.util.List;
import net.momirealms.craftengine.bukkit.world.BukkitContainer;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.WorldlyContainer;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftInventoryProxy;
import org.bukkit.entity.HumanEntity;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/** Expose the four actual tray stacks to vanilla hoppers, including a cancelled move's write-back. */
final class BambooTrayContainer implements BukkitContainer, WorldlyContainer, InventoryHolder {
    private final KitchenDevice tray;
    private final Item[] slots;
    private final int[] progress, completed;
    private final Inventory inventory;
    final Object handle;

    BambooTrayContainer(KitchenDevice tray, Item[] slots, int[] progress, int[] completed) {
        this.tray = tray;
        this.slots = slots;
        this.progress = progress;
        this.completed = completed;
        handle = CraftEngine.instance().platform().createContainer(this);
        inventory = CraftInventoryProxy.INSTANCE.newInstance(handle);
    }

    private boolean owned() {
        var entity = tray.blockEntity();
        return entity.world != null && entity.isValid() && KitchenDevice.accessible(tray.block());
    }
    private boolean valid(int slot) { return slot >= 0 && slot < 4 && owned(); }
    @Override public int containerSize() { return 4; }
    @Override public boolean isEmpty() {
        if (owned()) for (Item item : slots) if (!item.isEmpty()) return false;
        return true;
    }
    @Override public Item getItem(int slot) { return valid(slot) ? slots[slot] : Item.empty(); }
    @Override public Item removeItem(int slot, int amount) {
        if (!valid(slot) || amount < 1 || slots[slot].isEmpty()) return Item.empty();
        Item before = slots[slot];
        int count = Math.min(before.count(), amount);
        // A hopper may restore this stack immediately on a cancelled move. Only reset on a
        // committed change, or when a different stack is inserted into the empty slot.
        slots[slot] = count == before.count() ? Item.empty() : before.copyWithCount(before.count() - count);
        tray.changed();
        return before.copyWithCount(count);
    }
    @Override public Item removeItemNoUpdate(int slot) { return removeItem(slot, Integer.MAX_VALUE); }
    @Override public void setItem(int slot, Item item) {
        if (!valid(slot)) return;
        Item before = slots[slot];
        slots[slot] = item == null || item.isEmpty() ? Item.empty() : item;
        if (slots[slot].isEmpty() || !before.isEmpty() && !before.isSimilar(item)) {
            progress[slot] = completed[slot] = 0;
        }
        tray.changed();
    }
    @Override public void setChanged() {
        if (!owned()) return;
        for (int i=0; i<4; i++) if (slots[i].isEmpty()) progress[i] = completed[i] = 0;
        tray.changed();
    }
    @Override public void clearContent() {
        if (!owned()) return;
        Arrays.fill(slots, Item.empty());
        Arrays.fill(progress, 0);
        Arrays.fill(completed, 0);
        tray.changed();
    }
    @Override public boolean stillValid(Player player) { return owned(); }
    @Override public List<Item> contents() { return List.of(getItem(0),getItem(1),getItem(2),getItem(3)); }
    @Override public WorldPosition position() {
        var entity = tray.blockEntity();
        return entity.world == null ? null : new WorldPosition(entity.world.world(), entity.pos);
    }
    @Override public int maxStackSize() { return 64; }
    @Override public void setMaxStackSize(int size) {}
    @Override public int[] getSlotsForFace(Direction face) { return owned() ? new int[]{0,1,2,3} : new int[0]; }
    @Override public boolean canPlaceItem(int slot, Item item) {
        if (!valid(slot) || item == null || item.isEmpty()) return false;
        if (slots[slot].isEmpty()) return true;
        return completed[slot] == 0 && slots[slot].isSimilar(item) && slots[slot].count() < slots[slot].maxStackSize();
    }
    @Override public boolean canPlaceItemThroughFace(int slot, Item item, Direction face) {
        return face != Direction.DOWN && canPlaceItem(slot, item);
    }
    @Override public boolean canTakeItemThroughFace(int slot, Item item, Direction face) {
        return face == Direction.DOWN && valid(slot) && completed[slot] != 0 && !slots[slot].isEmpty();
    }
    @Override public void onOpen(HumanEntity player) {}
    @Override public void onClose(HumanEntity player) {}
    @Override public List<HumanEntity> getViewers() { return List.of(); }
    @Override public InventoryHolder getOwner() { return this; }
    @Override public Inventory getInventory() { return inventory; }
}
