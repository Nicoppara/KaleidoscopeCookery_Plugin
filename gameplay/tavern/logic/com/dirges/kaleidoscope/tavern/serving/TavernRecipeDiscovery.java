package com.dirges.kaleidoscope.tavern.serving;

import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerRecipeDiscoverEvent;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Restores the original inventory OR discovery gates; native advancement rewards update the book. */
public final class TavernRecipeDiscovery implements Listener {
    private static final String NS="kaleidoscope_tavern";
    private record Rule(NamespacedKey advancement,NamespacedKey recipe,String inventoryCriterion) {}
    private final ModulePlugin plugin;
    private final Map<NamespacedKey,Rule> byRecipe;
    private final Map<String,List<Rule>> byInput;

    public TavernRecipeDiscovery(ModulePlugin plugin){
        this.plugin=plugin;
        var source=Objects.requireNonNull(plugin.getResource("source-recipe-unlocks.json"),"Tavern recipe discovery contract");
        var config=YamlConfiguration.loadConfiguration(new InputStreamReader(source,StandardCharsets.UTF_8));
        var recipes=new HashMap<NamespacedKey,Rule>();var inputs=new HashMap<String,List<Rule>>();var ids=new HashSet<NamespacedKey>();
        for(var row:config.getMapList("rules")){
            var advancement=parse(row.get("advancement"));var recipe=parse(row.get("recipe"));
            var criterion=Objects.toString(row.get("criterion"),"");
            if(!NS.equals(advancement.getNamespace())||!advancement.getKey().startsWith("recipes/")||!NS.equals(recipe.getNamespace())||
                    !criterion.matches("has_[a-z0-9_]+")||"has_the_recipe".equals(criterion)||!ids.add(advancement)||
                    !(row.get("inputs") instanceof List<?> members)||members.isEmpty())throw new IllegalArgumentException("Malformed Tavern recipe discovery rule: "+recipe);
            var rule=new Rule(advancement,recipe,criterion);
            if(recipes.put(recipe,rule)!=null)throw new IllegalArgumentException("Duplicate Tavern recipe discovery rule: "+recipe);
            var unique=new HashSet<String>();
            for(var id:members){String key=parse(id).toString();if(!unique.add(key))throw new IllegalArgumentException("Duplicate Tavern discovery input: "+key);
                inputs.computeIfAbsent(key,k->new ArrayList<>()).add(rule);}
        }
        if(recipes.size()!=114)throw new IllegalStateException("Incomplete Tavern recipe discovery contract: "+recipes.size());
        inputs.replaceAll((id,list)->List.copyOf(list));byRecipe=Map.copyOf(recipes);byInput=Map.copyOf(inputs);
    }

    private static NamespacedKey parse(Object id){return Objects.requireNonNull(NamespacedKey.fromString(Objects.toString(id,"")),"Invalid recipe discovery resource key");}

    @EventHandler(priority=EventPriority.MONITOR)
    public void inventoryChanged(PlayerInventorySlotChangeEvent event){
        var player=event.getPlayer();var changed=event.getNewItemStack();
        if(!plugin.isEnabled()||!player.isValid()||!Bukkit.isOwnedByCurrentRegion(player)||changed.isEmpty())return;
        var rules=byInput.get(ItemStackUtils.wrap(changed).id().asString());if(rules==null)return;
        for(var rule:rules){
            if(Bukkit.getRecipe(rule.recipe)==null)continue;
            if(!plugin.context().advancements().completed(player,rule.advancement.toString()))plugin.context().advancements().awardCriterion(player,rule.advancement.toString(),rule.inventoryCriterion);
        }
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void recipeDiscovered(PlayerRecipeDiscoverEvent event){
        var rule=byRecipe.get(event.getRecipe());var player=event.getPlayer();
        if(rule==null||!plugin.isEnabled()||!player.isValid()||!Bukkit.isOwnedByCurrentRegion(player))return;
        if(plugin.context().advancements().completed(player,rule.advancement.toString()))return;
        // Bukkit fires before the book mutation. Observe the committed book on the owner's next tick.
        net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin,task->{
            if(!plugin.isEnabled()||!player.isValid()||!player.hasDiscoveredRecipe(rule.recipe)||Bukkit.getRecipe(rule.recipe)==null)return;
            if(!plugin.context().advancements().completed(player,rule.advancement.toString()))plugin.context().advancements().awardCriterion(player,rule.advancement.toString(),"has_the_recipe");
        },null);
    }
}
