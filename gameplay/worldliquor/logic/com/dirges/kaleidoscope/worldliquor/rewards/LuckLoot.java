package com.dirges.kaleidoscope.worldliquor.rewards;

import com.dirges.kaleidoscope.runtime.plugin.StagedSectionParser;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.tavern.rewards.BonusLootRolls;
import com.dirges.kaleidoscope.tavern.rewards.NativeLootGeneration;
import com.dirges.kaleidoscope.worldliquor.consumption.WorldLiquorEffectManager;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.damagesource.DamageSourceProxy;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.loot.LootContext;
import net.momirealms.craftengine.core.loot.LootTable;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.util.random.RandomUtils;
import net.momirealms.craftengine.bukkit.loot.BukkitLootContextParameters;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.Bukkit;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Global loot modifier using the original table, context, random source and output consumer. */
public final class LuckLoot extends StagedSectionParser implements Listener,AutoCloseable {
    public static final String EFFECT="kaleidoscope_world_liquor:luck";
    private final AddonPlugin plugin;
    private final WorldLiquorEffectManager effects;
    private final AtomicLong epoch=new AtomicLong();
    private final AtomicBoolean reported=new AtomicBoolean();
    private volatile float chance=Float.NaN;
    private volatile boolean closed;
    private float pending=Float.NaN;
    private boolean failed;
    private NativeLootGeneration hook;
    private record Dying(Object nativeEntity,EntityDeathEvent event,int amplifier) { }
    private final Map<UUID,Dying> dying=new ConcurrentHashMap<>();
    private final class Frame {
        final Object table,context,random;
        final Consumer<Object> output;
        final Set<String> seen=new HashSet<>();
        final int amplifier;
        final float chance;
        final long version;
        final boolean ce;
        boolean valid=true;
        Frame(Object table,Object context,Object random,Consumer<Object> output,int amplifier,float chance,long version) {
            this.table=table; this.context=context; this.random=random; this.output=output; this.amplifier=amplifier; this.chance=chance; this.version=version;
            this.ce=table instanceof LootTable;
        }
        void accept(Object stack) {
            if (valid && !closed) try { String id=itemType(stack); if(id!=null) seen.add(id); }
            catch(RuntimeException error) { valid=false; report(error); }
            output.accept(stack);
        }
    }
    public LuckLoot(AddonPlugin plugin,WorldLiquorEffectManager effects) {
        super("kaleidoscope_tavern:world_liquor_loot", "world liquor luck loot", LoadingStages.ITEM);
        this.plugin=plugin; this.effects=effects; net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin, this); }
    public void install() {
        hook=new NativeLootGeneration(getClass().getClassLoader(),this::handle);
    }
    public boolean ready() { return !closed && hook!=null && Float.isFinite(chance) && plugin.isEnabled() && !CraftEngine.instance().isReloading(); }
    @Override public int count() { return Float.isFinite(pending)?1:0; }
    @Override public void preProcess() { pending=Float.NaN; failed=false; clearIdToPath(); epoch.incrementAndGet(); }
    @Override public void setErrorHandler(Consumer<ResourceException> handler) { super.setErrorHandler(error->{failed=true; handler.accept(error);}); }
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection section) {
        if (!id.asString().equals(EFFECT)) throw new IllegalArgumentException("Unknown World Liquor loot modifier: "+id);
        float value=section.getFloat("chance",.25f);
        if (!Float.isFinite(value) || value<0 || value>1) throw new IllegalArgumentException("Luck loot chance must be 0..1");
        pending=value;
    }
    @Override public void postProcess() {
        if (!failed) { chance=pending; reported.set(false); }
        else plugin.getLogger().warning("Luck loot reload failed; retaining the previous rule");
    }
    @EventHandler(priority=EventPriority.MONITOR) public void itemsReloaded(CraftEngineReloadEvent event) { epoch.incrementAndGet(); }
    @EventHandler(priority=EventPriority.LOWEST,ignoreCancelled=true)
    public void deathSnapshot(EntityDeathEvent event) {
        if(!ready()) return;
        int amplifier=effects.luckAmplifier(event.getEntity()); if(amplifier<0) return;
        var snapshot=new Dying(net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy.INSTANCE.getEntity(event.getEntity()),event,amplifier);
        UUID id=event.getEntity().getUniqueId(); dying.put(id,snapshot);
        if(closed) { dying.remove(id,snapshot); return; }
        // CE death loot runs at MONITOR, after LivingEffects has cleared the dying entity's clock.
        try { net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin,event.getEntity().getLocation(),task->dying.remove(id,snapshot)); }
        catch(org.bukkit.plugin.IllegalPluginAccessException disabled) { dying.remove(id,snapshot); }
    }
    @SuppressWarnings("unchecked")
    private Object handle(String operation,Object[] values) {
        if (operation.equals("begin")) {
            if (!ready()) return null;
            try {
                boolean ce=values[0] instanceof LootTable;
                int amplifier=ce?holder((LootContext)values[1]):holder(values[1]); if(amplifier<0) return null;
                Object random = ce ? null : WorldLiquorLootBridge.INSTANCE.lootContextRandom(values[1]);
                var frame=new Frame(values[0],values[1],random,(Consumer<Object>)values[2],amplifier,chance,epoch.get());
                return new Object[]{frame,(Consumer<Object>)frame::accept};
            } catch(RuntimeException error) { report(error); return null; }
        }
        if (!operation.equals("end")) throw new IllegalArgumentException("Unknown luck loot hook: "+operation);
        var frame=(Frame)values[0];
        if (values[1]!=null || !frame.valid || !ready() || frame.version!=epoch.get()) return null;
        List<Object> extra;
        try {
            extra=BonusLootRolls.bonus(frame.seen,frame.ce?new HashSet<>():WorldLiquorLootBridge.INSTANCE.visitedElements(frame.context),frame.amplifier,frame.chance,
                    ()->frame.ce?RandomUtils.generateRandomFloat():WorldLiquorLootBridge.INSTANCE.nextRandomFloat(frame.random),
                    consumer->{
                        if(frame.ce) ((LootTable)frame.table).getRandomItems((LootContext)frame.context,item->consumer.accept(item));
                        else WorldLiquorLootBridge.INSTANCE.rollVanillaRaw(frame.table,frame.context,consumer);
                    },LuckLoot::itemType);
        } catch(RuntimeException error) { report(error); return null; }
        for(Object stack:extra) frame.output.accept(stack);
        return null;
    }
    private int holder(Object nmsContext) {
        LivingEntity found = WorldLiquorLootBridge.INSTANCE.findVanillaHolder(nmsContext, effects::luckAmplifier);
        return found == null ? -1 : effects.luckAmplifier(found);
    }
    private static String itemType(Object stack) {
        if(stack instanceof Item item) return item.isEmpty()?null:item.id().asString();
        var mirror=ItemStackUtils.asCraftMirror(stack); return mirror.isEmpty()?null:Items.id(mirror);
    }
    private int holder(LootContext context) {
        var player=context.player(); if(player==null) player=context.getOptionalParameter(DirectContextParameters.PLAYER).orElse(null);
        int amplifier=player==null?-1:ceCandidate(player.minecraftEntity()); if(amplifier>=0) return amplifier;
        var victim=context.getOptionalParameter(DirectContextParameters.THIS_ENTITY).orElse(null);
        var entity=context.getOptionalParameter(DirectContextParameters.ENTITY).orElse(null);
        Object self=victim==null?(entity==null?null:entity.minecraftEntity()):victim.minecraftEntity();
        Object damage=context.getOptionalParameter(BukkitLootContextParameters.DAMAGE_SOURCE).orElse(null);
        if(damage!=null) {
            if(player==null) {
                amplifier=ceCandidate(WorldLiquorLootBridge.INSTANCE.lastHurtByPlayer(self)); if(amplifier>=0) return amplifier;
            }
            amplifier=ceCandidate(DamageSourceProxy.INSTANCE.getCausingEntity(damage)); if(amplifier>=0) return amplifier;
            amplifier=ceCandidate(DamageSourceProxy.INSTANCE.getDirectEntity(damage)); if(amplifier>=0) return amplifier;
        } else if(entity!=null) { amplifier=ceCandidate(entity.minecraftEntity()); if(amplifier>=0) return amplifier; }
        self = WorldLiquorLootBridge.INSTANCE.unwrapFishingOwner(self);
        return ceCandidate(self);
    }
    private int ceCandidate(Object nativeEntity) {
        if(!WorldLiquorLootBridge.INSTANCE.isLivingEntity(nativeEntity)) return -1;
        var entity=(LivingEntity)EntityProxy.INSTANCE.getBukkitEntity(nativeEntity);
        int amplifier=effects.luckAmplifier(entity); if(amplifier>=0) return amplifier;
        Dying snapshot=dying.get(entity.getUniqueId());
        return snapshot!=null && snapshot.nativeEntity==nativeEntity && Bukkit.isOwnedByCurrentRegion(entity) && !snapshot.event.isCancelled()?snapshot.amplifier:-1;
    }
    private void report(RuntimeException error) {
        if (reported.compareAndSet(false,true)) plugin.getLogger().log(java.util.logging.Level.WARNING,"Luck bonus failed; original loot was preserved",error);
    }
    @Override public void close() { closed=true; org.bukkit.event.HandlerList.unregisterAll(this); epoch.incrementAndGet(); dying.clear(); if(hook!=null) { hook.close(); hook=null; } }
}
