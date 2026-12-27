package com.dirges.kaleidoscope.chinesefood;

import com.dirges.kaleidoscope.runtime.util.Items;
import java.util.Arrays;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** Each half owns its menu. Inactive, unmodified shelves do no per-slot work. */
final class ColdStorage extends PantryStorage {
    private static final NamespacedKey LEVEL = new NamespacedKey("kaleidoscope_tavern", "brew_level");
    private final boolean upper;
    private final Item[] inputs;
    private final ColdRecipe[] recipes;
    private final int[] progress;
    private long changedSlots, running, pending;
    private int retry;
    private int saveClock;

    ColdStorage(BlockEntity entity, ModulePlugin plugin, boolean upper) {
        super(entity, plugin, ColdRecipe.capacity(upper));
        this.upper = upper;
        inputs = new Item[slots.length];
        recipes = new ColdRecipe[slots.length];
        progress = new int[slots.length];
    }

    void open(Player player) {
        if (!live()) return;
        var view = player.openInventory(getInventory());
        if (view == null || !view.getTopInventory().equals(getInventory())) return;
        if (!live()) { player.closeInventory(); return; }
        view.setTitle(upper ? "冰箱 · 冷藏层" : "冰箱 · 冷冻层");
        long active = running;
        if (active != 0) {
            int nearest = Integer.MAX_VALUE;
            for (long bits = active; bits != 0; bits &= bits - 1) {
                int i = Long.numberOfTrailingZeros(bits);
                nearest = Math.min(nearest, recipes[i].ticks(inputs[i].count()) - progress[i] + 1);
            }
            player.sendActionBar(Component.text(Long.bitCount(active) + " 格处理中，最快还需 " + ((nearest + 19) / 20) + " 秒"));
        }
    }

    @Override void changed(int index) {
        changedSlots |= index < 0 ? (1L << slots.length) - 1 : 1L << index;
        dirty();
    }
    private boolean same(int i) {
        return inputs[i] != null && !slots[i].isEmpty() && inputs[i].count() == slots[i].count()
                && inputs[i].isSimilar(slots[i]);
    }
    private void examine(int i) {
        if (same(i)) return;
        pending &= ~(1L << i);
        var stack = slots[i];
        var recipe = stack.isEmpty() ? null : ColdRecipe.find(upper, stack.id().asString());
        recipes[i] = recipe;
        inputs[i] = recipe == null ? null : stack.copyWithCount(stack.count());
        progress[i] = 0;
        if (recipe == null) running &= ~(1L << i);
        else running |= 1L << i;
    }

    @Override void saveState(CompoundTag data) {
        for (long bits = running | pending; bits != 0; bits &= bits - 1) {
            int i = Long.numberOfTrailingZeros(bits);
            if (progress[i] > 0 && same(i)) data.putInt("progress" + i, progress[i]);
        }
    }

    @Override void restoreState(CompoundTag data) {
        pending = running = changedSlots = 0;
        Arrays.fill(inputs, null);
        for (int i = 0; i < slots.length; i++) {
            examine(i);
            if (recipes[i] != null) progress[i] = Math.clamp(data.getInt("progress" + i, 0), 0,
                    recipes[i].ticks(slots[i].count()));
        }
    }

    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState state) {
        return createTickerHelper((BlockEntityTicker<ColdStorage>) (level, pos, block, storage) -> storage.tick());
    }

    private void tick() {
        if (pending != 0 && ++retry >= 100) {
            retry = 0;
            running |= pending;
            pending = 0;
        }
        if ((running | changedSlots) == 0 || !live() || !plugin.context().craftEngine().ready()) return;
        long updates = changedSlots;
        changedSlots = 0;
        for (; updates != 0; updates &= updates - 1) examine(Long.numberOfTrailingZeros(updates));
        if (running == 0) return;
        for (long bits = running; bits != 0; bits &= bits - 1) {
            int i = Long.numberOfTrailingZeros(bits);
            var recipe = recipes[i];
            int count = inputs[i].count();
            if (progress[i] < recipe.ticks(count)) {
                progress[i]++;
                continue;
            }
            if (!same(i)) { examine(i); continue; }
            // Missing cross-module results and reloads leave the original stack intact.
            var output = Items.create(recipe.output, count);
            if (output == null || output.isEmpty() || output.getAmount() != count || output.getMaxStackSize() < count) {
                running &= ~(1L << i);
                pending |= 1L << i;
                continue;
            }
            if (recipe == ColdRecipe.TEA) copyBrewLevel((ItemStack) slots[i].platformItem(), output);
            if (!live() || !plugin.context().craftEngine().ready() || !same(i)) continue;
            slots[i] = ItemStackUtils.wrap(output);
            examine(i);
            dirty();
        }
        if (++saveClock >= 20) { saveClock = 0; dirty(); }
    }

    static void copyBrewLevel(ItemStack input, ItemStack output) {
        Integer raw = input.getPersistentDataContainer().get(LEVEL, PersistentDataType.INTEGER);
        if (raw == null) return;
        int level = Math.clamp(raw, 0, 6);
        output.editMeta(meta -> {
            meta.getPersistentDataContainer().set(LEVEL, PersistentDataType.INTEGER, level);
            if (level > 0) {
                var lore = meta.lore() == null ? new java.util.ArrayList<Component>() : new java.util.ArrayList<>(meta.lore());
                lore.add(Component.translatable("tooltip.kaleidoscope_tavern.bottle_block.brew_level",
                        Component.translatable("message.kaleidoscope_tavern.barrel.brew_level." + level))
                        .color(NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
                meta.lore(lore);
            }
        });
    }
}
