package com.dirges.kaleidoscope.tavern.vineyard;

import com.dirges.kaleidoscope.runtime.block.entity.render.FunctionalBlockModel;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import org.bukkit.Location;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Position-owned grape appearance and growth data; never shared between block states. */
public final class GrapeData extends BlockEntityController {
    public record DropSnapshot(boolean trellis, Strain strain, int age) { }
    private record Position(UUID world, int x, int y, int z) {
        static Position of(Location location) {
            return new Position(location.getWorld().getUID(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
        }
    }
    private static final class PendingDrop {
        final DropSnapshot snapshot;
        PendingDrop(DropSnapshot snapshot) { this.snapshot=snapshot; }
    }
    private static final Map<Position, PendingDrop> REMOVED_DROPS = new ConcurrentHashMap<>();
    public static DropSnapshot claimRemovedDrop(Location location) {
        var pending=REMOVED_DROPS.remove(Position.of(location));return pending==null?null:pending.snapshot;
    }
    public static void clearPendingDrops() { REMOVED_DROPS.clear(); }
    public enum Strain {
        NONE("trellis", ""), NORMAL("grapevine_trellis", "grape"),
        ICE("ice_grapevine_trellis", "ice_grape"), GOLD("gold_grapevine_trellis", "gold_grape");
        public Strain inherited(Strain support){return support==NONE?this:support;}
        public final String model, fruit;
        Strain(String model,String fruit){this.model=model;this.fruit=fruit;}
        public static Strain parse(String value){try{return valueOf(value);}catch(IllegalArgumentException ignored){return NONE;}}
    }
    private final FunctionalBlockModel model;
    private final KaleidoscopeTavernPlugin plugin;
    private final boolean trellis, fruit;
    private Strain strain;
    private int age;
    private boolean waxed, loaded;
    public GrapeData(BlockEntity entity,KaleidoscopeTavernPlugin plugin){
        super(entity);this.plugin=plugin;String id=entity.blockState.owner().value().id().value();
        trellis=id.equals("grapevine_trellis");fruit=id.equals("grape_crop");
        strain=fruit?Strain.NORMAL:Strain.NONE;model=trellis||fruit?new FunctionalBlockModel(plugin,entity.pos):null;
    }
    public Strain strain(){return strain;}
    public int age(){return age;}
    public boolean waxed(){return waxed;}
    public DropSnapshot dropSnapshot(){return new DropSnapshot(trellis,strain,age);}
    public void update(Strain value,int nextAge,boolean nextWaxed){
        boolean supported=trellis&&strain!=Strain.NONE&&age==3;
        strain=fruit&&value==Strain.NONE?Strain.NORMAL:value;age=Math.clamp(nextAge,0,trellis?3:fruit?5:25);waxed=nextWaxed;changed();
        // Growth and pruning now change entity data rather than a native block state.
        // Publish the equivalent shape update so hanging fruit rechecks its support.
        if(trellis&&supported!=(strain!=Strain.NONE&&age==3)&&loaded&&blockEntity.world!=null)
            BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.updateNeighbourShapes(blockEntity.blockState.customBlockState().minecraftState(),
                    blockEntity.world.world.minecraftWorld(),LocationUtils.toBlockPos(blockEntity.pos),UpdateFlags.UPDATE_ALL,512);
    }
    static boolean canHarvest(boolean fruit, boolean loaded, int age, Strain strain) {
        return fruit && loaded && age == 5 && strain != Strain.NONE;
    }
    public boolean harvestOnce() {
        if (!canHarvest(fruit,loaded,age,strain)) return false;
        age(0);
        return true;
    }
    public void age(int value){update(strain,value,waxed);}
    public void waxed(boolean value){update(strain,age,value);}
    private void changed(){if(blockEntity.world!=null)blockEntity.world.blockEntityChanged(blockEntity.pos);if(loaded)render(blockEntity.blockState);}
    @Override public void saveCustomData(CompoundTag tag){tag.putInt("grape_data_version",1);tag.putString("grape_strain",strain.name());tag.putInt("grape_age",age);tag.putBoolean("grape_waxed",waxed);}
    @Override public void loadCustomData(CompoundTag tag){strain=Strain.parse(tag.getString("grape_strain",fruit?"NORMAL":"NONE"));if(fruit&&strain==Strain.NONE)strain=Strain.NORMAL;age=Math.clamp(tag.getInt("grape_age",0),0,trellis?3:fruit?5:25);waxed=tag.getBoolean("grape_waxed",false);if(loaded)render(blockEntity.blockState);}
    @Override public boolean hasElement(){return trellis||fruit;}
    @Override public void gatherElements(Consumer<BlockEntityElement> consumer){if(hasElement())consumer.accept(model.display);}
    private void render(ImmutableBlockState state){
        if(trellis){String shape=state.get(state.<String>getProperty("type"));if(!shape.equals("single")&&strain!=Strain.NONE)age=3;
            model.update("show:kaleidoscope_tavern/plant/"+strain.model+"/"+shape+(shape.equals("single")&&strain!=Strain.NONE?"_stage"+age:""),0);
        }else if(fruit){String name=strain==Strain.ICE?"ice_grape_crop":strain==Strain.GOLD?"gold_grape_crop":"grape_crop";model.update("show:kaleidoscope_tavern/plant/"+name+"/stage"+age,0);}
    }
    @Override public void onLoad(){
        if(fruit && blockEntity.world!=null)
            com.dirges.kaleidoscope.tavern.vineyard.GrapeCropBehavior.syncFruit(
                    blockEntity.world.world.minecraftWorld(),LocationUtils.toBlockPos(blockEntity.pos),this);
        loaded=true;if(hasElement()){model.display.activate();render(blockEntity.blockState);}}
    @Override public void preBlockStateChange(ImmutableBlockState next){if(loaded)render(next);}
    @Override public void onUnload(){loaded=false;if(model!=null)model.display.deactivate();}
    @Override public void onRemove(){
        try {
            // Native player destruction removes the CE entity before it evaluates loot.
            // Keep only value data, for one region tick; creative/no-drop removals expire too.
            if ((trellis||fruit)&&plugin.isEnabled()&&blockEntity.world!=null) {
                var at=new Location((org.bukkit.World)blockEntity.world.world.platformWorld(),blockEntity.pos.x(),blockEntity.pos.y(),blockEntity.pos.z());
                var key=Position.of(at);var drop=new PendingDrop(dropSnapshot());REMOVED_DROPS.put(key,drop);
                try {
                    var task=ModuleTasks.region().runDelayed(plugin,at,ignored->REMOVED_DROPS.remove(key,drop),1);
                    if(task==null)REMOVED_DROPS.remove(key,drop);
                } catch(RuntimeException failure) { REMOVED_DROPS.remove(key,drop);throw failure; }
            }
        } finally { onUnload(); }
    }
}
