package com.dirges.kaleidoscope.grilling.orchard;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import io.papermc.paper.event.entity.EntityInsideBlockEvent;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.world.context.*;

import net.momirealms.craftengine.proxy.bukkit.craftbukkit.block.CraftBlockProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.event.CraftEventFactoryProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.*;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.entity.*;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.player.PlayerHarvestBlockEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;

public final class PepperLeavesBehavior extends WaterloggedBlockBehavior implements RandomTickBlock {
    private static final NamespacedKey LAST_STING=new NamespacedKey("kaleidoscope_grilling","pepper_sting");
    private static final Object LOGS=net.momirealms.craftengine.bukkit.block.behavior.LeavesBlockBehavior.LOG_TAG;
    private static final int[][] NEIGHBORS={{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
    private final Property<Boolean> pepper,persistent;
    private final Property<Integer> distance;
    private final KaleidoscopeGrillingPlugin plugin;
    public PepperLeavesBehavior(BlockDefinition block,KaleidoscopeGrillingPlugin plugin) {
        super(block,block.defaultState().getProperty("waterlogged"));
        this.plugin=plugin;
        pepper=block.defaultState().getProperty("has_pepper");persistent=block.defaultState().getProperty("persistent");distance=block.defaultState().getProperty("distance");
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state) {return super.updateStateForPlacement(context,state).with(persistent,true);}
    @Override public boolean canRandomlyTick(ImmutableBlockState state) {return plugin.isEnabled()&&(!state.get(pepper)||!state.get(persistent)&&state.get(distance)==7);}
    @Override public Object updateShape(Object block,Object[] args) {
        if(!plugin.isEnabled())return args[0];
        Object result=super.updateShape(block,args);PepperNative.schedule(args[2],args[updateShape$blockPos],block,1);return result;
    }
    @Override public void tick(Object block,Object[] args) {
        if(!plugin.isEnabled())return;
        var state=BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);if(state==null)return;
        World world=LevelProxy.INSTANCE.getWorld(args[1]);var pos=LocationUtils.fromBlockPos(args[2]);int next=7;
        if(!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4))return;
        for(int[] delta:NEIGHBORS) {
            int x=pos.x()+delta[0],y=pos.y()+delta[1],z=pos.z()+delta[2];
            if(y<world.getMinHeight()||y>=world.getMaxHeight())continue;
            if(!world.isChunkLoaded(x>>4,z>>4)){PepperNative.schedule(args[1],args[2],block,20);return;}
            if(!Bukkit.isOwnedByCurrentRegion(world,x>>4,z>>4)){
                Object level=args[1],targetPos=LocationUtils.toBlockPos(pos);long generation=plugin.contentGeneration(),activation=plugin.activation();
                java.util.function.BooleanSupplier live=()->plugin.isEnabled()&&plugin.activation()==activation&&plugin.contentGeneration()==generation&&!net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading();
                plugin.plantNeighborhoods().requestAdjacent(world,pos.x(),pos.y(),pos.z(),state,live,
                    cell->new PlantNeighborhoods.Value(neighborDistance(world,cell.x(),cell.y(),cell.z()),false),
                    (sample,attempts)->{
                        var current=BlockStateUtils.getOptionalCustomBlockState(BlockGetterProxy.INSTANCE.getBlockState(level,targetPos)).orElse(null);
                        if(!live.getAsBoolean()||current==null||current.owner().value()!=blockDefinition)return;
                        int value=7;for(int distance:sample.values())value=Math.min(value,distance+1);
                        if(value!=current.get(distance))CraftEngineBlocks.place(new Location(world,pos.x(),pos.y(),pos.z()),current.with(distance,value),UpdateFlags.UPDATE_ALL,false);
                    },()->{
                        var current=BlockStateUtils.getOptionalCustomBlockState(BlockGetterProxy.INSTANCE.getBlockState(level,targetPos)).orElse(null);
                        if(live.getAsBoolean()&&current!=null&&current.owner().value()==blockDefinition)PepperNative.schedule(level,targetPos,block,20);
                    });
                return;
            }
            next=Math.min(next,neighborDistance(world,x,y,z)+1);
        }
        if(next!=state.get(distance)) CraftEngineBlocks.place(new Location(world,pos.x(),pos.y(),pos.z()),state.with(distance,next),UpdateFlags.UPDATE_ALL,false);
    }
    private static int neighborDistance(World world,int x,int y,int z){
        if(y<world.getMinHeight()||y>=world.getMaxHeight())return 7;
        var data=world.getBlockAt(x,y,z).getBlockData();var custom=CraftEngineBlocks.getCustomBlockState(data);
        if(BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.is$1(BlockStateUtils.blockDataToBlockState(data),LOGS))return 0;
        if(custom!=null){var property=custom.getProperty("distance");if(property!=null&&custom.get(property) instanceof Integer value)return Math.clamp(value,1,7);}
        else if(data instanceof Leaves leaves)return leaves.getDistance();
        return 7;
    }
    @Override public void randomTick(Object block,Object[] args) {
        if(!plugin.isEnabled())return;
        var before=BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);if(before==null)return;
        var target=CraftBlockProxy.INSTANCE.at(args[1],args[2]);var current=before;
        if(!before.get(pepper) && PepperNative.nextInt(args[3],20)==0) {
            var grown=before.with(pepper,true);
            CraftEventFactoryProxy.INSTANCE.handleBlockGrowEvent(args[1],args[2],grown.customBlockState().minecraftState(),UpdateFlags.UPDATE_ALL);
            current=CraftEngineBlocks.getCustomBlockState(target);if(current==null || current.owner().value()!=blockDefinition)return;
        }
        if(!current.get(persistent) && current.get(distance)==7 && decayReady(target) && new LeavesDecayEvent(target).callEvent()
                && CraftEngineBlocks.getCustomBlockState(target)==current) {
            if(LevelProxy.INSTANCE.removeBlock(args[1],args[2],false))BlockProxy.INSTANCE.dropResources(current.customBlockState().minecraftState(),args[1],args[2]);
        }
    }
    private boolean decayReady(org.bukkit.block.Block target){
        World world=target.getWorld();int x=target.getX(),y=target.getY(),z=target.getZ();
        if(plugin.plantNeighborhoods().pending(world,x,y,z))return false;
        for(int[] d:NEIGHBORS)if(!world.isChunkLoaded((x+d[0])>>4,(z+d[2])>>4))return false;
        return true;
    }
    @Override public void entityInside(Object block,Object[] args) {
        if(!plugin.isEnabled())return;
        Entity entity=EntityProxy.INSTANCE.getBukkitEntity(args[3]);
        if(!(entity instanceof LivingEntity) || entity instanceof Fox || entity instanceof Bee || !Bukkit.isOwnedByCurrentRegion(entity)) return;
        if(!new EntityInsideBlockEvent(entity,CraftBlockProxy.INSTANCE.at(args[1],args[2])).callEvent())return;
        PepperNative.slow(args[3],args[0]);sting(entity,args[3],args[1]);
    }
    @Override public void stepOn(Object block,Object[] args) {if(plugin.isEnabled())sting(EntityProxy.INSTANCE.getBukkitEntity(args[3]),args[3],args[0]);}
    private static void sting(Entity entity,Object nativeEntity,Object level) {
        if(!(entity instanceof LivingEntity) || entity instanceof Fox || entity instanceof Bee || !Bukkit.isOwnedByCurrentRegion(entity))return;
        long now=entity.getWorld().getGameTime(),last=entity.getPersistentDataContainer().getOrDefault(LAST_STING,PersistentDataType.LONG,0L);
        if(last<=now && now-last<20)return;
        if(PepperNative.sting(nativeEntity,level)) entity.getPersistentDataContainer().set(LAST_STING,PersistentDataType.LONG,now);
    }
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state) {
        if(!plugin.isEnabled())return InteractionResult.FAIL;
        if(context.getPlayer()==null || !state.get(pepper))return InteractionResult.PASS;
        Player player=(Player)context.getPlayer().platformPlayer();World world=(World)context.getLevel().platformWorld();var pos=context.getClickedPos();
        Location location=new Location(world,pos.x(),pos.y(),pos.z());
        if(player.getGameMode()==GameMode.SPECTATOR || !Bukkit.isOwnedByCurrentRegion(player) || !PepperSaplingBehavior.owned(world,pos.x(),pos.y(),pos.z())
                || !com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,location))return InteractionResult.FAIL;
        var drops=new ArrayList<org.bukkit.inventory.ItemStack>();var result=Items.create("kaleidoscope_grilling:sichuan_pepper",1+PepperNative.nextInt(LevelProxy.INSTANCE.getRandom(context.getLevel().minecraftWorld()),2));if(result==null)return InteractionResult.FAIL;
        drops.add(result);var event=new PlayerHarvestBlockEvent(player,location.getBlock(),context.getHand()==net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND?EquipmentSlot.HAND:EquipmentSlot.OFF_HAND,drops);
        if(!event.callEvent() || CraftEngineBlocks.getCustomBlockState(location.getBlock())!=state)return InteractionResult.SUCCESS_AND_CANCEL;
        var spawned=new ArrayList<Item>();
        try {
            for(var item:event.getItemsHarvested()) if(item!=null && !item.isEmpty()) {
                Item drop=world.dropItem(location.clone().add(.5,.5,.5),item.clone());
                if(!drop.isValid()) {spawned.forEach(Entity::remove);return InteractionResult.FAIL;}
                spawned.add(drop);
            }
            if(CraftEngineBlocks.getCustomBlockState(location.getBlock())!=state) {spawned.forEach(Entity::remove);return InteractionResult.FAIL;}
            if(!CraftEngineBlocks.place(location,state.with(pepper,false),UpdateFlags.UPDATE_ALL,false)) {spawned.forEach(Entity::remove);return InteractionResult.FAIL;}
        } catch(RuntimeException failure) {spawned.forEach(Entity::remove);throw failure;}
        plugin.advancements().award(player,"mountain_fragrance");
        world.playSound(location,Sound.BLOCK_SWEET_BERRY_BUSH_PICK_BERRIES,SoundCategory.BLOCKS,1,.8f+PepperNative.nextFloat(LevelProxy.INSTANCE.getRandom(context.getLevel().minecraftWorld()))*.4f);
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
}
