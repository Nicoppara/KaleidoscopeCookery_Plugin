package com.dirges.kaleidoscope.grilling.pantry;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.recipe.predicate.DataComponentPredicate;
import net.momirealms.craftengine.core.item.recipe.predicate.DataComponentPredicates;
import net.momirealms.craftengine.core.item.recipe.transform.ItemTransformDataProcessors;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;
import java.util.List;

/** CE owns matching, input consumption and shift crafting; only bottle data is specialized here. */
public final class ClearSeasoningCrafting {
    private static final Key KEY=Key.of("kaleidoscope_grilling:clear_seasoning");
    private ClearSeasoningCrafting(){ }
    public static boolean active(KaleidoscopeGrillingPlugin plugin){return plugin.isEnabled()&&net.kaleidoscope.lib.api.runtime.ModulePlugin.find(plugin.getName())==plugin&&!CraftEngine.instance().isReloading();}
    public static void register(KaleidoscopeGrillingPlugin plugin){
        DataComponentPredicates.register(KEY,section->new DataComponentPredicate(){
            @Override public boolean test(Item item){try{return active(plugin)&&SeasoningData.clearable((ItemStack)item.platformItem());}catch(IllegalArgumentException invalid){return false;}}
            @Override public void apply(Item item){
                if(!item.id().asString().equals("kaleidoscope_grilling:empty_seasoning_bottle")||plugin.seasonings()==null)return;
                var base=plugin.seasonings().bases().stream().findFirst();if(base.isPresent()){ItemStack example=(ItemStack)item.platformItem();SeasoningData.ingredients(example,List.of(base.get()));SeasoningData.refresh(example,plugin);}
            }
        });
        ItemTransformDataProcessors.register(KEY,section->(base,result,output)->{
            if(!active(plugin)){output.count(0);return;}
            try{ItemStack cleared=SeasoningData.clear((ItemStack)base.platformItem(),plugin);if(cleared==null||!((ItemStack)output.platformItem()).setItemMeta(cleared.getItemMeta()))output.count(0);}
            catch(IllegalArgumentException invalid){output.count(0);}
        });
    }
}
