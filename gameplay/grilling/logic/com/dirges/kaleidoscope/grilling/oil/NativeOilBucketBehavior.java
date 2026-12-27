package com.dirges.kaleidoscope.grilling.oil;

import net.momirealms.craftengine.bukkit.item.behavior.BlockItemBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.entity.player.*;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.*;

import org.bukkit.*;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.*;
import java.util.function.BooleanSupplier;

/** Use CE's protection/place/rollback events and retain the native bucket's empty-result event. */
public final class NativeOilBucketBehavior extends BlockItemBehavior {
    private final BooleanSupplier ready;
    private final NativeOilWorld worldOils;
    public NativeOilBucketBehavior(Key block,BooleanSupplier ready){this(block,ready,null);}
    public NativeOilBucketBehavior(Key block,BooleanSupplier ready,NativeOilWorld worldOils){super(block);this.ready=ready;this.worldOils=worldOils;}
    @Override protected ImmutableBlockState updateBlockStateProperties(ImmutableBlockState state,net.momirealms.craftengine.core.item.Item item){return state.with(state.<Integer>getProperty("level"),0);}
    static boolean matchesRemaining(ItemStack before,ItemStack after,boolean creative){
        if(before==null||before.isEmpty())return false;
        if(creative)return before.equals(after);
        if(before.getAmount()==1)return after==null||after.isEmpty();
        return after!=null&&after.getAmount()==before.getAmount()-1&&before.isSimilar(after);
    }
    @Override public InteractionResult useOnBlock(UseOnContext context){
        if(!ready.getAsBoolean()||context.getPlayer()==null)return InteractionResult.FAIL;
        var world=(org.bukkit.World)context.getLevel().platformWorld();var clicked=context.getClickedPos();var adjacent=clicked.relative(context.getClickedFace());
        // BlockPlaceContext may inspect both cells before our place() override is reached.
        for(var pos:java.util.List.of(clicked,adjacent))if(!world.isChunkLoaded(pos.x()>>4,pos.z()>>4)||!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4))return InteractionResult.FAIL;
        return super.useOnBlock(context);
    }
    @Override public InteractionResult place(BlockPlaceContext context){
        if(!ready.getAsBoolean()||context.getPlayer()==null)return InteractionResult.FAIL;
        var player=(org.bukkit.entity.Player)context.getPlayer().platformPlayer();var world=(org.bukkit.World)context.getLevel().platformWorld();var pos=context.getClickedPos();
        if(player.getGameMode()==org.bukkit.GameMode.SPECTATOR||!Bukkit.isOwnedByCurrentRegion(player)||player.getWorld()!=world||pos.y()<world.getMinHeight()||pos.y()>=world.getMaxHeight()
            ||!world.isChunkLoaded(pos.x()>>4,pos.z()>>4)||!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4))return InteractionResult.FAIL;
        var location=new Location(world,pos.x(),pos.y(),pos.z());if(!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,location))return InteractionResult.FAIL;
        EquipmentSlot hand=context.getHand()==InteractionHand.MAIN_HAND?EquipmentSlot.HAND:EquipmentSlot.OFF_HAND;
        ItemStack before=player.getInventory().getItem(hand).clone();if(before.isEmpty())return InteractionResult.FAIL;
        var block=world.getBlockAt(location);var previousState=block.getState();var previous=previousState.getBlockData();var against=context.getAgainstPos();
        var event=new PlayerBucketEmptyEvent(player,block,world.getBlockAt(against.x(),against.y(),against.z()),org.bukkit.block.BlockFace.valueOf(context.getClickedFace().name()),before.getType(),new ItemStack(Material.BUCKET),hand);
        if(!event.callEvent()||!ready.getAsBoolean()||!Bukkit.isOwnedByCurrentRegion(player)||player.getWorld()!=world||!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4)
            ||!before.equals(player.getInventory().getItem(hand))||!previous.equals(block.getBlockData()))return InteractionResult.FAIL;
        ItemStack remainder=event.getItemStack()==null?null:event.getItemStack().clone();
        var result=super.place(context);
        if(!result.success())return result;
        world.playSound(location, Sound.ITEM_BUCKET_EMPTY, 1.0f, 0.85f);
        boolean ownsPlayer=Bukkit.isOwnedByCurrentRegion(player),ownsBlock=Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4);
        var placed=ownsBlock?CraftEngineBlocks.getCustomBlockState(block):null;boolean ours=placed!=null&&placed.owner().value().id().equals(block())&&placed.<Integer>get(placed.getProperty("level"))==0;
        boolean creative=ownsPlayer&&player.getGameMode()==org.bukkit.GameMode.CREATIVE;
        boolean remaining=ownsPlayer&&matchesRemaining(before,player.getInventory().getItem(hand),creative);
        if(!ready.getAsBoolean()||!ownsPlayer||player.getWorld()!=world||!ours||!remaining){
            boolean restored=!ours||previousState.update(true,false);
            if(restored&&remaining&&!creative)player.getInventory().setItem(hand,before.clone());
            return InteractionResult.FAIL;
        }
        if(!creative&&remainder!=null&&!remainder.isEmpty()){
            boolean returned=false;
            try{returned=returnRemainder(player,hand,remainder,block);}
            finally{if(!returned&&Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4)&&isSource(block)&&previousState.update(true,false)
                &&Bukkit.isOwnedByCurrentRegion(player)&&matchesRemaining(before,player.getInventory().getItem(hand),false))player.getInventory().setItem(hand,before.clone());}
            if(!returned)return InteractionResult.FAIL;
            if(worldOils!=null&&before.getAmount()==1&&remainder.equals(ItemStack.of(Material.BUCKET)))
                worldOils.rememberBucketReturn(player,block,hand);
        }
        return result;
    }
    private boolean isSource(org.bukkit.block.Block block){var state=CraftEngineBlocks.getCustomBlockState(block);return state!=null&&state.owner().value().id().equals(block())&&state.<Integer>get(state.getProperty("level"))==0;}
    private boolean returnRemainder(org.bukkit.entity.Player player,EquipmentSlot hand,ItemStack remainder,org.bukkit.block.Block block){
        var inventory=player.getInventory();
        // Single buckets return in hand; oversized legacy stacks need a prepared storage/drop transaction.
        if(inventory.getItem(hand).isEmpty()){inventory.setItem(hand,remainder);return true;}
        var expected=java.util.Arrays.stream(inventory.getContents()).map(item->item==null?null:item.clone()).toArray(ItemStack[]::new);
        int selected=inventory.getHeldItemSlot();var origin=player.getLocation();var prepared=Bukkit.createInventory(null,36);
        prepared.setContents(inventory.getStorageContents());var excess=prepared.addItem(remainder.clone());
        var drops=new java.util.ArrayList<org.bukkit.entity.Item>();boolean committed=false;
        try{
            for(var left:excess.values()){
                var drop=player.getWorld().dropItem(origin,left);drops.add(drop);if(!Bukkit.isOwnedByCurrentRegion(player)||!Bukkit.isOwnedByCurrentRegion(drop)||!drop.isValid()||!drop.getItemStack().equals(left))return false;
                var event=new PlayerDropItemEvent(player,drop);if(!event.callEvent()||!drop.isValid()||!drop.getItemStack().equals(left))return false;
            }
            if(!ready.getAsBoolean()||!Bukkit.isOwnedByCurrentRegion(player)||!Bukkit.isOwnedByCurrentRegion(block.getLocation())
                ||!origin.equals(player.getLocation())||player.getGameMode()==org.bukkit.GameMode.CREATIVE||player.getGameMode()==org.bukkit.GameMode.SPECTATOR||selected!=inventory.getHeldItemSlot()
                ||!java.util.Arrays.equals(expected,inventory.getContents())||!isSource(block))return false;
            inventory.setStorageContents(prepared.getContents());committed=true;return true;
        }finally{if(!committed)for(var drop:drops)com.dirges.kaleidoscope.runtime.util.OwnedEntityCleanup.discard(drop,java.util.logging.Logger.getLogger("KaleidoscopeGrillingPlugin"));}
    }
}
