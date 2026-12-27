package com.dirges.kaleidoscope.grilling.consumption;

import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import org.bukkit.entity.Player;
import org.bukkit.entity.LivingEntity;
import com.dirges.kaleidoscope.runtime.item.ConsumptionFunctions;
import com.dirges.kaleidoscope.runtime.item.NativeConsumptionBridge;
import org.bukkit.GameMode;
import org.bukkit.inventory.ItemStack;

/** Runs the actual native ingredient finish path, retaining containers and restoring food only. */
public final class IngredientConsumption {
    private final KaleidoscopeGrillingPlugin plugin;
    public IngredientConsumption(KaleidoscopeGrillingPlugin plugin) {
        this.plugin=plugin;
    }
    public void consume(LivingEntity player, ItemStack ingredient) {
        if (!org.bukkit.Bukkit.isOwnedByCurrentRegion(player)) throw new IllegalStateException("Ingredient consumption requires the entity region");
        ItemStack single = ingredient.asOne();
        BowlFoods.hydrate(single);
        ItemStack before = single.clone();
        var item = ItemStackUtils.wrap(single);
        var definition = item.getDefinition().orElse(null);
        Player foodOwner = player instanceof Player actor ? actor : null;
        int food = foodOwner == null ? 0 : foodOwner.getFoodLevel();
        float saturation = foodOwner == null ? 0 : foodOwner.getSaturation(), exhaustion = foodOwner == null ? 0 : foodOwner.getExhaustion();
        ItemStack remainder;
        try (var suppressed = NativeConsumptionBridge.nested(player)) {
            if (!ConsumptionFunctions.run(player, ingredient)) return;
            remainder = NativeGameplay.bridge().finishUsingItem(player, single);
            ConsumptionFunctions.nestedProfiles(player, ingredient);
        } catch (Exception error) { throw new IllegalStateException("Failed to consume stored secret-skewer ingredient " + Items.id(ingredient), error); }
        finally {
            if (foodOwner != null) {
                foodOwner.setFoodLevel(food);
                foodOwner.setSaturation(saturation);
                foodOwner.setExhaustion(exhaustion);
            }
        }
        if (foodOwner != null && foodOwner.getGameMode() == GameMode.CREATIVE) return;
        if (definition != null && definition.settings().consumeReplacement() != null) {
            if (definition.settings().consumeReplacement().asString().equals("minecraft:air")) return;
            remainder = Items.create(definition.settings().consumeReplacement().asString(), 1);
            if (remainder == null) throw new IllegalStateException("Unregistered CE ingredient consume replacement: " + definition.settings().consumeReplacement());
        }
        if (!remainder.isEmpty() && !remainder.isSimilar(before)) {
            if(foodOwner!=null){plugin.foodReturns().defer(foodOwner,remainder);return;}
            NativeGameplay.bridge().handleExtraItemsCreatedOnUse(player, remainder);
        }
    }
}
