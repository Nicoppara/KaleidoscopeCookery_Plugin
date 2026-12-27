package com.dirges.kaleidoscope.grilling.oil;

import net.momirealms.craftengine.bukkit.api.*;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.ShapesProxy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import java.util.*;

/** Binds completed CE definitions after reload; it never registers native IDs during a CE reload. */
public final class NativeOilWorld implements Listener,AutoCloseable {
    private record ShapeBinding(DelegatingBlock owner,BlockShape before,boolean collision,List<Object> states){ }
    private static final class EmptyShapeValue{static final Object VALUE=ShapesProxy.INSTANCE.create(net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy.INSTANCE.newInstance(0,0,0,0,0,0));}
    private static final BlockShape EMPTY=new com.dirges.kaleidoscope.runtime.block.CompatibleBlockShape(){
        private Object empty(){return EmptyShapeValue.VALUE;}
        public Object getShape(Object owner,Object state,Object world,Object pos,Object context){return empty();}
        public Object getCollisionShape(Object owner,Object state,Object world,Object pos,Object context){return empty();}
        public Object getSupportShape(Object owner,Object state,Object world,Object pos){return empty();}
    };
    private final Map<String,NativeOilRegistry.Pair> pairs;
    private final List<NativeOilBlockStates> caches=new ArrayList<>();
    private final List<ShapeBinding> shapes=new ArrayList<>();
    private final OilPlacementGuard placementEchoes=new OilPlacementGuard();
    private volatile boolean closed,ready;
    private OilPhysics physics;
    private boolean nativeTracking;
    public NativeOilWorld(Map<String,NativeOilRegistry.Pair> pairs){
        if(!pairs.keySet().equals(Set.copyOf(NativeOilRegistry.IDS))||pairs.values().stream().anyMatch(pair->pair==null||pair.source()==null||pair.flowing()==null))throw new IllegalArgumentException("All three native oil pairs are required");this.pairs=Map.copyOf(pairs);
    }
    public NativeOilRegistry.Pair pair(String id) { return Objects.requireNonNull(pairs.get(id), id); }
    public boolean ready(){return ready&&!closed;}
    public boolean recovering(){return !closed;}
    public boolean entityPhysicsReady() { return nativeTracking ? ready() : physics != null && physics.ready(); }

