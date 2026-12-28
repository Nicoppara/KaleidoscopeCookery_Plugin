package com.dirges.kaleidoscope.tavern.interior;

import com.dirges.kaleidoscope.runtime.effect.EffectEntities;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.entity.furniture.*;
import net.momirealms.craftengine.core.entity.furniture.behavior.*;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import com.dirges.kaleidoscope.runtime.block.entity.render.CompatibleFurnitureTicker;
import net.momirealms.craftengine.core.entity.furniture.tick.FurnitureTicker;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.damage.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** CE owns persistence, rendering and ticking; no native block is placed for incense. */
public final class IncenseFurniture implements Listener, AutoCloseable {
    private record Cell(UUID world,int x,int y,int z) {
        static Cell at(Location p){return new Cell(p.getWorld().getUID(),p.getBlockX(),p.getBlockY(),p.getBlockZ());}
    }
    private record Style(Particle particle,double offset,double range) { }
    private final KaleidoscopeTavernPlugin plugin;
    private final Map<Cell,Set<Burner>> loaded=new ConcurrentHashMap<>();
    private final ThreadLocal<Boolean> firingPowerEvent=ThreadLocal.withInitial(()->false);
    private volatile boolean closed;
    public IncenseFurniture(KaleidoscopeTavernPlugin plugin){this.plugin=plugin;}
    public FurnitureBehaviorTemplate template(FurnitureDefinition definition,ConfigSection config) {
        String name=config.getString("native_large_particle","");
        Particle particle=name.isEmpty()?null:Particle.valueOf(name.toUpperCase(Locale.ROOT));
        double offset=config.getDouble("large_y_offset",-2),range=config.getDouble("large_y_range",16);
        if(!Double.isFinite(offset)||!Double.isFinite(range)||Math.abs(offset)>64||range<=0||range>64
                ||particle!=null&&particle.getDataType()!=Void.class)throw new IllegalArgumentException("Invalid incense particle settings");
        var style=new Style(particle,offset,range);
        return new FurnitureBehaviorTemplate(definition){@Override public FurnitureController createController(Furniture furniture){return new Burner(furniture,style);}};
    }
    private boolean active(){return !closed&&plugin.isEnabled()&&!CraftEngine.instance().isReloading();}
    private void changed(Block block) {
        if(!active()||loaded.isEmpty())return;
        var p=Cell.at(block.getLocation());
        // Power may reach the incense through an adjacent solid conductor.
        for(int x=-2;x<=2;x++)for(int y=-2;y<=2;y++)for(int z=-2;z<=2;z++){
            if(Math.abs(x)+Math.abs(y)+Math.abs(z)>2)continue;
            var at=loaded.get(new Cell(p.world,p.x+x,p.y+y,p.z+z));
            if(at!=null)for(var burner:at)burner.requestPowerCheck();
        }
    }
    @EventHandler(priority=EventPriority.MONITOR) public void redstone(BlockRedstoneEvent e){if(!firingPowerEvent.get())changed(e.getBlock());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void physics(BlockPhysicsEvent e){changed(e.getBlock());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void place(BlockPlaceEvent e){changed(e.getBlock());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void breakBlock(BlockBreakEvent e){changed(e.getBlock());}

    public final class Burner extends FurnitureController {
        private final Style style;
        private final AtomicBoolean queued=new AtomicBoolean(),querying=new AtomicBoolean(),reported=new AtomicBoolean();
        private volatile boolean present,open;
        private boolean powered;
        private volatile long revision;
        private long previous=Long.MIN_VALUE;
        private Cell cell;
        Burner(Furniture furniture,Style style){super(furniture);this.style=style;}
        private Entity entity(){return (Entity)furniture.metaDataEntity.platformEntity();}
        private Location location(){return ((BukkitFurniture)furniture).location();}
        private boolean owned(){return present&&active()&&furniture.isValid()&&Bukkit.isOwnedByCurrentRegion(entity())&&Bukkit.isOwnedByCurrentRegion(location());}
        private BlockPos position(){var p=location();return new BlockPos(p.getBlockX(),p.getBlockY(),p.getBlockZ());}
        @Override public void onLoad(){
            if(closed)return;present=true;cell=Cell.at(location());
            loaded.computeIfAbsent(cell,key->ConcurrentHashMap.newKeySet()).add(this);
            open=furniture.currentVariant().name().equals("open");publish();requestPowerCheck();
        }
        @Override public void onPlace(net.momirealms.craftengine.core.entity.player.Player player){requestPowerCheck();}
        @Override public void onUnload(){
            present=false;revision++;
            if(cell!=null){loaded.computeIfPresent(cell,(key,values)->{values.remove(this);return values.isEmpty()?null:values;});
                plugin.incenseParticles().remove(cell.world,new BlockPos(cell.x,cell.y,cell.z),this);}
        }
        @Override public void preRemove(net.momirealms.craftengine.core.entity.player.Player player){onUnload();}
        @Override public void loadCustomData(CompoundTag data){powered=data.getBoolean("incense_powered",false);}
        @Override public void saveCustomData(CompoundTag data){data.putBoolean("incense_powered",powered);}
        @Override public void onVariantChange(FurnitureVariant previous){open=furniture.currentVariant().name().equals("open");revision++;if(present)publish();}
        // CraftEngine 26.12 release invokes onVariantLoad for persisted furniture variants.
        public void onVariantLoad(){open=furniture.currentVariant().name().equals("open");revision++;if(present)publish();}
        private Particle ambient() {
            if (style.particle != null) return style.particle;
            return switch (furniture.id().value()) {
                case "snow_incense" -> Particle.SNOWFLAKE;
                case "firefly_incense" -> Particle.GLOW;
                case "catnip_incense" -> Particle.HAPPY_VILLAGER;
                case "butterfly_incense" -> Particle.END_ROD;
                case "pine_incense" -> Particle.SPORE_BLOSSOM_AIR;
                default -> Particle.WAX_ON;
            };
        }
        private void publish(){
            if(!present||cell==null)return;
            plugin.incenseParticles().update(cell.world,new BlockPos(cell.x,cell.y,cell.z),this,open,ambient(),style.offset,style.range);
        }
        private boolean mode(IncenseBurnCycle.Mode next){
            if(!owned())return false;
            if(open!=next.open()&&!furniture.setVariant(next.open()?"open":"ground",true))return false;
            open=next.open();powered=next.powered();revision++;furniture.setUnsaved();publish();return true;
        }
        private void requestPowerCheck(){
            if(!present||!active()||!queued.compareAndSet(false,true))return;
            long activation=plugin.activation();
            try{var task=net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(entity()).run(plugin,ignored->{
                queued.set(false);if(owned()&&plugin.activation()==activation)checkPower();
            },()->queued.set(false));if(task==null)queued.set(false);}
            catch(RuntimeException error){queued.set(false);if(active())throw error;}
        }
        private void checkPower(){
            var block=location().getBlock();boolean signal=block.isBlockPowered()||block.isBlockIndirectlyPowered();
            if(signal==powered)return;
            long before=revision;var event=new BlockRedstoneEvent(block,powered?15:0,signal?15:0);
            firingPowerEvent.set(true);try{event.callEvent();}finally{firingPowerEvent.remove();}
            if(!owned()||revision!=before)return;
            var next=IncenseBurnCycle.Mode.of(open,powered).power(event.getNewCurrent()>0);
            boolean toggled=open!=next.open();if(mode(next)&&toggled)sound();
        }
        private void sound(){location().getWorld().playSound(location(),open?"minecraft:block.stone_button.click_on":"minecraft:block.stone_button.click_off",SoundCategory.BLOCKS,1,1);}
        @Override public InteractionResult useOnFurniture(FurnitureHitBox hitbox,InteractEntityContext context){
            if(context.getPlayer()==null||context.getHand()!=InteractionHand.MAIN_HAND||!owned())return InteractionResult.PASS;
            var player=(Player)context.getPlayer().platformPlayer();
            if(!Bukkit.isOwnedByCurrentRegion(player)||player.getGameMode()==GameMode.SPECTATOR||player.getWorld()!=location().getWorld())return InteractionResult.FAIL;
            long before=revision;
            if(!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,location())
                    ||!owned()||revision!=before)return InteractionResult.FAIL;
            if(mode(IncenseBurnCycle.Mode.of(open,powered).toggle()))sound();
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        @Override public Item getItemToPickup(net.momirealms.craftengine.core.entity.player.Player player,FurnitureHitBox hitbox){
            Item item=furniture.sourceItem();if(item==null)item=furniture.buildNewFurnitureItem();return item==null?null:item.copyWithCount(1);
        }
        @Override public <T extends FurnitureController> FurnitureTicker<T> createFurnitureTicker(){return (CompatibleFurnitureTicker<T>) this::tick;}
        private boolean live(long version,long generation,long activation){return present&&open&&revision==version&&active()&&plugin.contentGeneration()==generation&&plugin.activation()==activation;}
        private void tick(){
            if(!owned()||!open)return;var at=location();long time=at.getWorld().getGameTime();
            if(!IncenseBurnCycle.due(time,previous)||!querying.compareAndSet(false,true))return;previous=time;
            long version=revision,generation=plugin.contentGeneration(),activation=plugin.activation();var pos=position();var world=at.getWorld();var area=IncenseBurnCycle.area(pos.x(),pos.y(),pos.z());
            try{
                var undead=Objects.requireNonNull(Bukkit.getTag(Tag.REGISTRY_ENTITY_TYPES,NamespacedKey.minecraft("undead"),EntityType.class));
                var magic=DamageSource.builder(DamageType.MAGIC).build();
                EffectEntities.visit(plugin,at,area,NativeType.LIVING,LivingEntity.class,()->live(version,generation,activation),target->{
                    if(target.isDead()||!undead.isTagged(target.getType()))return;target.damage(1,magic);
                    if(live(version,generation,activation)&&Bukkit.isOwnedByCurrentRegion(target)&&target.isValid()&&!target.isDead()&&target.getWorld()==world&&area.overlaps(target.getBoundingBox())
                            &&target instanceof ZombieVillager zombie&&zombie.getHealth()<=1)zombie.setConversionTime(IncenseBurnCycle.CURE_TICKS);
                }).whenComplete((ignored,error)->{querying.set(false);if(error!=null)report(error);});
            }catch(RuntimeException|LinkageError error){querying.set(false);report(error);}
        }
        private void report(Throwable error){if(active()&&reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Incense furniture pulse failed",error);}
    }
    private static final class NativeType {
        static final Class<?> LIVING=type();
        private static Class<?> type(){try{return Class.forName("net.minecraft.world.entity.LivingEntity");}catch(ClassNotFoundException error){throw new ExceptionInInitializerError(error);}}
    }
    @Override public void close(){closed=true;for(var values:List.copyOf(loaded.values()))for(var burner:List.copyOf(values))burner.onUnload();loaded.clear();HandlerList.unregisterAll(this);}
}
