package com.dirges.kaleidoscope.grilling.oil;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.OwnedEntityCleanup;
import io.papermc.paper.event.block.BlockPreDispenseEvent;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftItemStackProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelAccessorProxy;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Item;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.lang.invoke.*;
import java.util.Arrays;
import java.util.Set;

/** Only corrects vanilla's empty-bucket pickup, whose result would otherwise lose the CE components. */
public final class OilDispenser implements Listener {
    private static final Set<String> OILS=Set.of("kaleidoscope_grilling:canola_oil","kaleidoscope_grilling:secret_chili_oil","kaleidoscope_grilling:premium_chili_oil");
    private static final MethodHandle SOURCE, BEHAVIOR, DISPENSE;
    private static final Object NOOP;
    static {
        try {
            var lookup=MethodHandles.publicLookup();
            var source=Class.forName("net.minecraft.core.dispenser.BlockSource");
            var stack=Class.forName("net.minecraft.world.item.ItemStack");
            var behavior=Class.forName("net.minecraft.core.dispenser.DispenseItemBehavior");
            SOURCE=lookup.unreflectConstructor(source.getConstructor(Class.forName("net.minecraft.server.level.ServerLevel"),
                Class.forName("net.minecraft.core.BlockPos"),Class.forName("net.minecraft.world.level.block.state.BlockState"),
                Class.forName("net.minecraft.world.level.block.entity.DispenserBlockEntity"))).asType(MethodType.methodType(Object.class,Object.class,Object.class,Object.class,Object.class));
            BEHAVIOR=lookup.unreflect(Class.forName("net.minecraft.world.level.block.DispenserBlock").getMethod("getDispenseBehavior",source,stack))
                .asType(MethodType.methodType(Object.class,Object.class,Object.class));
            DISPENSE=lookup.unreflect(behavior.getMethod("dispense",source,stack)).asType(MethodType.methodType(Object.class,Object.class,Object.class,Object.class));
            NOOP=behavior.getField("NOOP").get(null);
        } catch (ReflectiveOperationException error) {throw new ExceptionInInitializerError(error);}
    }
    private final KaleidoscopeGrillingPlugin plugin;
    public OilDispenser(KaleidoscopeGrillingPlugin plugin){this.plugin=plugin;}
    private boolean active(){return plugin.isEnabled()&&plugin.worldOilsReady();}
    private static boolean owned(Block block){var world=block.getWorld();return block.getY()>=world.getMinHeight()&&block.getY()<world.getMaxHeight()&&world.isChunkLoaded(block.getX()>>4,block.getZ()>>4)&&Bukkit.isOwnedByCurrentRegion(block.getLocation());}
    private static Object pos(Block block){return LocationUtils.toBlockPos(block.getX(),block.getY(),block.getZ());}
    private static Object level(Block block){return CraftWorldProxy.INSTANCE.getWorld(block.getWorld());}
    private static Object tile(Block block){return BlockGetterProxy.INSTANCE.getBlockEntity(level(block),pos(block));}

