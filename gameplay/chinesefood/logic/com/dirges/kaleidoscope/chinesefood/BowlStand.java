package com.dirges.kaleidoscope.chinesefood;

import com.dirges.kaleidoscope.runtime.block.RegionBlockAccess;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

final class BowlStand extends PantryStorage {
    private static final int LIMIT = 3;
    private static final int INTERVAL = 10;
    private boolean inspect = true, refresh = true, moving;
    private int cooldown;

    BowlStand(BlockEntity entity, ModulePlugin plugin) { super(entity, plugin, 1); }
    @Override public int maxStackSize() { return LIMIT; }
    @Override boolean accepts(Item stack) { return stack.id().asString().equals("minecraft:bowl"); }
    int count() { return slots[0].isEmpty() ? 0 : slots[0].count(); }
    int signal() { return Math.min(15, count() * 5); }
    @Override void changed(int index) { refresh = true; dirty(); }
    @Override void saveState(CompoundTag data) { data.putInt("cooldown", cooldown); }
    @Override void restoreState(CompoundTag data) {
        cooldown = Math.clamp(data.getInt("cooldown", 0), 0, INTERVAL);
        inspect = refresh = true;
    }
    void neighborChanged() { inspect = true; cooldown = 0; }
    private void display(boolean toggle) {
        var state = blockEntity.blockState;
        var next = state.with(state.<Integer>getProperty("bowl_count"), count());
        if (toggle) {
            var wood = state.<Boolean>getProperty("is_wooden");
            next = next.with(wood, !state.get(wood));
        }
        refresh = false;
        if (next != state && !LevelWriterProxy.INSTANCE.setBlock(blockEntity.world.world().minecraftWorld(),
                LocationUtils.toBlockPos(blockEntity.pos), next.customBlockState().minecraftState(), UpdateFlags.UPDATE_ALL))
            refresh = true;
    }

    boolean use(Player player) {
        if (!live() || moving) return false;
        var held = player.getInventory().getItemInMainHand();
        String sound;
        if (held.isEmpty() && player.isSneaking()) {
            display(true);
            sound = "rotate_item";
        } else if (held.isEmpty() && count() > 0) {
            var item = removeItem(0, 1);
            if (item.isEmpty()) return false;
            display(false);
            Items.give(player, (ItemStack) item.platformItem());
            sound = "remove_item";
        } else if (held.getType() == Material.BOWL && count() < LIMIT) {
            var single = ItemStackUtils.wrap(held.asOne());
            if (!canPlaceItem(0, single)) return false;
            setItem(0, single.copyWithCount(count() + 1));
            Items.consume(player, held);
            display(false);
            sound = "add_item";
        } else return false;
        world().playSound(center(), "minecraft:entity.item_frame." + sound, org.bukkit.SoundCategory.BLOCKS,
                sound.equals("remove_item") ? .8f : 1f, 1f);
        return true;
    }

    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState state) {
        return createTickerHelper((BlockEntityTicker<BowlStand>) (level, pos, block, stand) -> stand.tick());
    }
    private void tick() {
        if (!refresh && (!inspect || cooldown > 0)) {
            if (inspect) cooldown--;
            return;
        }
        if (!live() || moving) return;
        if (inspect) {
            if (cooldown > 0) cooldown--;
            else {
                cooldown = INTERVAL;
                if (count() < LIMIT) {
                    moving = true;
                    try { pull(); } finally { moving = false; }
                }
            }
        }
        if (refresh && live()) display(false);
    }

    private static Inventory inventory(Container source) {
        // A double chest can extend into another region. Use only the local half.
        return source instanceof Chest chest ? chest.getBlockInventory() : source.getInventory();
    }
    private void pull() {
        var below = blockEntity.pos.relative(net.momirealms.craftengine.core.util.Direction.DOWN);
        if (!RegionBlockAccess.owned(world(), below)) return;
        Block source = world().getBlockAt(below.x(), below.y(), below.z());
        if (source.getType() == Material.HOPPER) { inspect = false; return; }
        var fridge = RegionBlockAccess.existing(world(), below, ColdStorage.class);
        Inventory from;
        if (fridge != null && fridge.live()) from = fridge.getInventory();
        else if (source.getState(false) instanceof Container container) {
            if (container.isLocked()) return;
            from = inventory(container);
        } else { inspect = false; return; }
        int limit = switch (from.getType()) {
            case FURNACE, BLAST_FURNACE, SMOKER -> 1;
            case CHEST, BARREL, SHULKER_BOX, DISPENSER, DROPPER, CRAFTER -> from.getSize();
            default -> 0;
        };
        for (int index = 0; index < limit; index++) {
            var stack = from.getItem(index);
            if (stack == null || stack.getType() != Material.BOWL) continue;
            var one = stack.asOne();
            var item = ItemStackUtils.wrap(one);
            if (!canPlaceItem(0, item)) continue;
            var access = plugin.context().protection();
            if (!access.automationAllowed(center()) || !access.automationAllowed(source.getLocation())) return;
            var before = stack.clone();
            var event = new InventoryMoveItemEvent(from, one.clone(), getInventory(), false);
            if (!event.callEvent() || !event.getItem().equals(one) || !live() || !canPlaceItem(0, item)) return;
            if (fridge != null) {
                if (!fridge.live()) return;
            } else if (!(source.getState(false) instanceof Container now) || now.isLocked() || !from.equals(inventory(now))) return;
            if (!before.equals(from.getItem(index))) return;
            from.setItem(index, before.getAmount() == 1 ? null : before.asQuantity(before.getAmount() - 1));
            setItem(0, item.copyWithCount(count() + 1));
            return;
        }
    }
}
