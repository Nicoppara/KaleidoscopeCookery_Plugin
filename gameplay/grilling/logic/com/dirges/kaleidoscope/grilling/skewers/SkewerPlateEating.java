package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.item.*;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import java.util.ArrayList;

/** Skips the plate's generic food body; the selected real skewer supplies nutrition exactly once. */
public final class SkewerPlateEating {
    private final KaleidoscopeGrillingPlugin plugin;
    private final HotFoodConsumption hot;
    public SkewerPlateEating(KaleidoscopeGrillingPlugin plugin, HotFoodConsumption hot) {
        this.plugin = plugin; this.hot = hot;
    }
    public Object finish(LivingEntity actor, Object nativePlate) {
        ItemStack original = ItemStackUtils.asCraftMirror(nativePlate);
        if (!SkewerPlateData.plate(original)) return null;
        if (!org.bukkit.Bukkit.isOwnedByCurrentRegion(actor)) return nativePlate;
        java.util.List<ItemStack> values;
        try { plugin.skewerVisuals().refresh(original);values = SkewerPlateData.read(original, plugin); }
        catch (IllegalArgumentException invalid) {
            
            return nativePlate;
        }
        var contents = new ArrayList<>(values); int selected = SkewerPlateData.highest(contents);
        if (selected < 0) return nativePlate;
        if(com.dirges.kaleidoscope.runtime.item.component.Components.get(contents.get(selected),com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes.CONSUMABLE)==null)return nativePlate;
        if (Items.id(contents.get(selected)).equals("kaleidoscope_grilling:ordinary_skewer") && !plugin.effects().cursedSkewerSupported()) {
            
            return nativePlate;
        }
        ItemStack eaten = contents.remove(selected), snapshot = eaten.asOne();
        // Build remaining metadata before any food/effect mutation, so unavailable data cannot lose contents.
        ItemStack remaining = contents.isEmpty() ? null : SkewerPlateData.write(original, contents, plugin);
        ItemStack remainder = hot.finishNested(actor, snapshot, () -> {
            try (var suppressed = NativeConsumptionBridge.nested(actor)) {
                if (!ConsumptionFunctions.run(actor, snapshot)) return null;
                ItemStack result = NativeGameplay.bridge().finishUsingItem(actor, eaten);
                ConsumptionFunctions.nestedProfiles(actor, snapshot); return result;
            } catch (Exception error) { throw new IllegalStateException("Failed to consume plated skewer", error); }
        });
        if (remainder == null) return nativePlate; // A cancelled child consume must retain its place and skip heat bonuses.
        if (remaining != null) original.setItemMeta(remaining.getItemMeta());
        if (actor instanceof Player player && !remainder.isEmpty() && !remainder.isSimilar(snapshot)) plugin.foodReturns().defer(player, remainder);
        if (remaining == null) return Item.empty().minecraftItem();
        return nativePlate;
    }
}