    private static void delegate(Block block,Object tile,ItemStack replacement){
        if(replacement.isEmpty())return;
        try{
            var sourceData=BlockStateUtils.blockDataToBlockState(block.getBlockData());
            Object source=SOURCE.invokeExact(level(block),pos(block),sourceData,tile);
            Object item=CraftItemStackProxy.INSTANCE.asNMSCopy(replacement),behavior=BEHAVIOR.invokeExact(source,item);
            Object reference=BEHAVIOR.invokeExact(source,CraftItemStackProxy.INSTANCE.asNMSCopy(new ItemStack(Material.BUCKET)));
            if(behavior!=NOOP&&behavior!=reference){Object ignored=DISPENSE.invokeExact(behavior,source,item);}
        }catch(Throwable error){throw new IllegalStateException("Cannot delegate changed oil pickup item",error);}
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void before(BlockPreDispenseEvent event){
        var block=event.getBlock();
        // The fixed source mod registers no dispense behavior for its full oil buckets: let native ejection run.
        if(event.getItemStack().getType()!=Material.BUCKET||!active()||block.getType()!=Material.DISPENSER||!owned(block))return;
        var data=(Directional)block.getBlockData();var target=block.getRelative(data.getFacing());if(!owned(target))return;
        var state=CraftEngineBlocks.getCustomBlockState(target);
        if(state==null||!OILS.contains(state.owner().value().id().asString())||state.<Integer>get(state.getProperty("level"))!=0)return;
        var oil=state.behavior().getFirst(NativeOilBlockBehavior.class);if(oil==null)return;
        if(!(block.getState() instanceof Dispenser dispenser))return;
        var inventory=dispenser.getInventory();var before=copy(inventory.getContents());int slot=event.getSlot();
        if(slot<0||slot>=before.length||before[slot]==null||before[slot].isEmpty()||!before[slot].isSimilar(event.getItemStack()))return;
        Object sourceTile=tile(block);if(sourceTile==null)return;
        var targetData=target.getBlockData();event.setCancelled(true);
        net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin,block.getLocation(),task->{
            if(!event.isCancelled()||!valid(block,target,inventory,before,sourceTile,data)||!sameTarget(target,targetData,state))return;
            take(block,target,inventory,before,slot,sourceTile,data,targetData,state,oil);
        });
    }
    private boolean valid(Block dispenser,Block target,Inventory inventory,ItemStack[] before,Object sourceTile,BlockData sourceData){
        return active()&&owned(dispenser)&&owned(target)&&tile(dispenser)==sourceTile&&dispenser.getBlockData().equals(sourceData)&&Arrays.equals(before,inventory.getContents());
    }
    private static boolean sameTarget(Block target,BlockData targetData,ImmutableBlockState state){
        return target.getBlockData().equals(targetData)&&CraftEngineBlocks.getCustomBlockState(target)==state;
    }
    private void take(Block dispenser,Block target,Inventory inventory,ItemStack[] before,int slot,Object sourceTile,Directional sourceData,
            BlockData targetData,ImmutableBlockState state,NativeOilBlockBehavior oil){
        var input=before[slot].asOne();var event=new BlockDispenseEvent(dispenser,input.clone(),target.getLocation().toVector());
        if(!event.callEvent()||!valid(dispenser,target,inventory,before,sourceTile,sourceData)||!sameTarget(target,targetData,state))return;
        if(!event.getItem().equals(input)&&event.getItem().getType()!=Material.BUCKET){delegate(dispenser,sourceTile,event.getItem());return;}
        var output=Items.create(state.owner().value().id().asString()+"_bucket",1);if(output==null)return;
        var plan=exchange(before,slot,output);Item dropped=null;boolean committed=false;
        try{
            if(plan==null){
                dropped=target.getWorld().dropItem(dispenser.getLocation().add(.5,.5,.5),output);
                if(!Bukkit.isOwnedByCurrentRegion(dropped)||!dropped.isValid()||!dropped.getItemStack().equals(output)
                    ||!valid(dispenser,target,inventory,before,sourceTile,sourceData)||!sameTarget(target,targetData,state))return;
                plan=copy(before);plan[slot]=plan[slot].asQuantity(plan[slot].getAmount()-1);
            }
            var raw=BlockStateUtils.blockDataToBlockState(targetData);
            // Call the same native-adapter pickup as a player's bucket; `setType(AIR,false)` skips neighbour flow updates.
            var actual=ItemStackUtils.asCraftMirror(oil.pickupBlock(BlockStateUtils.getBlockOwner(raw),new Object[]{null,level(target),pos(target),raw}));
            if(actual.isEmpty())return;
            boolean removed=owned(target)&&target.isEmpty();
            if(!removed||!actual.equals(output)||!valid(dispenser,target,inventory,before,sourceTile,sourceData)){
                if(removed)target.setBlockData(targetData,true);
                return;
            }
            inventory.setContents(plan);committed=true;
            target.getWorld().sendGameEvent(null,GameEvent.FLUID_PICKUP,target.getLocation().add(.5,.5,.5).toVector());
            Object level=level(dispenser),position=pos(dispenser);
            LevelAccessorProxy.INSTANCE.levelEvent(level,1000,position,0);
            int dir=switch(sourceData.getFacing()){case DOWN->0;case UP->1;case NORTH->2;case SOUTH->3;case WEST->4;case EAST->5;default->throw new IllegalStateException("Invalid dispenser facing");};
            LevelAccessorProxy.INSTANCE.levelEvent(level,2000,position,dir);
        }finally{if(!committed&&dropped!=null)OwnedEntityCleanup.discard(dropped,plugin.getLogger());}
    }
    static ItemStack[] exchange(ItemStack[] input,int slot,ItemStack output){
        if(slot<0||slot>=input.length||input[slot]==null||input[slot].isEmpty()||output==null||output.isEmpty())throw new IllegalArgumentException("Invalid oil dispenser exchange");
        var result=copy(input);if(result[slot].getAmount()==1){result[slot]=output.clone();return result;}
        int space=-1;for(int i=0;i<result.length;i++)if(result[i]==null||result[i].isEmpty()){space=i;break;}
        if(space<0)return null;result[slot]=result[slot].asQuantity(result[slot].getAmount()-1);result[space]=output.clone();return result;
    }
    private static ItemStack[] copy(ItemStack[] values){return Arrays.stream(values).map(item->item==null?null:item.clone()).toArray(ItemStack[]::new);}
}
