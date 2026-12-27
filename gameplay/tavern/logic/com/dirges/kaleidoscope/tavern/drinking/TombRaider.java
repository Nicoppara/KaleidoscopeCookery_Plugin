package com.dirges.kaleidoscope.tavern.drinking;

import com.dirges.kaleidoscope.runtime.plugin.StagedSectionParser;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Offer the worn copy first; a cancelled spawn must never damage or remove the original weapon. */
final class TombRaider extends StagedSectionParser implements Listener,AutoCloseable {
    static final String EFFECT="kaleidoscope_tavern:tomb_raider";
    private static final class Native {
        static final Method RANDOM,FLOAT,DAMAGEABLE,MAX_DAMAGE,SET_DAMAGE;
        static{try{
            Class<?> living=Class.forName("net.minecraft.world.entity.LivingEntity"),stack=Class.forName("net.minecraft.world.item.ItemStack");
            RANDOM=living.getMethod("getRandom");FLOAT=Class.forName("net.minecraft.util.RandomSource").getMethod("nextFloat");DAMAGEABLE=stack.getMethod("isDamageableItem");MAX_DAMAGE=stack.getMethod("getMaxDamage");SET_DAMAGE=stack.getMethod("setDamageValue",int.class);
        }catch(ReflectiveOperationException error){throw new ExceptionInInitializerError(error);}}
    }
    record Selectors(Set<Key> ids,List<NamespacedKey> tags){ }
    private record Rules(Selectors selectors,Set<EntityType> tagged){ }
    private final AddonPlugin plugin;
    private final TavernEffects effects;
    private final Set<UUID> active=ConcurrentHashMap.newKeySet();
    private final AtomicBoolean reported=new AtomicBoolean();
    private volatile Rules rules;
    private Rules pending;
    private boolean failed;
    private volatile boolean closed;
    TombRaider(AddonPlugin plugin,TavernEffects effects){
        super(EFFECT, "tavern tomb raider", LoadingStages.ENTITY);
        this.plugin=plugin;this.effects=effects;if(Native.FLOAT.getReturnType()!=float.class||Native.SET_DAMAGE.getReturnType()!=void.class)throw new IllegalStateException("Native disarm signatures changed");rules=new Rules(selectors(List.of()),Set.of());
        try{rules=resolve(selectors(plugin.getConfig().getStringList("tomb-raider-disarmable")));}catch(IllegalArgumentException error){plugin.getLogger().warning("Invalid legacy tomb raider rules; awaiting a valid CE profile: "+error.getMessage());}
        CraftEngine.instance().packManager().registerConfigSectionParser(this);
        try{net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);}catch(RuntimeException|Error failure){HandlerList.unregisterAll(this);CraftEngine.instance().packManager().unregisterConfigSectionParser(this);throw failure;}
    }
    @Override public int count(){return pending==null?0:1;}
    @Override public void preProcess(){pending=null;failed=false;clearIdToPath();}
    @Override public void setErrorHandler(Consumer<ResourceException> handler){super.setErrorHandler(error->{failed=true;handler.accept(error);});}
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection data){if(pending!=null||!id.equals(type()))throw new IllegalArgumentException("Expected one tomb raider profile");pending=resolve(selectors(data.keySet().contains("disarmable")?data.getStringList("disarmable"):plugin.getConfig().getStringList("tomb-raider-disarmable")));}
    @Override public synchronized void postProcess(){if(failed)return;try{rules=resolve(pending==null?selectors(plugin.getConfig().getStringList("tomb-raider-disarmable")):pending.selectors);}catch(IllegalArgumentException error){plugin.getLogger().warning("Invalid tomb raider fallback; retaining previous rules: "+error.getMessage());}}
    @EventHandler(priority=EventPriority.MONITOR) public synchronized void resources(ServerResourcesReloadedEvent event){if(closed)return;try{rules=resolve(rules.selectors);}catch(IllegalArgumentException error){plugin.getLogger().warning("Cannot reload tomb raider tags; retaining previous rules: "+error.getMessage());}}
    static Selectors selectors(List<String> values){var ids=new HashSet<Key>();var tags=new LinkedHashSet<NamespacedKey>();for(String value:values){if(value==null||value.isBlank()||value.equals("#"))throw new IllegalArgumentException("Empty tomb raider selector");if(value.startsWith("#")){Key key=Key.of(value.substring(1));tags.add(Objects.requireNonNull(NamespacedKey.fromString(key.asString())));}else ids.add(Key.of(value));}return new Selectors(Set.copyOf(ids),List.copyOf(tags));}
    private static Rules resolve(Selectors selectors){var types=EnumSet.noneOf(EntityType.class);for(NamespacedKey key:selectors.tags){var tag=Bukkit.getTag("entity_types",key,EntityType.class);if(tag==null)throw new IllegalArgumentException("Unknown entity type tag: "+key);types.addAll(tag.getValues());}return new Rules(selectors,Set.copyOf(types));}
    static boolean succeeds(float roll){return roll<.3f;}
    private boolean matches(LivingEntity target,Rules rules){return rules.tagged.contains(target.getType())||!rules.selectors.ids.isEmpty()&&rules.selectors.ids.contains(CraftEngine.instance().entityManager().getEntityId(BukkitAdaptor.adapt(target)));}
    private boolean ready(EntityDamageByEntityEvent event,LivingEntity target,Location origin,Rules rules){
        if(closed||!plugin.isEnabled()||CraftEngine.instance().isReloading()||this.rules!=rules||event.isCancelled()||!Bukkit.isOwnedByCurrentRegion(target)||!target.isValid()||target.isDead())return false;
        var point=target.getLocation();return point.getWorld()==origin.getWorld()&&point.getX()==origin.getX()&&point.getY()==origin.getY()&&point.getZ()==origin.getZ();
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void damage(EntityDamageByEntityEvent event){
        if(closed||!plugin.isEnabled()||CraftEngine.instance().isReloading()||!(event.getEntity() instanceof LivingEntity target)||!Bukkit.isOwnedByCurrentRegion(target)||!target.isValid()||target.isDead()||!(event.getDamageSource().getCausingEntity() instanceof LivingEntity attacker)||!effects.has(attacker.getUniqueId(),EFFECT))return;
        Rules rules=this.rules;boolean entered=false;
        try{
            if(!matches(target,rules)||!(entered=active.add(target.getUniqueId())))return;
            if(!succeeds((float)Native.FLOAT.invoke(Native.RANDOM.invoke(CraftEntityProxy.INSTANCE.getEntity(target)))))return;
            var equipment=target.getEquipment();if(equipment==null)return;int selected=target instanceof Player player?player.getInventory().getHeldItemSlot():-1;var original=equipment.getItemInMainHand().clone();if(original.isEmpty())return;
            Object nativeCopy=com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().nativeItem(original);if((boolean)Native.DAMAGEABLE.invoke(nativeCopy))Native.SET_DAMAGE.invoke(nativeCopy,(int)Native.MAX_DAMAGE.invoke(nativeCopy)-1);
            var worn=com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().copyItem(nativeCopy);var origin=target.getLocation();var offered=new Item[1];boolean committed=false;
            try{
                offered[0]=origin.getWorld().dropItem(origin,worn,item->{offered[0]=item;item.setPickupDelay(40);});
                if(!com.dirges.kaleidoscope.runtime.util.PreparedEntityOutput.matches(offered[0],worn)||!ready(event,target,origin,rules)||!original.equals(equipment.getItemInMainHand())||target instanceof Player player&&selected!=player.getInventory().getHeldItemSlot())return;
                try{equipment.setItemInMainHand(ItemStack.empty());committed=true;}
                catch(RuntimeException failure){if(Bukkit.isOwnedByCurrentRegion(target)&&equipment.getItemInMainHand().isEmpty())committed=true;throw failure;}
            }finally{if(!committed&&offered[0]!=null)remove(offered[0]);}
        }catch(ReflectiveOperationException|RuntimeException error){if(!closed&&reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Tomb raider disarm failed",error);}
        finally{if(entered)active.remove(target.getUniqueId());}
    }
    private void remove(Item offered){
        com.dirges.kaleidoscope.runtime.util.OwnedEntityCleanup.discard(offered,plugin.getLogger());
    }
    @Override public void close(){closed=true;active.clear();HandlerList.unregisterAll(this);CraftEngine.instance().packManager().unregisterConfigSectionParser(this);}
}
