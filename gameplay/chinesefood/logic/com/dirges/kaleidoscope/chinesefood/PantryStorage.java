package com.dirges.kaleidoscope.chinesefood;

import com.dirges.kaleidoscope.runtime.block.RegionBlockAccess;
import com.dirges.kaleidoscope.runtime.compat.WorldGameRules;
import com.dirges.kaleidoscope.runtime.util.Items;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.IntStream;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.world.BukkitContainer;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.WorldlyContainer;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftInventoryProxy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/** One native container per block. Menus, hoppers and saved data all use the same slots. */
abstract class PantryStorage extends BlockEntityController implements BukkitContainer, WorldlyContainer, InventoryHolder {
    private static final int[] NONE = {};
    private static final String DATA = "kaleidoscope_chinesefood:storage";
    final ModulePlugin plugin;
    final Item[] slots;
    private final int[] indices;
    private final List<HumanEntity> viewers = new CopyOnWriteArrayList<>();
    private final Object container;
    private final Inventory inventory;
    private boolean loaded;
    private boolean removed;

    PantryStorage(BlockEntity entity, ModulePlugin plugin, int capacity) {
        super(entity);
        this.plugin = plugin;
        slots = new Item[capacity];
        Arrays.fill(slots, Item.empty());
        indices = IntStream.range(0, capacity).toArray();
        container = CraftEngine.instance().platform().createContainer(this);
        inventory = CraftInventoryProxy.INSTANCE.newInstance(container);
    }

    final World world() { return (World) blockEntity.world.world().platformWorld(); }
    final Location center() { return RegionBlockAccess.location(world(), blockEntity.pos).add(.5, .5, .5); }
    final boolean live() {
        return loaded && !removed && plugin.isEnabled() && blockEntity.world != null && blockEntity.isValid()
                && RegionBlockAccess.owned(world(), blockEntity.pos)
                && blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos, false) == blockEntity;
    }
    final void dirty() {
        if (blockEntity.world != null && !removed) blockEntity.world.blockEntityChanged(blockEntity.pos);
    }
    void changed(int index) { dirty(); }
    void saveState(CompoundTag data) {}
    void restoreState(CompoundTag data) {}
    boolean accepts(Item item) { return true; }

    @Override public final void saveCustomData(CompoundTag root) {
        var data = new CompoundTag();
        data.putInt("size", slots.length);
        for (int i = 0; i < slots.length; i++) {
            if (!slots[i].isEmpty()) data.putString("slot" + i, Items.encodeBytes((ItemStack) slots[i].platformItem()));
        }
        saveState(data);
        root.put(DATA, data);
    }

    @Override public final void loadCustomData(CompoundTag root) {
        if (!root.containsKey(DATA)) return;
        var data = root.getCompound(DATA);
        if (data.getInt("size", -1) != slots.length) throw new IllegalArgumentException("Unexpected pantry capacity");
        var restored = new Item[slots.length];
        for (int i = 0; i < slots.length; i++) {
            String text = data.getString("slot" + i, "");
            restored[i] = text.isEmpty() ? Item.empty() : ItemStackUtils.wrap(Items.decodeBytes(text, 3_000_000));
        }
        System.arraycopy(restored, 0, slots, 0, slots.length);
        restoreState(data);
    }

    @Override public void onLoad() { loaded = true; }
    @Override public void onUnload() {
        loaded = false;
        for (var viewer : viewers) {
            if (!(viewer instanceof Player player)) continue;
            if (Bukkit.isOwnedByCurrentRegion(player)) closeView(player);
            else if (plugin.isEnabled()) ModuleTasks.entity(player).run(plugin, task -> closeView(player), null);
        }
        viewers.clear();
    }
    private void closeView(Player player) {
        if (inventory.equals(player.getOpenInventory().getTopInventory())) player.closeInventory();
    }
    @Override public final void onRemove() {
        if (removed) return;
        removed = true;
        onUnload();
        if (blockEntity.world != null && WorldGameRules.blockDrops(world())) {
            var at = center();
            for (var item : slots) if (!item.isEmpty()) world().dropItem(at, (ItemStack) item.platformItem());
        }
        Arrays.fill(slots, Item.empty());
    }

    final Object handle() { return live() ? container : null; }
    private boolean valid(int index) { return index >= 0 && index < slots.length && live(); }
    @Override public final int containerSize() { return slots.length; }
    @Override public final boolean isEmpty() {
        if (live()) for (var item : slots) if (!item.isEmpty()) return false;
        return true;
    }
    @Override public final Item getItem(int i) { return valid(i) ? slots[i] : Item.empty(); }
    @Override public final Item removeItem(int i, int amount) {
        if (!valid(i) || amount <= 0 || slots[i].isEmpty()) return Item.empty();
        var before = slots[i];
        int count = Math.min(amount, before.count());
        slots[i] = count == before.count() ? Item.empty() : before.copyWithCount(before.count() - count);
        changed(i);
        return before.copyWithCount(count);
    }
    @Override public final Item removeItemNoUpdate(int i) { return removeItem(i, Integer.MAX_VALUE); }
    @Override public final void setItem(int i, Item value) {
        if (!valid(i)) return;
        if (value != null && !value.isEmpty() && (!accepts(value) || value.count() > maxStackSize())) return;
        slots[i] = value == null || value.isEmpty() ? Item.empty() : value;
        changed(i);
    }
    @Override public final void setChanged() { if (live()) changed(-1); }
    @Override public final void clearContent() {
        if (!live()) return;
        Arrays.fill(slots, Item.empty());
        changed(-1);
    }
    @Override public final boolean stillValid(net.momirealms.craftengine.core.entity.player.Player actor) {
        if (!live() || !(actor.platformPlayer() instanceof Player player) || !Bukkit.isOwnedByCurrentRegion(player)) return false;
        return player.getWorld() == world() && player.getLocation().distanceSquared(center()) <= 64;
    }
    @Override public final List<Item> contents() { return live() ? List.of(slots) : java.util.Collections.nCopies(slots.length, Item.empty()); }
    @Override public final WorldPosition position() {
        return blockEntity.world == null ? null : new WorldPosition(blockEntity.world.world(), blockEntity.pos);
    }
    @Override public int maxStackSize() { return 64; }
    @Override public final void setMaxStackSize(int ignored) {}
    @Override public final int[] getSlotsForFace(Direction face) { return live() ? indices : NONE; }
    @Override public final boolean canPlaceItem(int index, Item item) {
        return valid(index) && item != null && !item.isEmpty() && accepts(item)
                && (slots[index].isEmpty() || slots[index].isSimilar(item)
                    && slots[index].count() < Math.min(maxStackSize(), item.maxStackSize()));
    }
    @Override public final boolean canPlaceItemThroughFace(int index, Item item, Direction face) { return canPlaceItem(index, item); }
    @Override public final boolean canTakeItemThroughFace(int index, Item item, Direction face) { return valid(index); }
    @Override public final void onOpen(HumanEntity player) { viewers.add(player); }
    @Override public final void onClose(HumanEntity player) { viewers.remove(player); }
    @Override public final List<HumanEntity> getViewers() { return viewers; }
    @Override public final InventoryHolder getOwner() { return this; }
    @Override public final Inventory getInventory() { return inventory; }
}
