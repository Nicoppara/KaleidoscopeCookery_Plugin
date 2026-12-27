package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.bukkit.entity.seat.BukkitSeat;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.seat.*;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Bukkit;

/** Stools only sample their current passenger. */
public class StoolController extends BlockEntityController implements SeatOwner {
    private final StoolSeats seats;
    private final SeatConfig config;
    private BukkitSeat<StoolController> seat;
    private org.bukkit.entity.Entity wetSofaSeat;
    private final StoolBody body;
    private final boolean palette;
    private String paletteItem;
    private boolean loaded,removed,busy,occupied;
    private volatile boolean dirty=true;
    private long version=Long.MIN_VALUE;
    public StoolController(BlockEntity entity,StoolSeats seats,SeatConfig config,Key model){this(entity,seats,config,model,false);}
    public StoolController(BlockEntity entity,StoolSeats seats,SeatConfig config,Key model,boolean palette){super(entity);this.seats=seats;this.config=config;this.palette=palette;paletteItem=entity.blockState.owner().value().id().asString();seat=new BukkitSeat<>(this,config);body=model==null?null:new StoolBody(seats.plugin(),entity.pos,model);}
    public String itemId(){return paletteItem;}
    private void paletteItem(String id){if(palette&&SofaPalette.containsStool(id)){paletteItem=id;body.model(Key.of(SofaPalette.stoolModel(id)));dirty=true;updateBody();}}
    @Override public void loadCustomDataFromItem(net.momirealms.craftengine.core.item.Item item){paletteItem(item.id().asString());if(blockEntity.world!=null)blockEntity.world.blockEntityChanged(blockEntity.pos);}
    @Override public void saveCustomData(CompoundTag data){if(palette)data.putString("stool_item",paletteItem);}
    @Override public void loadCustomData(CompoundTag data){paletteItem(data.getString("stool_item",paletteItem));}
    private boolean valid(){return loaded&&!removed&&seats.active()&&!CraftEngine.instance().isReloading()&&blockEntity.world!=null&&blockEntity.isValid()
        &&Bukkit.isOwnedByCurrentRegion((org.bukkit.World)blockEntity.world.world().platformWorld(),blockEntity.pos.x()>>4,blockEntity.pos.z()>>4);}
    public boolean sit(Player player) {
        var actor=(org.bukkit.entity.Player)player.platformPlayer();
        if(!seats.plugin().feature("furniture-seating")||busy||!valid()||!Bukkit.isOwnedByCurrentRegion(actor)||actor.getWorld()!=blockEntity.world.world().platformWorld())return false;
        var existing=wetSofaSeat==null?seat.getSeatEntity():wetSofaSeat;
        if(wetSofaSeat!=null) {
            if(Bukkit.isOwnedByCurrentRegion(wetSofaSeat)&&wetSofaSeat.isValid()&&!wetSofaSeat.getPassengers().isEmpty())return false;
            destroyWetSofaSeat();existing=null;
        }
        if(existing!=null) {
            if(!Bukkit.isOwnedByCurrentRegion(existing)){var old=seat;seat=new BukkitSeat<>(this,config);seats.destroy(old);}
            else if(seat.isOccupied())return false;
        }
        var state=blockEntity.blockState;
        var property=state.<Direction>getProperty("facing");
        Direction facing=property == null ? Direction.valueOf(actor.getFacing().name()) : state.get(property);
        int yaw=switch(facing){case EAST->90;case SOUTH->180;case WEST->270;default->0;};
        busy=true;
        try {
            boolean nativeWet=this instanceof SofaController&&state.get(state.<Boolean>getProperty("waterlogged"))
                    &&config.position().x==0&&config.position().z==0&&Float.compare(config.position().y,-.05f)==0
                    &&!config.limitPlayerRotation()&&Float.isNaN(config.forcePlayerRotation());
            org.bukkit.entity.Entity entity;
            if(nativeWet) {
                wetSofaSeat=WetSofaSeat.mount(actor,blockEntity.pos.x()+.5,blockEntity.pos.y(),blockEntity.pos.z()+.5,
                        org.bukkit.Location.normalizeYaw(yaw+config.yRot()),config.position().y);
                entity=wetSofaSeat;
            } else {
                boolean mounted=seat.spawnSeat(player,new WorldPosition(blockEntity.world.world(),blockEntity.pos.x()+.5,blockEntity.pos.y(),blockEntity.pos.z()+.5,0,yaw));
                if(!mounted)return false;
                entity=seat.getSeatEntity();
            }
            if(!valid()||blockEntity.blockState!=state||entity==null||!Bukkit.isOwnedByCurrentRegion(entity)
                    ||!Bukkit.isOwnedByCurrentRegion(actor)||!entity.isValid()||actor.getVehicle()!=entity||!seats.track(entity,()->dirty=true)) {
                if(nativeWet)destroyWetSofaSeat();else seats.destroy(seat);return false;
            }
            occupied=true;dirty=true;
        } finally {busy=false;}
        updateBody();return true;
    }
    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world,ImmutableBlockState state){return body==null?null:createTickerHelper((BlockEntityTicker<StoolController>)(level,pos,block,value)->value.updateBody());}
    private void updateBody() {
        if(body==null||!dirty&&!occupied&&version==seats.version()||!valid()||busy)return;
        dirty=false;version=seats.version();
        Direction facing=blockEntity.blockState.get(blockEntity.blockState.<Direction>getProperty("facing"));float yaw=StoolCollision.facingYaw(facing);
        if(occupied) {
            var entity=seat.getSeatEntity();
            if(entity!=null&&Bukkit.isOwnedByCurrentRegion(entity)&&entity.isValid()) {
                var passengers=entity.getPassengers();
                if(!passengers.isEmpty()&&passengers.getFirst() instanceof org.bukkit.entity.LivingEntity actor&&Bukkit.isOwnedByCurrentRegion(actor)) {
                    float current=actor.getBodyYaw();if(Float.isFinite(current))yaw=current;
                } else occupied=false;
            } else {occupied=false;var old=seat;seat=new BukkitSeat<>(this,config);seats.destroy(old);}
        }
        body.update(yaw,version);
    }
    @Override public boolean hasElement(){return body!=null;}
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer){if(body!=null)consumer.accept(body.display);}
    @Override public void preBlockStateChange(ImmutableBlockState state){dirty=true;}
    @Override public void saveSeatEntityData(CompoundTag data){data.putString("type","kaleidoscope_tavern:stool");}
    @Override public void onLoad(){loaded=true;dirty=true;if(body!=null){body.display.activate();updateBody();}}
    private void destroyWetSofaSeat(){
        var entity=wetSofaSeat;wetSofaSeat=null;if(entity!=null)seats.destroy(entity);
    }
    @Override public void onUnload(){loaded=false;occupied=false;destroyWetSofaSeat();seats.destroy(seat);if(body!=null)body.display.deactivate();}
    @Override public void onRemove(){removed=true;onUnload();}
}
