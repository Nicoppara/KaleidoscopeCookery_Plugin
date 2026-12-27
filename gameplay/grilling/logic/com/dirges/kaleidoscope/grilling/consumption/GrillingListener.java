package com.dirges.kaleidoscope.grilling.consumption;

import com.dirges.kaleidoscope.grilling.skewers.HotFoodData;
import com.dirges.kaleidoscope.grilling.skewers.SkewerData;
import com.dirges.kaleidoscope.grilling.skewers.SkewerPlateData;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.PreparedPlayerOutput;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.grilling.skewers.SkewerFoodComponents;
import org.bukkit.entity.Player;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import java.util.*;

public final class GrillingListener implements Listener {
    private final KaleidoscopeGrillingPlugin plugin;
    private final IngredientConsumption ingredientConsumption;
    private final Set<UUID> settling = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public GrillingListener(KaleidoscopeGrillingPlugin plugin) { this.plugin = plugin; ingredientConsumption=new IngredientConsumption(plugin); }

    // Shiroha emits no air-use event for an empty main hand. Handle the resulting
    // offhand event, but don't dismantle a second skewer on a main-hand click's fallback packet.
    static boolean mayHandleSneakDisassembly(EquipmentSlot hand, boolean block, boolean mainEmpty, boolean mainOwnsBlock) {
        if (block) return hand == (mainOwnsBlock ? EquipmentSlot.OFF_HAND : EquipmentSlot.HAND);
        return hand == EquipmentSlot.HAND || hand == EquipmentSlot.OFF_HAND && mainEmpty;
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void thread(PlayerInteractEvent event) {
        boolean block = event.getAction() == org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK;
        if (event.getHand() == null || event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_AIR && !block
                || event.useItemInHand() == Event.Result.DENY) return;
        Player player = event.getPlayer();
        if(!plugin.isEnabled()||!org.bukkit.Bukkit.isOwnedByCurrentRegion(player)||player.getGameMode()==org.bukkit.GameMode.SPECTATOR)return;
        boolean sneaking = player.isSneaking();
        if (!sneaking && (block || event.getHand() != EquipmentSlot.HAND)) return;
        var inventory = player.getInventory();
        ItemStack other = inventory.getItemInOffHand();
        if (other.isEmpty()) return;
        String offId = Items.id(other);
        boolean unfinished = offId.equals("kaleidoscope_grilling:unfinished_skewer");
        boolean rawSecret = SkewerData.secretId(offId) && !SkewerData.cooked(other);
        if (!(unfinished || rawSecret || (sneaking ? plugin.skewers().raw(other) : offId.equals("minecraft:stick")))) return;
        long activation=plugin.activation(),generation=plugin.contentGeneration();
        ItemStack ingredient = inventory.getItemInMainHand();
        ItemStack offhand = other.clone();
        if (sneaking) {
            boolean mainOwnsBlock = block && (SkewerPlateData.plate(ingredient) || SkewerPlateData.skewer(ingredient, plugin));
            if (!mayHandleSneakDisassembly(event.getHand(), block, ingredient.isEmpty(), mainOwnsBlock)) return;
            if (block) {
                String main = Items.id(ingredient);
                if (event.useInteractedBlock() == Event.Result.DENY || main.equals("kaleidoscope_grilling:skewer_recipe_book")
                        || main.equals("kaleidoscopecookery:recipe_item_no_recipe") || main.equals("kaleidoscopecookery:recipe_item_has_recipe")) return;
            }
            event.setCancelled(true);
            List<ItemStack> stored;
            try { stored=SkewerData.raw(offhand); }
            catch(IllegalArgumentException invalid){return;}
            if (!stored.isEmpty()) {
                var rewards=new ArrayList<>(stored);rewards.add(new ItemStack(org.bukkit.Material.STICK));
                if(PreparedPlayerOutput.replaceHand(player,EquipmentSlot.OFF_HAND,offhand,offhand.asQuantity(offhand.getAmount()-1),rewards,plugin,
                        ()->sameContent(activation,generation)&&player.isSneaking(),()->sameContent(activation,generation)&&player.isSneaking()))
                    player.getWorld().playSound(player.getLocation(), "kaleidoscope_grilling:skewer_disassemble",org.bukkit.SoundCategory.PLAYERS, .8f, 1);
            }
            return;
        }
        if (ingredient.isEmpty()) return;
        // Snapshot before invoking ingredient extensions or committing hand changes.
        ingredient = ingredient.clone();
        if (!plugin.skewers().canSkewer(ingredient, player)) return;
        List<ItemStack> ingredients;
        try { ingredients=new ArrayList<>(SkewerData.raw(offhand)); }
        catch(IllegalArgumentException invalid){event.setCancelled(true);return;}
        if (ingredients.size() >= 3) return;
        ingredients.add(ingredient.asOne());
        var recipe = plugin.skewers().match(ingredients);
        ItemStack result = Items.create(recipe == null ? "kaleidoscope_grilling:" + (ingredients.size() == 3 ? "raw_secret_skewer" : "unfinished_skewer") : recipe.result(), 1);
        if (result == null) return;
        try { if (recipe == null || recipe.threadingResult().isEmpty()) {SkewerData.threadingVariants(offhand,result,ingredients.size());SkewerData.write(result, ingredients, ingredients.size() == 3 && recipe == null ? player : null,plugin);} }
        catch(IllegalArgumentException invalid){event.setCancelled(true);return;}
        int kept = offhand.getAmount() - (offId.equals("minecraft:stick") && player.getGameMode() == org.bukkit.GameMode.CREATIVE ? 0 : 1);
        var rewards=kept>0?List.of(offhand.asQuantity(kept)):List.<ItemStack>of();
        var nextMain=player.getGameMode()==org.bukkit.GameMode.CREATIVE?ingredient:ingredient.asQuantity(ingredient.getAmount()-1);
        event.setCancelled(true);
        if(!PreparedPlayerOutput.replaceHands(player,ingredient,offhand,nextMain,result,rewards,plugin,
                ()->sameContent(activation,generation)&&!player.isSneaking(),()->sameContent(activation,generation)&&!player.isSneaking()))return;
        if(recipe!=null||ingredients.size()>=3)plugin.advancements().award(player,"looking_the_part");
        player.getWorld().playSound(player.getLocation(),"kaleidoscope_grilling:action_success",org.bukkit.SoundCategory.PLAYERS,.7f,1);
        event.setCancelled(true);
    }

    private boolean sameContent(long activation,long generation){return plugin.isEnabled()&&plugin.activation()==activation&&plugin.contentGeneration()==generation&&!net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading();}

    public void settle(Player player){settle((LivingEntity)player);}
    public void settle(LivingEntity player) {
        UUID id = player.getUniqueId();
        if (!player.hasActiveItem() || !settling.add(id)) return;
        try { player.completeUsingActiveItem(); }
        finally { settling.remove(id); }
    }

    public void foodEffects(LivingEntity actor, ItemStack food) {
        String id = Items.id(food);
        plugin.effectProfiles().applyEffects(actor,effects(net.momirealms.craftengine.bukkit.util.ItemStackUtils.wrap(food),plugin),plugin.effects());
        if (SkewerData.secret(food)) for (ItemStack ingredient : SkewerData.effective(food))
            if (SkewerFoodComponents.edible(ingredient)) ingredientConsumption.consume(actor, ingredient);
        if (id.equals("kaleidoscope_grilling:ordinary_skewer")) plugin.effects().cursedSkewer(actor);
        if (id.equals("kaleidoscope_grilling:grilled_golden_skewer")) plugin.effects().goldenSkewer(actor);
    }

    static List<com.dirges.kaleidoscope.runtime.effect.EffectProfiles.Effect> effects(net.momirealms.craftengine.core.item.Item item,KaleidoscopeGrillingPlugin plugin){
        String id=item.id().asString();
        return plugin.effectProfiles().effects(id,1);
    }

    public static boolean isHot(ItemStack food, LivingEntity actor) {
        return HotFoodData.hot(food, actor.getWorld());
    }

    public static void setHeat(ItemStack item, long expiry) {
        HotFoodData.heat(item, expiry);
    }

}
