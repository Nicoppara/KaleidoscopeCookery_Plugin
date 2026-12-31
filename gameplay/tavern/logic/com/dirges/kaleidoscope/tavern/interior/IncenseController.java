package com.dirges.kaleidoscope.tavern.interior;

import com.dirges.kaleidoscope.runtime.effect.EffectEntities;
import com.dirges.kaleidoscope.runtime.block.entity.render.FunctionalBlockModel;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.damage.*;
import org.bukkit.entity.*;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/** Open blocks pulse on source world time; cross-region targets use the existing owned entity visitor. */
public final class IncenseController extends BlockEntityController {
    private static final class Native {
        static final Class<?> LIVING=type();
        static final Tag<EntityType> UNDEAD=Objects.requireNonNull(Bukkit.getTag(Tag.REGISTRY_ENTITY_TYPES,NamespacedKey.minecraft("undead"),EntityType.class),"Missing vanilla undead tag");
        private static Class<?> type(){try{return Class.forName("net.minecraft.world.entity.LivingEntity");}catch(ClassNotFoundException error){throw new ExceptionInInitializerError(error);}}
    }
    private final KaleidoscopeTavernPlugin plugin;
    private final IncenseParticles particles;
    private final FunctionalBlockModel model;
    private Direction facing;
    private final Particle large;
    private final double offset,range;
    private final AtomicBoolean querying=new AtomicBoolean(),reported=new AtomicBoolean();
    private volatile boolean loaded,open;
    private volatile long revision;
    private long previous=Long.MIN_VALUE;
    public IncenseController(BlockEntity entity,KaleidoscopeTavernPlugin plugin,IncenseParticles particles,Particle large,double offset,double range){super(entity);this.plugin=plugin;this.particles=particles;this.large=large;this.offset=offset;this.range=range;model=new FunctionalBlockModel(plugin,entity.pos);facing=entity.blockState.get(entity.blockState.<Direction>getProperty("facing"),Direction.NORTH);}
    public void facing(Direction value){if(value==null||!value.axis().isHorizontal())return;facing=value;if(blockEntity.world!=null){blockEntity.world.blockEntityChanged(blockEntity.pos);if(loaded)render(blockEntity.blockState);}}
    @Override public void saveCustomData(CompoundTag data){data.putString("incense_facing",facing.name());}
    @Override public void loadCustomData(CompoundTag data){try{var value=Direction.valueOf(data.getString("incense_facing",facing.name()));if(value.axis().isHorizontal())facing=value;}catch(IllegalArgumentException ignored){facing=Direction.NORTH;}}
    @Override public boolean hasElement(){return blockEntity.blockState.getProperty("facing")==null;}
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer){if(hasElement())consumer.accept(model.display);}
    private void render(ImmutableBlockState state){if(state.getProperty("facing")!=null)return;String name=state.owner().value().id().value();model.update("show:kaleidoscope_tavern/incense/"+name+(state.get(state.<Boolean>getProperty("open"))?"/open":"/closed"),switch(facing){case EAST->90;case SOUTH->180;case WEST->270;default->0;});}
    public static void validate(){Objects.requireNonNull(Native.LIVING);Objects.requireNonNull(Native.UNDEAD);}
    private World world(){return (World)blockEntity.world.world().platformWorld();}
    private boolean owned(){return loaded&&particles.active()&&blockEntity.world!=null&&blockEntity.isValid()&&!CraftEngine.instance().isReloading()&&Bukkit.isOwnedByCurrentRegion(world(),blockEntity.pos.x()>>4,blockEntity.pos.z()>>4)&&blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos,false)==blockEntity;}
    private boolean live(long version,long generation,long activation){return loaded&&open&&revision==version&&particles.active()&&plugin.contentGeneration()==generation&&plugin.activation()==activation&&!CraftEngine.instance().isReloading();}
    private void publish(ImmutableBlockState state){open=state.get(state.<Boolean>getProperty("open"));revision++;if(loaded&&blockEntity.world!=null){render(state);particles.update(blockEntity.world.world().uuid(),blockEntity.pos,this,open,state.owner().value().id().value(),large,offset,range);}}
    @Override public void onLoad(){loaded=true;if(hasElement())model.display.activate();else model.display.deactivate();publish(blockEntity.blockState);}
    @Override public void preBlockStateChange(ImmutableBlockState state){publish(state);}
    @Override public void onUnload(){loaded=false;revision++;model.display.deactivate();if(blockEntity.world!=null)particles.remove(blockEntity.world.world().uuid(),blockEntity.pos,this);}
    @Override public void onRemove(){onUnload();}
    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world,ImmutableBlockState state){return state.get(state.<Boolean>getProperty("open"))?createTickerHelper((BlockEntityTicker<IncenseController>)(level,pos,block,value)->value.tick()):null;}
    private void tick(){
        if(!owned()||!open)return;long time=world().getGameTime();if(!IncenseBurnCycle.due(time,previous)||!querying.compareAndSet(false,true))return;previous=time;
        long version=revision,generation=plugin.contentGeneration(),activation=plugin.activation();World world=world();var pos=blockEntity.pos;var area=IncenseBurnCycle.area(pos.x(),pos.y(),pos.z());
        try{
            var magic=DamageSource.builder(DamageType.MAGIC).build();
            EffectEntities.visit(plugin,new Location(world,pos.x()+.5,pos.y()+.5,pos.z()+.5),area,Native.LIVING,LivingEntity.class,()->live(version,generation,activation),target->{
                if(target.isDead()||!Native.UNDEAD.isTagged(target.getType()))return;
                target.damage(1,magic);
                if(live(version,generation,activation)&&Bukkit.isOwnedByCurrentRegion(target)&&target.isValid()&&!target.isDead()&&target.getWorld()==world&&area.overlaps(target.getBoundingBox())&&target instanceof ZombieVillager zombie&&zombie.getHealth()<=1)zombie.setConversionTime(IncenseBurnCycle.CURE_TICKS);
            }).whenComplete((ignored,error)->{querying.set(false);if(error!=null)report(error);});
        }catch(RuntimeException|LinkageError error){querying.set(false);report(error);}
    }
    private void report(Throwable error){if(particles.active()&&reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Incense undead pulse failed",error);}
}
