package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.runtime.plugin.RetainingSectionParser;
import com.google.gson.*;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.core.item.*;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.item.network.*;
import com.dirges.kaleidoscope.runtime.item.NetworkItemProcessor;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.event.*;
import org.bukkit.inventory.ItemStack;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Read-only packet lore; original nested recipe stacks and server components stay untouched. */
public final class SkewerBookTooltips extends RetainingSectionParser implements NetworkItemProcessor,Listener,AutoCloseable {
    private static final Key KEY=Key.of("kaleidoscope_grilling:recipe_tooltips");
    private static final net.kyori.adventure.key.Key FONT=net.kyori.adventure.key.Key.key("kaleidoscope_grilling:recipe_tooltip");
    private static final net.kyori.adventure.key.Key OUTPUT_FONT=net.kyori.adventure.key.Key.key("kaleidoscope_grilling:recipe_tooltip_output");
    private static final GsonComponentSerializer JSON=GsonComponentSerializer.gson();
    private record Recipe(List<Component> inputs){ }
    private record View(Map<String,Component> icons,Map<String,Recipe> recipes){ }
    private final KaleidoscopeGrillingPlugin plugin;
    private final LoadingStage stage=new LoadingStage("grilling recipe tooltip icons");
    private final AtomicBoolean reported=new AtomicBoolean();
    private volatile View view=new View(Map.of(),Map.of());
    private volatile Map<String,Component> configuredIcons=Map.of();
    private volatile io.papermc.paper.threadedregions.scheduler.ScheduledTask rebuildTask;
    private Map<String,Component> pending;
    private boolean failed;
    private AutoCloseable networkRegistration;
    private volatile boolean closed;
    public SkewerBookTooltips(KaleidoscopeGrillingPlugin plugin){
        NativeRecipeMenu.verify();
        this.plugin=plugin;CraftEngine.instance().packManager().registerConfigSectionParser(this);
        try{networkRegistration=register(plugin,KEY,200);net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);}
        catch(RuntimeException|Error failure){
            try{closeNetwork();}catch(RuntimeException|Error cleanup){failure.addSuppressed(cleanup);}
            try{CraftEngine.instance().packManager().unregisterConfigSectionParser(this);}catch(RuntimeException|Error cleanup){failure.addSuppressed(cleanup);}
            HandlerList.unregisterAll(this);throw failure;
        }
    }
    @Override public Key type(){return KEY;}
    @Override public String[] sectionId(){return new String[]{KEY.asString()};}
    @Override public LoadingStage loadingStage(){return stage;}
    @Override public List<LoadingStage> dependencies(){return List.of(plugin.skewers().loadingStage(),plugin.skewerEating().loadingStage());}
    @Override public int count(){return pending==null?0:pending.size();}
    @Override public void preProcess(){pending=null;failed=false;clearIdToPath();}
    @Override public void setErrorHandler(java.util.function.Consumer<ResourceException> handler){super.setErrorHandler(error->{failed=true;handler.accept(error);});}
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection data){
        if(!id.equals(KEY)||pending!=null)throw new IllegalArgumentException("Expected one recipe tooltip atlas");
        var next=new HashMap<String,Component>();var icons=data.getNonNullSection("icons");
        for(String item:icons.keySet()){
            Key.of(item);String glyph=icons.getNonNullString(item);int[] codes=glyph.codePoints().toArray();
            if(codes.length!=2||codes[0]<0xf0000||codes[0]>0xffffd||codes[1]<0xf000||codes[1]>0xf200)throw new IllegalArgumentException("Invalid recipe tooltip glyph: "+item);
            next.put(item,com.dirges.kaleidoscope.runtime.util.TextPresentation.noShadow(Component.text(glyph+SkewerEatingHud.space(12)).font(FONT).color(NamedTextColor.WHITE)));
        }
        pending=Map.copyOf(next);
    }
    @Override public void postProcess(){
        if(!failed&&pending!=null)configuredIcons=pending;
    }
    private void rebuild(){
        if(closed)return;var icons=configuredIcons;var recipes=new HashMap<String,Recipe>();
        for(var recipe:plugin.skewers().recipes()){
            var ingredients=plugin.skewers().display(recipe.raw());if(ingredients.isEmpty())continue;
            var definition=new Recipe(ingredients.stream().map(item->icon(icons,item)).toList());
            recipes.put(recipe.raw(),definition);if(!recipe.cooked().isEmpty())recipes.put(recipe.cooked(),definition);
        }
        if(!closed)view=new View(icons,Map.copyOf(recipes));
    }
    private static Component icon(Map<String,Component> icons,ItemStack item){var cached=icons.get(Items.id(item));return cached!=null?cached:Component.text(" ",NamedTextColor.GRAY).append(com.dirges.kaleidoscope.runtime.util.ItemData.name(item)).append(Component.text(" "));}
    @Override public boolean shouldSkip(ItemPacketSource source){return source.canSkipLore;}
    @Override public void apply(ItemBuildContext context){if(context instanceof NetworkItemBuildContext network)applyNetworkItem(network,null);}
    @Override public boolean applyNetworkItem(NetworkItemBuildContext context,NetworkItemData networkData){
        if(closed||shouldSkip((networkData==null?ItemPacketSource.GENERIC:networkData.source()))||!context.item().id().asString().equals(SkewerBookData.ID))return false;
        try{
            var snapshot=view;var recorded=SkewerBookData.read(((ItemStack)context.item().platformItem()).asOne());if(recorded==null)return false;
            String id=Items.id(recorded);var recipe=snapshot.recipes.get(id);List<Component> inputs;
            if(SkewerData.secret(recorded)){var raw=SkewerData.raw(recorded);if(raw.size()!=3)return false;inputs=raw.stream().map(item->icon(snapshot.icons,item)).toList();}
            else{if(recipe==null)return false;inputs=recipe.inputs;}
            var clock=plugin.itemClock(context.player());long ticks=clock==null?0:clock.ticks();var hud=plugin.skewerEating().recipeHud(recorded);
            Component output=hud==null?null:hud.icon(ticks);
            if(output!=null)output=com.dirges.kaleidoscope.runtime.util.TextPresentation.noShadow(output.append(Component.text(SkewerEatingHud.space(16))).font(OUTPUT_FONT).color(NamedTextColor.WHITE));
            else output=icon(snapshot.icons,recorded).font(OUTPUT_FONT);
            var previous=context.item().loreJson().orElseGet(JsonArray::new);if(previous.size()>240)return false;
            var current=new ArrayList<Component>();for(var line:previous)current.add(JSON.deserializeFromTree(line));
            var lines=SkewerBookTooltipText.merge(current,SkewerBookTooltipText.preview(inputs,output));if(lines.size()>256||closed)return false;
            if(clock!=null&&plugin.itemClock(context.player())!=clock)return false;
            if(hud!=null&&hud.frames()>1&&clock!=null&&(networkData==null?ItemPacketSource.GENERIC:networkData.source())==ItemPacketSource.CONTAINER)clock.requestFrame(ticks);
            if(lines.equals(current))return false;
            var json=new JsonArray();for(var line:lines)json.add(JSON.serializeToTree(line));if(networkData!=null)networkData.saveComponent(DataComponentKeys.LORE);
            context.setItem(context.item().copy().loreJson(json));return true;
        }catch(RuntimeException|LinkageError error){if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.WARNING,"Cannot project a skewer recipe tooltip; original item retained",error);return false;}
    }
    public boolean refreshAnimatedSlots(org.bukkit.entity.Player player){
        if(closed)return true;if(!plugin.isEnabled()||!Bukkit.isOwnedByCurrentRegion(player)||Bukkit.getPlayer(player.getUniqueId())!=player||!HotFoodBadge.canRefresh(player))return false;
        long generation=plugin.contentGeneration();return NativeRecipeMenu.refresh(player,stack->{
            if(stack.isEmpty()||stack.getType()!=org.bukkit.Material.PAPER||!Items.id(stack).equals(SkewerBookData.ID))return false;
            try{var recorded=SkewerBookData.read(stack);return recorded!=null&&plugin.skewerEating().animatedRecipe(recorded);}
            catch(RuntimeException|LinkageError invalid){if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.WARNING,"Cannot read an animated recipe book; original item retained",invalid);return false;}
        },()->!closed&&plugin.isEnabled()&&generation==plugin.contentGeneration()&&!CraftEngine.instance().isReloading()&&Bukkit.isOwnedByCurrentRegion(player)&&Bukkit.getPlayer(player.getUniqueId())==player&&HotFoodBadge.canRefresh(player));
    }
    @EventHandler(priority=EventPriority.MONITOR) public void reloaded(CraftEngineReloadEvent event){
        if(closed)return;var previous=rebuildTask;if(previous!=null)previous.cancel();long generation=plugin.contentGeneration();
        // display() deliberately refuses to build defaults while CE is still completing its reload.
        rebuildTask=net.kaleidoscope.lib.api.runtime.ModuleTasks.global().run(plugin,task->{
            if(closed||!plugin.isEnabled()||generation!=plugin.contentGeneration()||CraftEngine.instance().isReloading())return;
            try{rebuild();refresh(plugin);}catch(RuntimeException|LinkageError error){if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.WARNING,"Cannot rebuild recipe tooltip defaults; previous projection retained",error);}
        });
    }
    private static void refresh(org.bukkit.plugin.Plugin owner){if(owner!=null&&owner.isEnabled())for(var player:Bukkit.getOnlinePlayers())try{net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(owner,task->{if(owner.isEnabled()&&Bukkit.getPlayer(player.getUniqueId())==player)player.updateInventory();},null);}catch(org.bukkit.plugin.IllegalPluginAccessException stopped){ }}
    @Override public void close(){
        if(closed)return;closed=true;view=new View(Map.of(),Map.of());configuredIcons=Map.of();var task=rebuildTask;if(task!=null)task.cancel();HandlerList.unregisterAll(this);
        try{closeNetwork();}
        finally{try{CraftEngine.instance().packManager().unregisterConfigSectionParser(this);}finally{refresh(net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine"));}}
    }
    private void closeNetwork(){try{if(networkRegistration!=null)networkRegistration.close();}catch(Exception failure){throw new IllegalStateException("Cannot remove network projection",failure);}finally{networkRegistration=null;}}

}
