package com.dirges.kaleidoscope.grilling.milestones;

import com.dirges.kaleidoscope.grilling.pantry.SeasoningData;
import com.dirges.kaleidoscope.grilling.skewers.HotFoodData;
import com.dirges.kaleidoscope.runtime.plugin.RetainingSectionParser;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Native criteria/XP/toasts; only source gameplay conditions live in the plugin. */
public final class GrillingAdvancements extends RetainingSectionParser implements AutoCloseable {
    private static final String NS="kaleidoscope_grilling:";
    private static final NamespacedKey EATEN=new NamespacedKey("kaleidoscope_grilling","advancement_foods");
    private final KaleidoscopeGrillingPlugin plugin;
    private final LoadingStage stage=new LoadingStage("grilling advancement conditions");
    private final Map<String,NamespacedKey> keys=new ConcurrentHashMap<>();
    private final Method dimension;
    private final Object nether;
    private volatile GrillAdvancementCriteria rules;
    private GrillAdvancementCriteria pending;
    private boolean failed;
    private volatile boolean closed;
    public GrillingAdvancements(KaleidoscopeGrillingPlugin plugin){this.plugin=plugin;try{var level=Class.forName("net.minecraft.world.level.Level");dimension=level.getMethod("dimension");nether=level.getField("NETHER").get(null);}catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot bind native advancement dimension",error);}}
    @Override public Key type(){return Key.of(NS+"advancements");}
    @Override public String[] sectionId(){return new String[]{type().asString()};}
    @Override public LoadingStage loadingStage(){return stage;}
    @Override public List<LoadingStage> dependencies(){return List.of(LoadingStages.ITEM);}
    @Override public int count(){return pending==null?0:1;}
    @Override public void preProcess(){pending=null;failed=false;clearIdToPath();}
    @Override public void setErrorHandler(Consumer<ResourceException> handler){super.setErrorHandler(error->{failed=true;handler.accept(error);});}
    private static String own(String value){if(!value.startsWith(NS))throw new IllegalArgumentException("Expected source Grilling identifier: "+value);Key.of(value);return value;}
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection data){
        if(!id.asString().equals(NS+"source")||pending!=null)throw new IllegalArgumentException("Expected one source advancement profile");
        pending=parseRules(data);
    }
    static GrillAdvancementCriteria parseRules(ConfigSection data){
        var inventory=data.getNonEmptyList("inventory",value->{var rule=value.getAsSection();return new GrillAdvancementCriteria.Inventory(own(rule.getNonNullIdentifier("advancement").asString()),Set.copyOf(rule.getNonEmptyList("items",item->own(item.getAsIdentifier().asString()))),rule.getBoolean("nether_only",false));});
        var feast=Set.copyOf(data.getNonEmptyList("feast_foods",value->own(value.getAsIdentifier().asString())));
        var base=Set.copyOf(data.getNonEmptyList("base_seasonings",value->own(value.getAsIdentifier().asString())));
        var shaking=new LinkedHashMap<String,String>();for(var entry:data.getNonEmptyList("shaking_rewards",value->value.getAsSection()))if(shaking.put(own(entry.getNonNullIdentifier("item").asString()),own(entry.getNonNullIdentifier("advancement").asString()))!=null)throw new IllegalArgumentException("Duplicate shaking ingredient selector");
        if(inventory.stream().map(GrillAdvancementCriteria.Inventory::advancement).distinct().count()!=inventory.size())throw new IllegalArgumentException("Duplicate inventory advancement");
        return new GrillAdvancementCriteria(inventory,feast,base,data.getInt("full_bottle_count",8),shaking);
    }
    @Override public void postProcess(){if(!failed)rules=pending;else plugin.getLogger().warning("Advancement condition reload failed; retaining previous selectors.");}
    private boolean active(LivingEntity actor){return !closed&&plugin.isEnabled()&&!CraftEngine.instance().isReloading()&&actor instanceof Player&&Bukkit.isOwnedByCurrentRegion(actor);}
    public boolean award(LivingEntity actor,String path){
        if(!active(actor))return false;String id=path.contains(":")?own(path):NS+path;
        return plugin.context().advancements().awardCriterion((Player)actor,id,"event");
    }
    private static Set<String> held(Player player){var result=new HashSet<String>();for(ItemStack item:player.getInventory().getContents())if(item!=null&&!item.isEmpty())result.add(Items.id(item));return result;}
    public void tick(Player player){
        var current=rules;if(current==null||!active(player)||player.getTicksLived()%20!=0)return;Set<String> held=held(player);
        for(var rule:current.inventory()){
            if(!active(player)||rules!=current)return;boolean inNether=false;
            if(rule.netherOnly())try{inNether=dimension.invoke(BukkitAdaptor.adapt(player.getWorld()).minecraftWorld())==nether;}catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot read native advancement dimension",error);}
            if(rule.matches(held,inNether)&&award(player,rule.advancement())){if(!active(player)||rules!=current)return;held=held(player);}
        }
    }
    public void food(LivingEntity actor,ItemStack food){
        var current=rules;if(current==null||!active(actor))return;var player=(Player)actor;String id=Items.id(food);if(!id.startsWith(NS))return;
        var data=player.getPersistentDataContainer();String saved=data.getOrDefault(EATEN,PersistentDataType.STRING,"");Set<String> before=saved.isEmpty()?Set.of():new HashSet<>(Arrays.asList(saved.split(",")));
        var result=current.food(id,HotFoodData.hot(food,player.getWorld()),before);
        for(String path:result.awards())if(!path.equals("fireworks_feast"))award(player,path);
        if(!active(player)||rules!=current)return;
        // Earlier native advancement callbacks may change the saved feast record.
        String latest=data.getOrDefault(EATEN,PersistentDataType.STRING,"");if(!saved.equals(latest)){before=latest.isEmpty()?Set.of():new HashSet<>(Arrays.asList(latest.split(",")));result=current.food(id,false,before);}
        if(!before.equals(result.eaten()))data.set(EATEN,PersistentDataType.STRING,String.join(",",result.eaten().stream().sorted().toList()));
        if(result.awards().contains("fireworks_feast"))award(player,"fireworks_feast");
        if(id.equals(NS+"pending_seasoning"))for(String path:current.shaken(SeasoningData.ingredients(food)))award(player,path);
    }
    public void seasoningAdded(Player player,List<String> ingredients){var current=rules;if(current==null||!active(player))return;for(String path:current.added(ingredients))award(player,path);}
    @Override public void close(){closed=true;rules=null;keys.clear();CraftEngine.instance().packManager().unregisterConfigSectionParser(this);}
}
