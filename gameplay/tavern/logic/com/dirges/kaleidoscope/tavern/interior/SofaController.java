package com.dirges.kaleidoscope.tavern.interior;

import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.seat.SeatConfig;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

/** One cached CE display per visible sofa; no ticker and no per-state waterlogged palette allocation. */
public final class SofaController extends StoolController {
    private final StoolSeats seats;
    private final Key models;
    private final ItemDisplaySlots display;
    private final Map<String,Item> cache=new HashMap<>();
    private long generation=Long.MIN_VALUE;
    private String shown;
    private String paletteItem;
    private final boolean palette;
    public SofaController(BlockEntity entity,StoolSeats seats,SeatConfig seat,Key models,boolean palette){super(entity,seats,seat,null);this.seats=seats;this.models=models;this.palette=palette;paletteItem=entity.blockState.owner().value().id().asString();display=new ItemDisplaySlots(seats.plugin(),entity.pos,1,0);}
    public String itemId(){return paletteItem;}
    private void setItem(String id){if(palette&&SofaPalette.contains(id)&&!id.equals(paletteItem)){paletteItem=id;cache.clear();shown=null;}}
    @Override public void loadCustomDataFromItem(Item item){setItem(item.id().asString());if(blockEntity.isValid()){blockEntity.world.blockEntityChanged(blockEntity.pos);rebuild(blockEntity.blockState);}}
    @Override public void saveCustomData(net.momirealms.craftengine.libraries.nbt.CompoundTag data){data.putString("sofa_item",paletteItem);}
    @Override public void loadCustomData(net.momirealms.craftengine.libraries.nbt.CompoundTag data){setItem(data.getString("sofa_item",paletteItem));}
    private void rebuild(ImmutableBlockState state){
        if(generation!=seats.version()){cache.clear();shown=null;generation=seats.version();}
        Direction facing=state.get(state.<Direction>getProperty("facing"));String connection=state.get(state.<String>getProperty("connection")),frame=facing.name()+"/"+connection;
        if(frame.equals(shown))return;
        String prefix=palette?SofaPalette.modelPrefix(paletteItem):models.asString();
        Item item=cache.computeIfAbsent(connection,value->Item.byId(Key.of(prefix+"/"+value)));
        if(item==null||item.isEmpty()){display.publish(Collections.singletonList(null));shown=null;return;}
        float angle=StoolCollision.rotation(StoolCollision.facingYaw(facing));
        display.publish(List.of(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(item,new Vector3f(1),new Quaternionf().rotateY((float)Math.toRadians(angle)),(byte)0,-1),new Vector3f())));shown=frame;
    }
    @Override public boolean hasElement(){return true;}
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer){consumer.accept(display);}
    @Override public void onLoad(){super.onLoad();display.activate();rebuild(blockEntity.blockState);}
    @Override public void preBlockStateChange(ImmutableBlockState state){super.preBlockStateChange(state);rebuild(state);}
    @Override public void onUnload(){display.deactivate();super.onUnload();}
}
