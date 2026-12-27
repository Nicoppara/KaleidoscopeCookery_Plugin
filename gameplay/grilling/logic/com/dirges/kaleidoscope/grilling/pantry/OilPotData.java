package com.dirges.kaleidoscope.grilling.pantry;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.util.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import java.util.List;
import java.util.ArrayList;

/** Native damage encodes remaining points exactly as the kitchen plugin expects. */
public final class OilPotData {
    public static final String FILLED = "kaleidoscopecookery:oil_pot", EMPTY = "kaleidoscopecookery:oil_pot_empty";
    public static final String FALLBACK = "kaleidoscope_grilling:oil_pot", FALLBACK_EMPTY = "kaleidoscope_grilling:oil_pot_empty";
    private static final NamespacedKey TYPE = new NamespacedKey("kaleidoscope_grilling", "oil_type");
    private OilPotData() { }
    public static boolean pot(ItemStack item) { String id = Items.id(item); return id.equals(FILLED) || id.equals(EMPTY) || id.equals(FALLBACK) || id.equals(FALLBACK_EMPTY); }
    public static boolean typed(ItemStack item) { return pot(item) && !item.getPersistentDataContainer().getOrDefault(TYPE, PersistentDataType.STRING, "").isEmpty(); }
    public static OilPotState read(ItemStack item) {
        if (!pot(item) || item.getAmount() != 1) throw new IllegalArgumentException("Expected exactly one oil pot");
        var type = OilPotState.Type.of(item.getPersistentDataContainer().getOrDefault(TYPE, PersistentDataType.STRING, ""));
        String id = Items.id(item);
        int points = id.equals(EMPTY) || id.equals(FALLBACK_EMPTY) ? 0 : Math.clamp(256 - ItemStackUtils.wrap(item).damage().orElse(0), 0, type.capacity());
        return new OilPotState(type, points);
    }
    public static ItemStack write(ItemStack original, OilPotState state, KaleidoscopeGrillingPlugin plugin) {
        boolean kitchen = Items.create(FILLED, 1) != null && Items.create(EMPTY, 1) != null;
        String id = state.points() == 0 ? kitchen ? EMPTY : FALLBACK_EMPTY : kitchen ? FILLED : FALLBACK;
        ItemStack defaults = Items.create(id, 1);
        if (defaults == null) return null;
        var item = ItemStackUtils.wrap(original.asOne()).customId(Key.of(id));
        var base = ItemStackUtils.wrap(defaults);
        var name = base.getComponentAsJson("minecraft:item_name"); if (name != null) item.setJsonComponent("minecraft:item_name", name);
        var model = base.getComponentAsJson("minecraft:item_model");
        if (state.type() != OilPotState.Type.FAT) {
            var profile = plugin.oils().get(state.type());
            var helper = profile == null ? null : Items.create(profile.heldModel(), 1);
            if (helper == null) return null;
            model = ItemStackUtils.wrap(helper).getComponentAsJson("minecraft:item_model");
        }
        if (model != null) item.setJsonComponent("minecraft:item_model", model);
        if (state.points() == 0) { item.removeComponent("minecraft:max_damage"); item.removeComponent("minecraft:damage"); }
        else { item.setJavaComponent("minecraft:max_damage", 256); item.setJavaComponent("minecraft:damage", 256 - state.points()); }
        ItemStack result = (ItemStack) item.platformItem();
        result.editMeta(meta -> {
            if (state.type() == OilPotState.Type.FAT) meta.getPersistentDataContainer().remove(TYPE);
            else meta.getPersistentDataContainer().set(TYPE, PersistentDataType.STRING, state.type().id);
            String label = state.points() == 0 ? "empty_tooltip" : state.type() == OilPotState.Type.FAT ? "fat" : state.type().id;
            if (state.type() != OilPotState.Type.FAT) meta.itemName(Component.translatable("item.kaleidoscope_grilling.oil_pot." + state.type().id));
            List<Component> lore = new ArrayList<>();
            if (meta.lore() != null) for (Component line : meta.lore()) {
                if (!(line instanceof net.kyori.adventure.text.TranslatableComponent translated)
                        || !(translated.key().startsWith("tooltip.kaleidoscope_grilling.oil_pot.") || translated.key().startsWith("hud.kaleidoscope_grilling.oil_pot."))) lore.add(line);
            }
            lore.add(Component.translatable("tooltip.kaleidoscope_grilling.oil_pot." + label, Component.text(state.points())).color(NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            if (state.type() != OilPotState.Type.FAT) lore.add(Component.translatable("tooltip.kaleidoscope_grilling.oil_pot." + label + ".heat").color(NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
        });
        return result;
    }
}
