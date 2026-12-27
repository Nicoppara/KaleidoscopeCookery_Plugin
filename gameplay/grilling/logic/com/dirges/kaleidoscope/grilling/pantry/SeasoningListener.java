package com.dirges.kaleidoscope.grilling.pantry;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.api.*;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.ItemBuildContext;
import net.momirealms.craftengine.core.item.recipe.CustomCraftingTableRecipe;
import net.momirealms.craftengine.core.item.recipe.CustomShapelessTransformRecipe;
import net.momirealms.craftengine.core.item.recipe.input.CraftingInput;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.event.player.*;
import java.util.*;

public final class SeasoningListener implements Listener {
    private final KaleidoscopeGrillingPlugin plugin;
    public SeasoningListener(KaleidoscopeGrillingPlugin plugin) { this.plugin = plugin; }
    public void hydrate(Player player) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack != null && SeasoningData.bottle(stack)) { SeasoningData.refresh(stack, plugin); inventory.setItem(slot, stack); }
        }
    }
    @EventHandler public void reload(CraftEngineReloadEvent event) { for (var player : Bukkit.getOnlinePlayers()) net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin, task -> hydrate(player), null); }
    @EventHandler public void join(PlayerJoinEvent event) { net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(event.getPlayer()).run(plugin, task -> hydrate(event.getPlayer()), null); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void finish(PlayerItemConsumeEvent event) {
        var item = event.getItem();
        try {
            if (SeasoningData.hasData(item)) SeasoningData.ingredients(item);
            if (!Items.id(item).equals("kaleidoscope_grilling:pending_seasoning")) return;
            if(item.getAmount()!=1){event.setCancelled(true);return;}
            if(Items.create("kaleidoscope_grilling:special_seasoning",1)==null)event.setCancelled(true);
        } catch (IllegalArgumentException invalid) { event.setCancelled(true); event.getPlayer().sendMessage("调料数据无效，已保留原物品"); }
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void clearRecipe(PrepareItemCraftEvent event) {
        if(!(event.getRecipe() instanceof Keyed recipe)||source(recipe.getKey().toString())==null)return;
        ItemStack current=event.getInventory().getResult();if(current==null||current.isEmpty())return;
        var configured=CraftEngine.instance().recipeManager().recipeById(Key.of(recipe.getKey().toString())).orElse(null);
        if(configured instanceof CustomShapelessTransformRecipe)return;
        event.getInventory().setResult(clearResult(recipe.getKey().toString(),event.getInventory().getMatrix(),event.getView().getPlayer() instanceof Player player?player:null));
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void craftClear(CraftItemEvent event){
        if(!(event.getRecipe() instanceof Keyed recipe)||source(recipe.getKey().toString())==null)return;
        if(!(event.getWhoClicked() instanceof Player player)||!Bukkit.isOwnedByCurrentRegion(player)){event.setCancelled(true);return;}
        ItemStack current=event.getCurrentItem();if(current==null||current.isEmpty()){event.setCancelled(true);return;}
        ItemStack expected=clearResult(recipe.getKey().toString(),event.getInventory().getMatrix(),player);
        if(expected==null){event.setCancelled(true);event.getInventory().setResult(null);}
        else if(!expected.equals(event.getCurrentItem()))event.setCurrentItem(expected);
    }
    private static String source(String key){return switch(key){case "kaleidoscope_grilling:clear_seasoning_empty"->"kaleidoscope_grilling:empty_seasoning_bottle";case "kaleidoscope_grilling:clear_seasoning_pending"->"kaleidoscope_grilling:pending_seasoning";case "kaleidoscope_grilling:clear_seasoning_special"->"kaleidoscope_grilling:special_seasoning";default->null;};}
    public ItemStack clearResult(String key,ItemStack[] matrix){
        return clearResult(key,matrix,null);
    }
    private ItemStack clearResult(String key,ItemStack[] matrix,Player player){
        if(!com.dirges.kaleidoscope.grilling.pantry.ClearSeasoningCrafting.active(plugin))return null;String source=source(key);if(source==null)return null;
        var inputs=Arrays.stream(matrix).filter(item->item!=null&&!item.isEmpty()).toList();if(inputs.size()!=1||!Items.id(inputs.getFirst()).equals(source))return null;
        var configured=CraftEngine.instance().recipeManager().recipeById(Key.of(key)).orElse(null);if(!(configured instanceof CustomCraftingTableRecipe recipe))return null;
        int width=matrix.length==4?2:matrix.length==9?3:0;if(width==0)return null;
        try{
            var input=CraftingInput.of(width,width,Arrays.stream(matrix).map(ItemStackUtils::getUniqueIdItem).toList());var context=ItemBuildContext.of(player==null?null:BukkitAdaptor.adapt(player));
            if(!recipe.canUse(context)||!recipe.matches(input)||!SeasoningData.clearable(inputs.getFirst()))return null;
            var result=recipe.assemble(input,context);return result==null||result.isEmpty()?null:(ItemStack)result.platformItem();
        }catch(IllegalArgumentException invalid){return null;}
    }
}
