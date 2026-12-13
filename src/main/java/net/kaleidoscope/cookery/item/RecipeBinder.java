package net.kaleidoscope.cookery.item;

import net.kaleidoscope.cookery.plugin.KaleidoscopeCookeryPlugin;
import net.kaleidoscope.cookery.util.RecipeUtils;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

// The binder owns the original cards. The selection menu only displays copies.
public final class RecipeBinder {
    public static final int CAPACITY = 32;
    private static final NamespacedKey CARDS = new NamespacedKey(KaleidoscopeCookeryPlugin.instance(), "binder_cards");
    private static final NamespacedKey SELECTION = new NamespacedKey(KaleidoscopeCookeryPlugin.instance(), "binder_selection");
    private static final int MAX_CARD_BYTES = 16384;
    private final List<byte[]> cards;
    private int selected;

    private RecipeBinder(List<byte[]> cards, int selected) {
        this.cards = new ArrayList<>(cards);
        this.selected = selected >= 0 && selected < cards.size() ? selected : -1;
    }

    public static boolean isBinder(ItemStack item) {
        return item != null && item.getAmount() == 1 && ItemKeys.RECIPE_BINDER.equals(CraftEngineItems.getCustomItemId(item));
    }

    public static RecipeBinder read(ItemStack binder) {
        if (!isBinder(binder)) return null;
        var data = binder.getItemMeta().getPersistentDataContainer();
        var cards = data.getOrDefault(CARDS, PersistentDataType.LIST.byteArrays(), List.of());
        if (cards.size() > CAPACITY) return null;
        return new RecipeBinder(cards, data.getOrDefault(SELECTION, PersistentDataType.INTEGER, -1));
    }

    public static ItemStack resolve(Item tool) {
        ItemStack stack = ItemStackUtils.getBukkitStack(tool);
        if (!ItemMatch.is(tool, ItemKeys.RECIPE_BINDER)) return stack;
        RecipeBinder binder = read(stack);
        return binder == null ? null : binder.card(binder.selected);
    }

    private static boolean recorded(ItemStack item) {
        return item != null && !item.isEmpty() && item.getAmount() <= item.getMaxStackSize()
                && ItemKeys.RECIPE_ITEM_HAS_RECIPE.equals(CraftEngineItems.getCustomItemId(item))
                && RecipeUtils.hasRecipe(item) && !RecipeUtils.recordedIngredients(item).isEmpty();
    }

    public int size() {
        return cards.size();
    }

    public ItemStack card(int index) {
        if (index < 0 || index >= cards.size()) return null;
        byte[] raw = cards.get(index);
        if (raw.length == 0 || raw.length > MAX_CARD_BYTES) return null;
        try {
            ItemStack item = ItemStack.deserializeBytes(raw);
            return recorded(item) ? item : null;
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    public boolean add(ItemStack item) {
        if (cards.size() >= CAPACITY || !recorded(item)) return false;
        byte[] raw = item.serializeAsBytes();
        if (raw.length > MAX_CARD_BYTES) return false;
        cards.add(raw);
        return true;
    }

    public ItemStack removeFirst() {
        ItemStack item = card(0);
        if (item != null) {
            cards.removeFirst();
            if (selected >= 0) selected--;
        }
        return item;
    }

    public boolean select(int index) {
        if (card(index) == null) return false;
        selected = index;
        return true;
    }

    public ItemStack save(ItemStack original) {
        ItemStack result = original.clone();
        ItemMeta meta = result.getItemMeta();
        var data = meta.getPersistentDataContainer();
        if (cards.isEmpty()) data.remove(CARDS);
        else data.set(CARDS, PersistentDataType.LIST.byteArrays(), cards);
        if (selected < 0) data.remove(SELECTION);
        else data.set(SELECTION, PersistentDataType.INTEGER, selected);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.text(size() + " / " + CAPACITY, NamedTextColor.GRAY));
        ItemStack chosen = card(selected);
        if (chosen != null) lines.add(Component.text("▶ ", NamedTextColor.GOLD).append(chosen.displayName()));
        lines.add(Component.translatable("tooltip.kaleidoscopecookery.recipe_binder").color(NamedTextColor.GRAY));
        meta.lore(lines);
        result.setItemMeta(meta);
        return result;
    }
}