    public synchronized void installEntityPhysics(ClassLoader loader) {
        if (closed || nativeTracking || physics != null) throw new IllegalStateException("Native oil entity physics lifecycle is not installable");
        var bridge = com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge();
        // 26.4 tracks current, drag and fall distance per fluid. Applying the old
        // accumulator advice here would apply currents twice.
        if (bridge.unifiedFluids()) {
            nativeTracking = true;
            return;
        }
        physics = bridge.revision().equals("v26_3") ? new NativeOilEntityPhysics(loader, pairs) : new LegacyOilPhysics(pairs);
        if (ready) physics.bindPathStates(shapes.stream().flatMap(shape -> shape.states.stream()).toList());
        physics.enabled(ready);
    }
    @EventHandler(priority=EventPriority.MONITOR) public void reload(CraftEngineReloadEvent event){
        try{bind();}catch(RuntimeException|Error error){try{close();}catch(RuntimeException cleanup){error.addSuppressed(cleanup);}throw error;}
    }
    public void rememberBucketReturn(Player player,Block source,EquipmentSlot hand){
        if(!ready()||!Bukkit.isOwnedByCurrentRegion(player)||!Bukkit.isOwnedByCurrentRegion(source.getLocation())
            ||player.getWorld()!=source.getWorld())return;
        var world=source.getWorld();
        placementEchoes.remember(player.getUniqueId(),world.getUID(),source.getX(),source.getY(),source.getZ(),hand,world.getGameTime());
    }
    @EventHandler public void quit(PlayerQuitEvent event){placementEchoes.forget(event.getPlayer().getUniqueId());}
    @EventHandler(priority=EventPriority.LOWEST,ignoreCancelled=true) public void fill(PlayerBucketFillEvent event){
        if(!ready())return;var block=event.getBlock();var player=event.getPlayer();
        if(player.getWorld()!=block.getWorld()||!Bukkit.isOwnedByCurrentRegion(player)||!Bukkit.isOwnedByCurrentRegion(block.getLocation()))return;
        var state=CraftEngineBlocks.getCustomBlockState(block);if(state==null||state.behavior().getFirst(NativeOilBlockBehavior.class)==null||state.<Integer>get(state.getProperty("level"))!=0)return;
        String id=state.owner().value().id().asString();if(!id.startsWith("kaleidoscope_grilling:")||!pairs.containsKey(id.substring(id.indexOf(':')+1)))return;
        var result=event.getItemStack();if(result==null||result.getType()!=Material.PAPER||result.getAmount()!=1||result.hasItemMeta())return;
        // A vanilla client cannot predict placement of the CE paper carrier. Its one click can also send use-in-air,
        // which then sees the returned empty bucket on the server. Do not apply that echo to the source we just placed.
        var world=block.getWorld();var hand=event.getHand();
        if(event.getBucket()==Material.BUCKET&&hand!=null&&player.getInventory().getItem(hand).equals(ItemStack.of(Material.BUCKET))
            &&placementEchoes.consume(player.getUniqueId(),world.getUID(),block.getX(),block.getY(),block.getZ(),hand,world.getGameTime())){
            event.setCancelled(true);return;
        }
        var bucket=CraftEngineItems.byId(id+"_bucket");
        if(bucket!=null){
            event.setItemStack(bucket.buildBukkitItem());
            block.getWorld().playSound(block.getLocation(), org.bukkit.Sound.ITEM_BUCKET_FILL, 1.0f, 0.85f);
        }
    }
    public synchronized void bind(){
        if(closed)return;ready=false;if(physics!=null)physics.enabled(false);
        var prepared=new LinkedHashMap<String,Object[]>();var buckets=new HashMap<String,Object>();
        for(String id:NativeOilRegistry.IDS){
            var definition=CraftEngineBlocks.byId(Key.of("kaleidoscope_grilling:"+id));
            if(definition==null)throw new IllegalStateException("Missing world oil CE block: "+id);
            var values=new Object[16];
            for(var state:definition.variantProvider().states()){
                if(state.behavior().getFirst(NativeOilBlockBehavior.class)==null)throw new IllegalStateException("World oil must use its native behavior: "+id);
                int level=state.<Integer>get(state.getProperty("level"));if(level<0||level>=16||values[level]!=null)throw new IllegalStateException("Invalid/duplicate oil CE level: "+id);
                values[level]=state.customBlockState().minecraftState();
            }
            if(Arrays.stream(values).anyMatch(Objects::isNull))throw new IllegalStateException("Oil CE block needs levels 0..15: "+id);
            var bucket=CraftEngineItems.byId("kaleidoscope_grilling:"+id+"_bucket");if(bucket==null)throw new IllegalStateException("Missing oil CE bucket: "+id);
            buckets.put(id,net.momirealms.craftengine.bukkit.util.ItemStackUtils.wrap(bucket.buildBukkitItem()).minecraftItem());prepared.put(id,values);
        }
        restore();
        try{
            var owners=new IdentityHashMap<DelegatingBlock,List<Object>>();
            for(var values:prepared.values())for(Object state:values){var owner=(DelegatingBlock)BlockStateUtils.getBlockOwner(state);owners.computeIfAbsent(owner,ignored->new ArrayList<>()).add(state);}
            for(var entry:owners.entrySet()){
                var owner=entry.getKey();shapes.add(new ShapeBinding(owner,owner.shapeDelegate().value(),BlockBehaviourProxy.INSTANCE.hasCollision(owner),List.copyOf(entry.getValue())));
                owner.shapeDelegate().bindValue(EMPTY);BlockBehaviourProxy.INSTANCE.setHasCollision(owner,false);
                for(Object state:entry.getValue())BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.initCache(state);
            }
            for(var entry:prepared.entrySet()){
                var pair=pairs.get(entry.getKey());Object bucketStack=buckets.get(entry.getKey());
                Object nativeItem=Class.forName("net.minecraft.world.item.ItemStack").getMethod("getItem").invoke(bucketStack);
                caches.add(new NativeOilBlockStates(pair,nativeItem,entry.getValue()));
            }
            if(physics!=null)physics.bindPathStates(prepared.values().stream().flatMap(Arrays::stream).toList());
            ready=true;if(physics!=null)physics.enabled(true);
        }catch(ReflectiveOperationException|RuntimeException|Error error){try{restore();}catch(RuntimeException cleanup){error.addSuppressed(cleanup);}throw new IllegalStateException("Cannot bind native world oil CE states",error);}
    }
    private void restore(){
        ready=false;placementEchoes.clear();if(physics!=null)physics.enabled(false);RuntimeException failure=null;
        for(var cache:caches.reversed())try{cache.close();}catch(RuntimeException error){if(failure==null)failure=error;else failure.addSuppressed(error);}
        for(var shape:shapes.reversed())try{if(shape.owner.shapeDelegate().value()==EMPTY){shape.owner.shapeDelegate().bindValue(shape.before);BlockBehaviourProxy.INSTANCE.setHasCollision(shape.owner,shape.collision);for(Object state:shape.states)BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.initCache(state);}}catch(RuntimeException error){if(failure==null)failure=error;else failure.addSuppressed(error);}
        if(failure!=null)throw failure;caches.clear();shapes.clear();
    }
    public synchronized void unload(){restore();}
    @Override public synchronized void close(){closed=true;try(var entityPhysics=physics){restore();}}
}
