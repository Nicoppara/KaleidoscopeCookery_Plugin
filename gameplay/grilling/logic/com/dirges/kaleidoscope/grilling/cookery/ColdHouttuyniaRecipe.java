package com.dirges.kaleidoscope.grilling.cookery;

import com.dirges.kaleidoscope.grilling.pantry.OilPotState;
import com.dirges.kaleidoscope.grilling.pantry.OilPotData;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.recipe.predicate.*;
import net.momirealms.craftengine.core.item.recipe.remainder.CraftRemainder;
import net.momirealms.craftengine.core.item.recipe.transform.ItemTransformDataProcessors;
import net.momirealms.craftengine.core.item.setting.ItemSettings;
import net.momirealms.craftengine.core.util.Key;
import java.util.*;
import org.bukkit.event.*;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;

/** CE owns the source four-slot crafting transaction; only this recipe spends two oil points. */
public final class ColdHouttuyniaRecipe implements AutoCloseable, Listener {
    public static final Key ID = Key.of("kaleidoscope_grilling:cold_houttuynia");
    private static final Key KITCHEN_FULL = Key.of(OilPotData.FILLED), KITCHEN_EMPTY = Key.of(OilPotData.EMPTY),
            FALLBACK_FULL = Key.of(OilPotData.FALLBACK), FALLBACK_EMPTY = Key.of(OilPotData.FALLBACK_EMPTY);
    private record Binding(ItemSettings settings, CraftRemainder previous, CraftRemainder installed) { }
    private final List<Binding> bindings = new ArrayList<>();
    private final KaleidoscopeGrillingPlugin plugin;
    public ColdHouttuyniaRecipe(KaleidoscopeGrillingPlugin plugin) {
        this.plugin = plugin;
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);
        DataComponentPredicates.register(Key.of("kaleidoscope_grilling:cold_houttuynia_oil"), section -> new DataComponentPredicate() {
            @Override public void apply(Item item) { }
            @Override public boolean test(Item item) { return valid(item); }
        });
        ItemTransformDataProcessors.register(Key.of("kaleidoscope_grilling:cold_houttuynia"), section -> {
            installRemainders();
            return (source, base, output) -> { if (!valid(source)) output.count(0); };
        });
    }
    private boolean valid(Item item) {
        if (!plugin.isEnabled() || net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading()) return false;
        try {
            var state = OilPotData.read(ItemStackUtils.getBukkitStack(item));
            if (!accepts(state.type(), state.points()) || plugin.oils() == null) return false;
            var profile = plugin.oils().get(OilPotState.Type.PREMIUM_CHILI);
            var manager = net.momirealms.craftengine.core.plugin.CraftEngine.instance().itemManager();
            return profile != null && manager.getBuildableItem(Key.of(profile.heldModel())).isPresent()
                    && (manager.getBuildableItem(KITCHEN_FULL).isPresent() && manager.getBuildableItem(KITCHEN_EMPTY).isPresent()
                    || manager.getBuildableItem(FALLBACK_FULL).isPresent() && manager.getBuildableItem(FALLBACK_EMPTY).isPresent());
        } catch (IllegalArgumentException invalid) { return false; }
    }
    static boolean accepts(OilPotState.Type type, int points) { return type == OilPotState.Type.PREMIUM_CHILI && points >= 2; }
    @EventHandler(priority = EventPriority.MONITOR)
    public void itemsReloaded(CraftEngineReloadEvent event) { installRemainders(); }
    private synchronized void installRemainders() {
        close();
        for (String id : List.of(OilPotData.FILLED, OilPotData.FALLBACK)) {
            Item item = Item.byId(Key.of(id)); if (item == null || item.getDefinition().orElse(null) == null) continue;
            ItemSettings settings = item.getDefinition().orElse(null).settings(); CraftRemainder previous = settings.craftRemainder();
            CraftRemainder replacement = (recipe, source) -> {
                if (!recipe.equals(ID)) return previous == null ? null : previous.remainder(recipe, source);
                if (!valid(source)) return source.copyWithCount(1);
                var original = ItemStackUtils.getBukkitStack(source).asOne();
                var state = OilPotData.read(original); state.consume(2);
                var result = OilPotData.write(original, state, plugin);
                if (result == null) throw new IllegalStateException("Cannot build the cold-houttuynia oil-pot remainder");
                return ItemStackUtils.wrap(result);
            };
            settings.craftRemainder(replacement); bindings.add(new Binding(settings, previous, replacement));
        }
    }
    @Override public synchronized void close() {
        for (Binding binding : bindings) if (binding.settings.craftRemainder() == binding.installed) binding.settings.craftRemainder(binding.previous);
        bindings.clear();
    }
}
