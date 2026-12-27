package com.dirges.kaleidoscope.tavern.serving;

import com.dirges.kaleidoscope.tavern.mixology.CocktailData;
import com.dirges.kaleidoscope.tavern.mixology.DrinkData;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.effect.EffectProfiles.Effect;
import com.dirges.kaleidoscope.runtime.item.NativeConsumptionBridge;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import java.util.List;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.GameMode;
import org.bukkit.inventory.ItemStack;
import com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes;
import com.dirges.kaleidoscope.runtime.item.component.ItemUseAnimation;

public final class TavernListener implements Listener {
    private final KaleidoscopeTavernPlugin plugin;

    public TavernListener(KaleidoscopeTavernPlugin plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beforeConsume(PlayerItemConsumeEvent event) {
        if (!NativeConsumptionBridge.canConsume(event.getPlayer(), event.getItem())) event.setCancelled(true);
    }

    private List<Effect> effects(String id, ItemStack item) {
        if (!plugin.feature("food-effects")) return List.of();
        boolean signature = CocktailData.signature(id);
        if (!signature && !plugin.effectProfiles().contains(id)) return List.of();
        int quality = DrinkData.bottled(plugin, id) ? DrinkData.qualityOrDefault(item, id) : 1;
        if (quality < 1) return List.of();
        return signature ? CocktailData.effects(plugin, item) : plugin.effectProfiles().effects(id, quality);
    }

    private boolean permitted(LivingEntity actor, List<Effect> effects) {
        return effects.isEmpty() || TavernProtection.permitted(effects, action ->
                (action == Action.CHARGE_BREAK && !plugin.feature("ardent-heat-block-breaking"))
                || TavernProtection.allowed(actor, action, actor.getLocation()));
    }

    public boolean canConsume(LivingEntity actor, ItemStack item) {
        return permitted(actor, effects(Items.id(item), item));
    }

    public void consume(LivingEntity player, ItemStack item) {
        String id = Items.id(item);
        var effects = effects(id, item);
        if (!permitted(player, effects)) return;
        if(player instanceof Player actor&&actor.getGameMode()==GameMode.CREATIVE&&(id.startsWith(plugin.namespace()+":")||DrinkData.isDrink(id))){
            var consumable=com.dirges.kaleidoscope.runtime.item.component.Components.get(item,DataComponentTypes.CONSUMABLE);var remainder=com.dirges.kaleidoscope.runtime.item.component.Components.get(item,DataComponentTypes.USE_REMAINDER);
            // The source's IHasContainer returns a container in creative; vanilla USE_REMAINDER does not.
            if(consumable!=null&&consumable.animation()==ItemUseAnimation.DRINK&&remainder!=null)plugin.foodReturns().defer(actor,remainder.transformInto());
        }
        if (!effects.isEmpty()) plugin.effectProfiles().applyEffects(player, effects, plugin.effects());
    }
}
