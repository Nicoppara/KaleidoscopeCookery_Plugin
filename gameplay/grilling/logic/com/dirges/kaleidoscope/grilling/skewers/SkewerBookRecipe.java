package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.recipe.predicate.*;
import net.momirealms.craftengine.core.item.recipe.remainder.CraftRemainders;
import net.momirealms.craftengine.core.item.recipe.remainder.CraftRemainder;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.item.recipe.transform.ItemTransformDataProcessors;
import net.momirealms.craftengine.core.util.Key;

/** CE owns crafting, shift-click and cancellation; the source skewer is an unchanged craft remainder. */
public final class SkewerBookRecipe {
    private SkewerBookRecipe() { }
    public static void register(KaleidoscopeGrillingPlugin plugin) {
        DataComponentPredicates.register(Key.of("kaleidoscope_grilling:recordable_skewer"), section -> predicate(plugin, false));
        DataComponentPredicates.register(Key.of("kaleidoscope_grilling:blank_recipe"), section -> predicate(plugin, true));
        ItemTransformDataProcessors.register(Key.of("kaleidoscope_grilling:record_skewer"), section -> (source, base, output) -> {
            if (!plugin.isEnabled()) { output.count(0); return; }
            try { SkewerBookData.record(ItemStackUtils.getBukkitStack(output), ItemStackUtils.getBukkitStack(source), plugin); }
            catch (IllegalArgumentException invalid) { output.count(0); }
        });
        CraftRemainders.register(Key.of("kaleidoscope_grilling:recorded_skewer"), section -> (recipe, item) ->
                recipe.asString().equals(SkewerBookData.RECIPE) ? item.copyWithCount(1) : null);
    }
    public static void taggedRemainders() {
        var manager=CraftEngine.instance().itemManager();
        for(var id:manager.itemIdsByTag(SkewerCompatApi.RAW_SKEWERS)){
            var definition=manager.getItemDefinition(id.key()).orElse(null);if(definition==null)continue;
            var settings=definition.settings();var previous=settings.craftRemainder();
            if(!(previous instanceof RecordedRemainder))settings.craftRemainder(new RecordedRemainder(previous));
        }
    }
    public static Object nativeRemainder(KaleidoscopeGrillingPlugin plugin,Object nativeStack){
        if(!plugin.isEnabled()||net.kaleidoscope.lib.api.runtime.ModulePlugin.find(plugin.getName())!=plugin||CraftEngine.instance().isReloading())return null;
        Item item=CraftEngine.instance().itemManager().wrap(nativeStack);
        if(item.isEmpty()||item.getDefinition().orElse(null)!=null||!item.hasPluginTag(SkewerCompatApi.RAW_SKEWERS))return null;
        try{return SkewerBookData.recordable(ItemStackUtils.getBukkitStack(item),plugin)?item.copyWithCount(1).minecraftItem():null;}
        catch(IllegalArgumentException invalid){return null;}
    }
    private record RecordedRemainder(CraftRemainder fallback) implements CraftRemainder {
        @Override public Item remainder(Key recipe,Item item){return recipe.asString().equals(SkewerBookData.RECIPE)?item.copyWithCount(1):fallback==null?null:fallback.remainder(recipe,item);}
    }
    private static DataComponentPredicate predicate(KaleidoscopeGrillingPlugin plugin, boolean blank) {
        return new DataComponentPredicate() {
            @Override public void apply(Item item) { }
            @Override public boolean test(Item item) {
                if (!plugin.isEnabled()) return false;
                try { var stack = ItemStackUtils.getBukkitStack(item); return blank ? SkewerBookData.blank(stack) : SkewerBookData.recordable(stack, plugin); }
                catch (IllegalArgumentException invalid) { return false; }
            }
        };
    }
}
