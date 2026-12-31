package com.dirges.kaleidoscope.tavern.interior;

import com.dirges.kaleidoscope.runtime.compat.CraftEnginePackets;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.bukkit.entity.furniture.element.*;
import net.momirealms.craftengine.bukkit.entity.seat.BukkitSeat;
import net.momirealms.craftengine.core.entity.culling.ViewRangeCullable;
import net.momirealms.craftengine.core.entity.furniture.*;
import net.momirealms.craftengine.core.entity.furniture.behavior.*;
import net.momirealms.craftengine.core.entity.furniture.element.FurnitureElement;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import com.dirges.kaleidoscope.runtime.block.entity.render.CompatibleFurnitureTicker;
import net.momirealms.craftengine.core.entity.furniture.tick.FurnitureTicker;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.entity.seat.*;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Furniture seats keep colour, swivel and adjacent sofa connections without block-state carriers. */
public final class SeatFurniture implements Listener,AutoCloseable {
    private record Cell(UUID world,int x,int y,int z){
        static Cell at(Location p){return new Cell(p.getWorld().getUID(),p.getBlockX(),p.getBlockY(),p.getBlockZ());}
        Cell relative(Direction d){return new Cell(world,x+d.stepX(),y+d.stepY(),z+d.stepZ());}
    }
    private record NeighborSnapshot(Direction facing,String connection){ }
    private final KaleidoscopeTavernPlugin plugin;
    private final StoolSeats seats;
    private final Map<Cell,Set<Chair>> sofas=new ConcurrentHashMap<>();
    private final Set<Chair> all=ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    public SeatFurniture(KaleidoscopeTavernPlugin plugin,StoolSeats seats){this.plugin=plugin;this.seats=seats;}
    public FurnitureBehaviorTemplate template(FurnitureDefinition definition,ConfigSection config){
        boolean sofa=config.getBoolean("sofa",false);
        boolean swivel = !sofa && config.getBoolean("swivel", true);
        var seat=SeatConfig.fromConfig(config.getNonNullValue("seat","map"));
        return new FurnitureBehaviorTemplate(definition){@Override public FurnitureController createController(Furniture furniture){return new Chair(furniture,sofa,swivel,seat);}};
    }
    private boolean active(){return !closed&&seats.active()&&!CraftEngine.instance().isReloading();}
    private void changed(Cell at){
        for(var direction:new Direction[]{Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST}){
            var nearby=sofas.get(at.relative(direction));if(nearby!=null)for(var chair:nearby)chair.requestConnect();
        }
    }
    private SofaRules.Neighbor neighbor(Cell at){
        var nearby=sofas.get(at);if(nearby==null)return null;
        for(var chair:nearby){var snap=chair.snapshot;if(chair.present&&snap!=null)return new SofaRules.Neighbor(snap.facing,snap.connection);}
        return null;
    }
    public final class Chair extends FurnitureController implements SeatOwner {
        private final boolean sofa, swivel;
        private final SeatConfig config;
        private BukkitSeat<Chair> seat;
        private final AtomicBoolean connectQueued=new AtomicBoolean();
        private volatile boolean present;
        private volatile NeighborSnapshot snapshot;
        private Cell cell;
        private Body body;
        private float bodyYaw=Float.NaN;
        private long modelGeneration=Long.MIN_VALUE;
        private String modelId;
        Chair(Furniture furniture,boolean sofa,boolean swivel,SeatConfig config){super(furniture);this.sofa=sofa;this.swivel=swivel;this.config=config;seat=new BukkitSeat<>(this,config);}
        private Location location(){return ((BukkitFurniture)furniture).location();}
        private Entity entity(){return (Entity)furniture.metaDataEntity.platformEntity();}
        private boolean owned(){return present&&active()&&furniture.isValid()&&Bukkit.isOwnedByCurrentRegion(entity());}
        private Direction facing(){return SofaRules.furnitureFacing(furniture.position().yRot);}
        private String itemId(){var item=furniture.sourceItem();return item==null?furniture.id().asString():item.id().asString();}
        @Override public void onLoad(){
            if(closed)return;present=true;cell=Cell.at(location());all.add(this);
            String variant=furniture.currentVariant().name();
            snapshot=new NeighborSnapshot(facing(),sofa && !"ground".equals(variant)?variant:"single");
            if(sofa){sofas.computeIfAbsent(cell,k->ConcurrentHashMap.newKeySet()).add(this);requestConnect();changed(cell);}
            updateBody(false);
        }
        @Override public void onPlace(Player player){if(sofa)requestConnect();}
        @Override public void onUnload(){
            present=false;all.remove(this);seats.destroy(seat);
            if(sofa&&cell!=null){sofas.computeIfPresent(cell,(k,set)->{set.remove(this);return set.isEmpty()?null:set;});changed(cell);}
        }
        @Override public void loadCustomDataFromItem(Item item){updateBody(true);}
        @Override public void preRemove(Player player){onUnload();}
        @Override public void onVariantChange(FurnitureVariant previous){
            if(!sofa)return;snapshot=new NeighborSnapshot(facing(),furniture.currentVariant().name());if(present&&cell!=null)changed(cell);
        }
        // CraftEngine 26.12 release invokes onVariantLoad for persisted furniture variants.
        public void onVariantLoad(){
            if(!sofa)return;snapshot=new NeighborSnapshot(facing(),furniture.currentVariant().name());if(present&&cell!=null)changed(cell);
        }
        private void requestConnect(){
            if(!sofa||!present||!active()||!connectQueued.compareAndSet(false,true))return;
            long activation=plugin.activation(),generation=plugin.contentGeneration();
            try{var task=net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(entity()).run(plugin,t->{
                connectQueued.set(false);if(!owned()||plugin.activation()!=activation||plugin.contentGeneration()!=generation)return;
                Direction direction=facing();String next=SofaRules.connection(direction,neighbor(cell.relative(direction.clockWise())),neighbor(cell.relative(direction.counterClockWise())),neighbor(cell.relative(direction)));
                if(!next.equals(furniture.currentVariant().name())&&furniture.setVariant(next,true))furniture.setUnsaved();
            },()->connectQueued.set(false));if(task==null)connectQueued.set(false);}
            catch(RuntimeException error){connectQueued.set(false);if(active())throw error;}
        }
        @Override public InteractionResult useOnFurniture(FurnitureHitBox box,InteractEntityContext context){
            if(!plugin.feature("furniture-seating")||context.getPlayer()==null||context.getHand()!=InteractionHand.MAIN_HAND||!owned())return InteractionResult.PASS;
            Player player=context.getPlayer();var actor=(org.bukkit.entity.Player)player.platformPlayer();
            if(!Bukkit.isOwnedByCurrentRegion(actor)||actor.getGameMode()==org.bukkit.GameMode.SPECTATOR||actor.getWorld()!=location().getWorld()||context.isSecondaryUseActive())return InteractionResult.PASS;
            if(!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(actor,net.kaleidoscope.lib.api.protection.ProtectionService.Action.SIT,location())||!owned())return InteractionResult.FAIL;
            var old=seat.getSeatEntity();if(old!=null&&Bukkit.isOwnedByCurrentRegion(old)&&old.isValid()&&seat.isOccupied())return InteractionResult.PASS;
            if(old!=null){seats.destroy(seat);seat=new BukkitSeat<>(this,config);}
            var at=location();
            if(!seat.spawnSeat(player,new WorldPosition(furniture.world(),at.getX(),at.getY(),at.getZ(),0,at.getYaw())))return InteractionResult.PASS;
            var passenger=seat.getSeatEntity();
            if(!owned()||passenger==null||actor.getVehicle()!=passenger||!seats.track(passenger,()->{})){seats.destroy(seat);return InteractionResult.FAIL;}
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        @Override public void saveSeatEntityData(CompoundTag data){data.putString("type","kaleidoscope_tavern:furniture_seat");}
        @Override public Item getItemToPickup(Player player,FurnitureHitBox box){Item item=furniture.sourceItem();if(item==null)item=furniture.buildNewFurnitureItem();return item==null?null:item.copyWithCount(1);}
        @Override public void gatherElements(Consumer<FurnitureElement> consumer){
            if(swivel){
                if(body==null){
                    body=new Body(furniture);bodyYaw=furniture.position().yRot;modelId=SofaPalette.stoolModel(itemId());
                    modelGeneration=plugin.contentGeneration();body.rebuild(modelId,0);
                }
                consumer.accept(body);
            }
        }
        @Override public <T extends FurnitureController> FurnitureTicker<T> createFurnitureTicker(){return !swivel ? null : (CompatibleFurnitureTicker<T>) () -> updateBody(true);}
        private void updateBody(boolean tick){
            if(!swivel||!owned())return;
            float yaw=location().getYaw();var passenger=seat.getSeatEntity();
            if(passenger!=null&&Bukkit.isOwnedByCurrentRegion(passenger)&&passenger.isValid()){
                var riders=passenger.getPassengers();
                if(!riders.isEmpty()&&riders.getFirst() instanceof LivingEntity living&&Bukkit.isOwnedByCurrentRegion(living)){
                    float riderYaw=living.getBodyYaw();if(Float.isFinite(riderYaw))yaw=riderYaw;
                }
            }
            String id=SofaPalette.stoolModel(itemId());
            if(body!=null&&(yaw!=bodyYaw||modelGeneration!=plugin.contentGeneration()||!id.equals(modelId))){
                bodyYaw=yaw;modelGeneration=plugin.contentGeneration();modelId=id;body.rebuild(id,yaw-location().getYaw());if(tick)furniture.refreshElements();
            }
        }
        private final class Body implements FurnitureElement,ViewRangeCullable {
            private final Furniture owner;private volatile ItemDisplayFurnitureElement element;
            Body(Furniture owner){this.owner=owner;}
            void rebuild(String id,float yaw){
                var config=(ItemDisplayFurnitureElementConfig)ItemDisplayFurnitureElementConfig.FACTORY.create(ConfigSection.ofRoot(Map.of("item",id,"display_transform","NONE","translation","0,0.5,0","yaw",yaw)));
                var old=element;element=old==null?config.create(owner,config.getPos(owner)):config.transform(owner,old,config.getPos(owner));
            }
            @Override public void gatherInteractableEntityId(java.util.function.IntConsumer collector){ }
            @Override public void show(Player player){var e=element;if(e!=null)e.show(player);}
            @Override public void hide(Player player){var e=element;if(e!=null)e.hide(player);}
            @Override public void update(Player player){var e=element;if(e!=null){var p=e.position;CraftEnginePackets.send(player, net.momirealms.craftengine.bukkit.util.EntityUtils.createUpdatePosPacket(e.entityId,p.x,p.y,p.z,p.yRot,p.xRot,false));e.update(player);}}
            @Override public void setCulled(Player player,boolean culled){var e=element;if(e!=null)e.setCulled(player,culled);}
        }
    }
    @Override public void close(){closed=true;for(var chair:List.copyOf(all))chair.onUnload();sofas.clear();all.clear();HandlerList.unregisterAll(this);}
}
