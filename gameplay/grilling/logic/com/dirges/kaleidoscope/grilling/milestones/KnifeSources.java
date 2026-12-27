package com.dirges.kaleidoscope.grilling.milestones;

import com.dirges.kaleidoscope.runtime.plugin.RetainingSectionParser;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.PreparedPlayerOutput;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;

import org.bukkit.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/** Source knife acquisition rules; all inventory/world reads stay on the relevant Folia owner. */
public final class KnifeSources extends RetainingSectionParser implements Listener,AutoCloseable {
    private record Selector(Key id,boolean tag) { }
    private record Egg(Material block,KnifeDropTable.Drop drop,int durability) { }
    private record Profile(List<Selector> knives,Egg egg,Map<String,KnifeDropTable.Drop> mobs) { }
    static final class Hand {
        final Player actor;final Profile rules;final long generation;final int looting;final ScheduledTask publisher;
        Hand(Player actor,Profile rules,long generation,int looting,ScheduledTask publisher){this.actor=actor;this.rules=rules;this.generation=generation;this.looting=looting;this.publisher=publisher;}
        boolean current(Player player,Profile profile,long version){
            if(actor!=player||rules!=profile||generation!=version)return false;
            var state=publisher.getExecutionState();return state==ScheduledTask.ExecutionState.IDLE||state==ScheduledTask.ExecutionState.RUNNING;
        }
    }
    private final AddonPlugin plugin;
    private final long activation;
    private final LoadingStage stage=new LoadingStage("grilling knife ingredient sources");
    private final Set<UUID> grinding=ConcurrentHashMap.newKeySet();
    private final Map<UUID,Hand> hands=new ConcurrentHashMap<>();
    private volatile Profile profile;
    private Profile pending;
    private boolean failed;
    private volatile boolean closed;
    public KnifeSources(AddonPlugin plugin) {
        this.plugin=plugin;activation=plugin.activation();
        if(!CraftEngine.instance().packManager().registerConfigSectionParser(this))throw new IllegalStateException("Knife source parser already registered");
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);
    }
    @Override public Key type(){return Key.of("kaleidoscope_grilling:knife_sources");}
    @Override public String[] sectionId(){return new String[]{type().asString()};}
    @Override public LoadingStage loadingStage(){return stage;}
    @Override public List<LoadingStage> dependencies(){return List.of(LoadingStages.ITEM);}
    @Override public int count(){return pending==null?0:1;}
    @Override public void preProcess(){pending=null;failed=false;clearIdToPath();}
    @Override public void setErrorHandler(Consumer<ResourceException> handler){super.setErrorHandler(error->{failed=true;handler.accept(error);});}
    private static KnifeDropTable.Drop drop(ConfigSection data){return new KnifeDropTable.Drop(data.getNonNullIdentifier("result").asString(),data.getInt("min",1),data.getInt("max",1),data.getDouble("chance",1));}
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection data) {
        if(closed)return;
        if(pending!=null)throw new IllegalArgumentException("Expected one knife acquisition profile");
        var knives=new ArrayList<Selector>();
        for(String selector:data.getStringList("knives")){boolean tag=selector.startsWith("#");knives.add(new Selector(Key.of(tag?selector.substring(1):selector),tag));}
        if(knives.isEmpty())throw new IllegalArgumentException("Knife selectors must not be empty");
        Egg egg=null;var eggData=data.getSection("dragon_egg");
        if(eggData!=null) {
            Material block=Material.matchMaterial(eggData.getNonNullIdentifier("block").asString());int damage=eggData.getInt("durability",1);
            if(block==null||!block.isBlock()||damage<0)throw new IllegalArgumentException("Invalid egg source block/durability");
            egg=new Egg(block,drop(eggData),damage);
        }
        var mobs=new HashMap<String,KnifeDropTable.Drop>();var mobData=data.getSection("mob_drops");
        if(mobData!=null)for(String entity:mobData.keySet())mobs.put(Key.of(entity).asString(),drop(mobData.getNonNullSection(entity)));
        pending=new Profile(List.copyOf(knives),egg,Map.copyOf(mobs));
    }
    @Override public void postProcess(){if(!closed&&!failed){profile=pending;hands.clear();}else if(failed)plugin.getLogger().warning("Knife acquisition reload failed; retaining previous source rules.");}
    private boolean active(Profile rules){return rules!=null&&!closed&&plugin.isEnabled()&&plugin.activation()==activation&&profile==rules&&!CraftEngine.instance().isReloading();}
    private static boolean knife(Profile rules,ItemStack stack) {
        if(stack==null||stack.isEmpty())return false;
        var item=ItemStackUtils.wrap(stack);
        for(var selector:rules.knives)if(selector.tag?item.hasPluginTag(selector.id)||item.hasVanillaTag(selector.id):item.id().equals(selector.id))return true;
        return false;
    }
    private static ItemStack result(KnifeDropTable.Drop drop,ItemStack knife) {
        return result(drop,knife.getEnchantmentLevel(Enchantment.LOOTING));
    }
    private static ItemStack result(KnifeDropTable.Drop drop,int looting) {
        int count=drop.roll(ThreadLocalRandom.current(),looting);
        return count==0?null:Items.create(drop.result(),count);
    }
    public void publish(Player player,ScheduledTask publisher){
        if(!Bukkit.isOwnedByCurrentRegion(player))return;
        var rules=profile;UUID id=player.getUniqueId();var previous=hands.get(id);long generation=plugin.contentGeneration();
        ItemStack held=active(rules)?player.getInventory().getItemInMainHand():null;
        if(!knife(rules,held)){if(previous!=null&&previous.actor==player)hands.remove(id,previous);return;}
        int looting=held.getEnchantmentLevel(Enchantment.LOOTING);
        if(previous!=null&&previous.current(player,rules,generation)&&previous.publisher==publisher&&previous.looting==looting)return;
        var next=new Hand(player,rules,generation,looting,publisher);hands.put(id,next);
        if(!active(rules)||generation!=plugin.contentGeneration())hands.remove(id,next);
    }
    @EventHandler public void quit(PlayerQuitEvent event){UUID id=event.getPlayer().getUniqueId();var hand=hands.get(id);if(hand!=null&&hand.actor==event.getPlayer())hands.remove(id,hand);}
    @EventHandler(priority=EventPriority.HIGHEST)
    public void grind(PlayerInteractEvent event) {
        var rules=profile;var block=event.getClickedBlock();var player=event.getPlayer();EquipmentSlot hand=event.getHand();
        if(!active(rules)||rules.egg==null||event.getAction()!=org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK||block==null||hand!=EquipmentSlot.HAND&&hand!=EquipmentSlot.OFF_HAND
                ||event.useInteractedBlock()==Event.Result.DENY||!Bukkit.isOwnedByCurrentRegion(player)||!Bukkit.isOwnedByCurrentRegion(block.getLocation())||player.getGameMode()==GameMode.SPECTATOR)return;
        if(block.getType()!=rules.egg.block)return;
        var current=player.getInventory().getItem(hand);
        if(!knife(rules,current)||!grinding.add(player.getUniqueId()))return;
        try {
            var held=current.clone();
            var point=block.getLocation();var state=block.getBlockData();
            java.util.function.BooleanSupplier source=()->active(rules)&&Bukkit.isOwnedByCurrentRegion(player)&&Bukkit.isOwnedByCurrentRegion(point)
                    &&event.useInteractedBlock()!=Event.Result.DENY&&block.getBlockData().equals(state)&&held.equals(player.getInventory().getItem(hand));
            if(!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,point)||!source.getAsBoolean())return;
            ItemStack output=result(rules.egg.drop,held);if(output==null||output.isEmpty())return;
            boolean committed=PreparedPlayerOutput.claim(player,List.of(output),plugin,source,()->source.getAsBoolean()
                    &&com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,point)&&source.getAsBoolean());
            // Source order grants the powder before native durability events; cancelled wear still grants powder.
            if(committed&&active(rules)&&Bukkit.isOwnedByCurrentRegion(player)&&held.equals(player.getInventory().getItem(hand))&&player.getGameMode()!=GameMode.CREATIVE&&rules.egg.durability>0)
                player.damageItemStack(hand,rules.egg.durability);
        } finally {grinding.remove(player.getUniqueId());}
        // Leave the egg's normal interaction/teleport behavior to vanilla, as the source event does.
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void death(EntityDeathEvent event) {
        var rules=profile;var victim=event.getEntity();
        if(!active(rules)||!Bukkit.isOwnedByCurrentRegion(victim))return;
        var rule=rules.mobs.get(victim.getType().getKey().asString());
        if(rule==null||!(event.getDamageSource().getCausingEntity() instanceof Player player))return;
        if(!loot(victim.getLocation()))return;
        if(Bukkit.isOwnedByCurrentRegion(player)) {
            ItemStack held=player.getInventory().getItemInMainHand();if(!knife(rules,held))return;
            ItemStack output=result(rule,held);if(output!=null&&!output.isEmpty()&&active(rules))event.getDrops().add(output);
            return;
        }
        // shortcut: foreign equipment is the latest owner-maintenance frame, not a synchronous cross-region inventory read.
        var hand=hands.get(player.getUniqueId());long generation=plugin.contentGeneration();
        if(hand==null||!hand.current(player,rules,generation))return;
        ItemStack output=result(rule,hand.looting);
        if(output!=null&&!output.isEmpty()&&active(rules)&&generation==plugin.contentGeneration())event.getDrops().add(output);
    }
    private static boolean loot(Location point){return Bukkit.isOwnedByCurrentRegion(point)&&point.getWorld().isChunkLoaded(point.getBlockX()>>4,point.getBlockZ()>>4)&&Boolean.TRUE.equals(point.getWorld().getGameRuleValue(GameRule.DO_MOB_LOOT));}
    @Override public void close(){closed=true;profile=null;hands.clear();CraftEngine.instance().packManager().unregisterConfigSectionParser(type().asString());}
}
