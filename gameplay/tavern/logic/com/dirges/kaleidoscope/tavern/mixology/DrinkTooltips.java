package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.runtime.effect.EffectTooltipText;
import com.google.gson.*;
import com.dirges.kaleidoscope.runtime.effect.EffectProfiles.Effect;
import com.dirges.kaleidoscope.tavern.drinking.TavernEffects;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.core.item.*;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.item.network.*;
import com.dirges.kaleidoscope.runtime.item.NetworkItemProcessor;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.event.*;
import org.bukkit.potion.PotionEffectType;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Read-only CE packet projection; CE backs up lore for the native client-to-server return path. */
public final class DrinkTooltips implements NetworkItemProcessor,Listener,AutoCloseable {
    private static final Key KEY=Key.of("kaleidoscope_tavern:drink_tooltips");
    private static final String SIGNATURE="kaleidoscope_tavern:signature_cocktail";
    private static final GsonComponentSerializer JSON=GsonComponentSerializer.gson();
    private record Definition(boolean bottled,List<List<Component>> lines,List<List<Effect>> effects){ }
    private final KaleidoscopeTavernPlugin plugin;
    private final AtomicBoolean reported=new AtomicBoolean();
    private volatile Map<String,Definition> definitions=Map.of();
    private AutoCloseable networkRegistration;
    private volatile boolean closed;
    public DrinkTooltips(KaleidoscopeTavernPlugin plugin){
        this.plugin=plugin;net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);
        networkRegistration=register(plugin,KEY,200);rebuild();
    }
    @EventHandler public void reloaded(CraftEngineReloadEvent event){rebuild();refresh(plugin);}
    public void refreshSettings() { rebuild(); refresh(plugin); }
    private void rebuild(){
        try{rebuildSnapshot();}catch(RuntimeException|LinkageError error){report(error);}
    }
    private void rebuildSnapshot(){
        if(closed)return;
        var ids=new LinkedHashSet<>(plugin.effectProfiles().items());ids.addAll(plugin.cocktailIngredients().items());ids.addAll(plugin.getConfig().getStringList("bottled-drinks"));ids.add(SIGNATURE);
        var configured=new HashSet<>(plugin.getConfig().getStringList("bottled-drinks"));var result=new HashMap<String,Definition>();
        for(String id:ids){
            var block=CraftEngineBlocks.byId(Key.of(id));var behavior=block==null?null:block.defaultState().behavior().getFirst(DrinkBehavior.class);
            boolean bottled=behavior==null?configured.contains(id):behavior.bottled;
            if(!bottled&&!plugin.effectProfiles().contains(id)&&!id.equals(SIGNATURE))continue;
            var ingredient=plugin.cocktailIngredients().get(id);int color=ingredient==null?-1:ingredient.color();
            var lines=new ArrayList<List<Component>>();var effects=new ArrayList<List<Effect>>();
            for(int quality=0;quality<=6;quality++){
                List<Effect> profile=bottled&&quality==0?List.of():plugin.effectProfiles().effects(id,bottled?quality:1);
                effects.add(profile);var text=new ArrayList<Component>();
                if(bottled&&color>=0)text.add(DrinkTooltipText.color(color));if(bottled&&quality>0)text.add(DrinkData.qualityLine(quality));
                var effectLines=describe(profile);if(!effectLines.isEmpty()){if(bottled)text.add(Component.text(" "));text.addAll(effectLines);}lines.add(List.copyOf(text));
            }
            result.put(id,new Definition(bottled,List.copyOf(lines),List.copyOf(effects)));
        }
        if(!closed)definitions=Map.copyOf(result);
    }
    private List<Component> describe(List<Effect> effects){
        var details=new ArrayList<EffectTooltipText.Effect>();
        for(var effect:effects)if(effect.probability()>=1){
            var type=effect.id().startsWith("minecraft:")?PotionEffectType.getByKey(org.bukkit.NamespacedKey.fromString(effect.id())):null;
            var bonuses=new ArrayList<EffectTooltipText.Bonus>();
            if(type!=null)type.getEffectAttributes().forEach((attribute,modifier)->bonuses.add(new EffectTooltipText.Bonus(((net.kyori.adventure.translation.Translatable)attribute).translationKey(),type.getAttributeModifierAmount(attribute,effect.amplifier()),modifier.getOperation().ordinal())));
            else switch(effect.id()){
                case "kaleidoscope_tavern:high_heels"->bonuses.add(new EffectTooltipText.Bonus("attribute.name.step_height",TavernEffects.HIGH_HEELS_HEIGHT*(effect.amplifier()+1),0));
                case "kaleidoscope_tavern:long_reach"->{double amount=plugin.extraReach(effect.amplifier()+1);bonuses.add(new EffectTooltipText.Bonus("attribute.name.block_interaction_range",amount,0));bonuses.add(new EffectTooltipText.Bonus("attribute.name.entity_interaction_range",amount,0));}
            }
            details.add(new EffectTooltipText.Effect(effect.id(),effect.ticks(),effect.amplifier(),type!=null&&type.getCategory().name().equals("HARMFUL"),List.copyOf(bonuses)));
        }
        return DrinkTooltipText.effects(details);
    }
    @Override public boolean shouldSkip(ItemPacketSource source){return source.canSkipLore;}
    @Override public void apply(ItemBuildContext context){if(context instanceof NetworkItemBuildContext network)applyNetworkItem(network,null);}
    @Override public boolean applyNetworkItem(NetworkItemBuildContext context,NetworkItemData networkData){
        if(closed||shouldSkip((networkData==null?ItemPacketSource.GENERIC:networkData.source())))return false;
        var snapshot=definitions;var item=context.item();String id=item.id().asString();var definition=snapshot.get(id);if(definition==null)return false;
        try{
            Integer stored=(Integer)item.getTagAsJava("PublicBukkitValues","kaleidoscope_tavern:brew_level");int quality=definition.bottled ? (stored == null ? DrinkData.qualityOrDefault((org.bukkit.inventory.ItemStack)item.platformItem(), id) : Math.clamp(stored,0,6)) : 0;
            List<Component> generated=definition.lines.get(quality);
            if(id.equals(SIGNATURE)){
                String raw=(String)item.getTagAsJava("PublicBukkitValues","kaleidoscope_tavern:cocktail_effects");
                var effects=raw==null?List.<Effect>of():CocktailData.decode(raw);
                generated=describe(effects);
            }
            if(generated.isEmpty()&&quality==0)return false;
            var previous=item.loreJson().orElseGet(JsonArray::new);if(previous.size()>256)return false;
            var current=new ArrayList<Component>();for(var line:previous)current.add(JSON.deserializeFromTree(line));
            var lines=DrinkTooltipText.merge(current,generated,quality);if(lines.equals(current)||lines.size()>256)return false;
            var json=new JsonArray();for(var line:lines)json.add(JSON.serializeToTree(line));
            if(closed)return false;if(networkData!=null)networkData.saveComponent(DataComponentKeys.LORE);
            context.setItem(item.copy().loreJson(json));return true;
        }catch(RuntimeException|LinkageError error){report(error);return false;}
    }
    private void report(Throwable error){if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.WARNING,"Cannot project a drink tooltip; original item/previous definitions retained",error);}
    private void refresh(org.bukkit.plugin.Plugin owner){
        if(owner==null||!owner.isEnabled())return;
        for(var player:Bukkit.getOnlinePlayers())try{net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(owner,task->{if(owner.isEnabled()&&Bukkit.getPlayer(player.getUniqueId())==player)player.updateInventory();},null);}catch(org.bukkit.plugin.IllegalPluginAccessException ignored){ }
    }
    @Override public void close(){
        closed=true;definitions=Map.of();
        try{closeNetwork();refresh(net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine"));}catch(RuntimeException|LinkageError error){report(error);}
    }
    private void closeNetwork(){try{if(networkRegistration!=null)networkRegistration.close();}catch(Exception failure){throw new IllegalStateException("Cannot remove network projection",failure);}finally{networkRegistration=null;}}

}
