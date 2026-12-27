package com.dirges.kaleidoscope.nether.gardening;

import com.dirges.kaleidoscope.nether.bootstrap.KaleidoscopeNetherPlugin;
import com.dirges.kaleidoscope.runtime.compat.CropGrowthEvents;
import com.dirges.kaleidoscope.runtime.compat.WorldGameRules;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.api.*;
import net.momirealms.craftengine.bukkit.block.behavior.*;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.*;
import net.momirealms.craftengine.core.block.property.IntegerProperty;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.context.ContextHolder;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import org.bukkit.*;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.event.player.PlayerHarvestBlockEvent;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Soul-soil crop: native random ticks, no light/soil-bonus calculation or idle task. */
public final class SoulCropBehavior extends BukkitBlockBehavior implements RandomTickBlock,BonemealableBlock {
    public static final String POISON="kaleidoscope_nether:poisonous_fruit",PEPPER="kaleidoscope_nether:soul_pepper",SEED="kaleidoscopecookery:chili_seed";
    private final IntegerProperty age;private final CropBlockBehavior bonemeal;private final KaleidoscopeNetherPlugin plugin;private final boolean poisonous;
    public SoulCropBehavior(BlockDefinition block,ConfigSection config,KaleidoscopeNetherPlugin plugin){super(block);this.plugin=plugin;poisonous=block.id().asString().equals(POISON);age=(IntegerProperty)block.getProperty("age");bonemeal=CropBlockBehavior.FACTORY.create(block,config);}
    public static SoulCropBehavior from(ImmutableBlockState state){return state==null?null:state.behavior().getFirst(SoulCropBehavior.class);}
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state){return state.with(age,0);}
    @Override public boolean canRandomlyTick(ImmutableBlockState state){return state.get(age)<7;}
    @Override public void randomTick(Object block,Object[] args){
        var pos=LocationUtils.fromBlockPos(args[2]);var world=LevelProxy.INSTANCE.getWorld(args[1]);
        if(!world.isChunkLoaded(pos.x()>>4,pos.z()>>4)||!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4))return;
        var state=BlockStateUtils.getNullableCustomBlockState(args[0]);if(from(state)!=this||state.get(age)>=7)return;
        if(ThreadLocalRandom.current().nextInt(10)==0)CropGrowthEvents.grow(args[1],args[2],state.with(age,state.get(age)+1),UpdateFlags.UPDATE_CLIENTS);
    }
    @Override public boolean isValidBonemealTarget(Object block,Object[] args){return bonemeal.isValidBonemealTarget(block,args);}
    @Override public boolean isBonemealSuccess(Object block,Object[] args){return true;}
    @Override public void performBonemeal(Object block,Object[] args){bonemeal.performBonemeal(block,args);}
    @Override public void entityInside(Object block,Object[] args){
        var entity=EntityProxy.INSTANCE.getBukkitEntity(args[3]);var pos=LocationUtils.fromBlockPos(args[2]);var world=LevelProxy.INSTANCE.getWorld(args[1]);var at=new Location(world,pos.x(),pos.y(),pos.z());
        if(!Bukkit.isOwnedByCurrentRegion(entity)||!Bukkit.isOwnedByCurrentRegion(at)||entity.getWorld()!=world||!entity.isValid()||entity.isDead())return;
        var state=BlockStateUtils.getNullableCustomBlockState(args[0]);if(from(state)!=this||CraftEngineBlocks.getCustomBlockState(at.getBlock())!=state)return;
        if(!new io.papermc.paper.event.entity.EntityInsideBlockEvent(entity,at.getBlock()).callEvent()||!Bukkit.isOwnedByCurrentRegion(entity)||entity.getWorld()!=world||CraftEngineBlocks.getCustomBlockState(at.getBlock())!=state)return;
        if(poisonous&&entity instanceof Player player)plugin.effects().plantPoison(player);
        if(entity instanceof org.bukkit.entity.Ravager){
            var event=new org.bukkit.event.entity.EntityChangeBlockEvent(entity,at.getBlock(),Material.AIR.createBlockData());event.setCancelled(!WorldGameRules.mobGriefing(world));event.callEvent();
            if(!event.isCancelled()&&Bukkit.isOwnedByCurrentRegion(entity)&&entity.isValid()&&!entity.isDead()&&entity.getWorld()==world&&CraftEngineBlocks.getCustomBlockState(at.getBlock())==state)LevelWriterProxy.INSTANCE.destroyBlock(args[1],args[2],true);
        }
    }
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state){
        if(context.getPlayer()==null)return InteractionResult.PASS;
        var actor=(Player)context.getPlayer().platformPlayer();var pos=context.getClickedPos();var at=new Location((World)context.getLevel().platformWorld(),pos.x(),pos.y(),pos.z());
        if(!Bukkit.isOwnedByCurrentRegion(actor)||!Bukkit.isOwnedByCurrentRegion(at))return InteractionResult.FAIL;
        if(Items.id(actor.getInventory().getItemInMainHand()).equals("kaleidoscopecookery:sickle")||Items.id(actor.getInventory().getItemInOffHand()).equals("kaleidoscopecookery:sickle"))return InteractionResult.PASS;
        if(state.get(age)==7)return harvest(context,false)?InteractionResult.SUCCESS_AND_CANCEL:InteractionResult.FAIL;
        return bonemeal.useOnBlock(context,state);
    }
    @Override public InteractionResult useWithoutItem(UseOnContext context,ImmutableBlockState state){return useOnBlock(context,state);}
    private boolean unchanged(Player actor,Location before,Location at,ImmutableBlockState state){return Bukkit.isOwnedByCurrentRegion(actor)&&Bukkit.isOwnedByCurrentRegion(at)&&actor.isValid()&&!actor.isDead()&&actor.getWorld()==at.getWorld()
        &&actor.getLocation().distanceSquared(before)==0&&actor.getGameMode()!=GameMode.SPECTATOR&&actor.getGameMode()!=GameMode.ADVENTURE&&CraftEngineBlocks.getCustomBlockState(at.getBlock())==state;}
    public boolean harvest(UseOnContext context,boolean sickle){
        if(context.getPlayer()==null)return false;var pos=context.getClickedPos();var at=new Location((World)context.getLevel().platformWorld(),pos.x(),pos.y(),pos.z());
        return harvest((Player)context.getPlayer().platformPlayer(),at,sickle,context.getHand()==InteractionHand.MAIN_HAND?EquipmentSlot.HAND:EquipmentSlot.OFF_HAND);
    }
    public boolean harvest(Player actor,Location at,boolean sickle,EquipmentSlot hand){
        if(!Bukkit.isOwnedByCurrentRegion(actor)||!Bukkit.isOwnedByCurrentRegion(at))return false;
        var state=CraftEngineBlocks.getCustomBlockState(at.getBlock());if(from(state)!=this||state.get(age)!=7)return false;var before=actor.getLocation();
        if(!unchanged(actor,before,at,state)||!BukkitCraftEngine.instance().antiGriefProvider().test(actor,Flag.BREAK,at)||!unchanged(actor,before,at,state)
            ||!BukkitCraftEngine.instance().antiGriefProvider().test(actor,Flag.INTERACT,at)||!unchanged(actor,before,at,state))return false;
        var world=BukkitAdaptor.adapt(at.getWorld());var player=BukkitAdaptor.adapt(actor);var center=new WorldPosition(world,at.getX()+.5,at.getY()+.5,at.getZ()+.5);
        var loot=state.getDrops(ContextHolder.builder().withParameter(DirectContextParameters.POSITION,center).withParameter(DirectContextParameters.CUSTOM_BLOCK_STATE,state).withOptionalParameter(DirectContextParameters.PLAYER,player).build(),world,player);
        var drops=new ArrayList<ItemStack>();for(var item:loot)if(poisonous||sickle||!item.id().asString().equals(SEED))drops.add(ItemStackUtils.getBukkitStack(item).clone());
        var event=new PlayerHarvestBlockEvent(actor,at.getBlock(),hand,drops);
        if(!event.callEvent()||!unchanged(actor,before,at,state))return false;
        if(!CraftEngineBlocks.place(at,state.with(age,sickle?0:5),false))return false;
        if(WorldGameRules.blockDrops(at.getWorld()))for(var drop:event.getItemsHarvested())if(drop!=null&&!drop.isEmpty())at.getWorld().dropItemNaturally(at.clone().add(.5,.5,.5),drop);
        at.getWorld().playSound(at,Sound.BLOCK_CROP_BREAK,SoundCategory.BLOCKS,1,1);if(hand==EquipmentSlot.HAND)actor.swingMainHand();else actor.swingOffHand();return true;
    }
}
