package com.dirges.kaleidoscope.tavern.serving;

import io.papermc.paper.event.block.BlockPreDispenseEvent;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.tavern.mixology.DrinkBehavior;
import com.dirges.kaleidoscope.tavern.mixology.DrinkController;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.item.behavior.BlockItemBehavior;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.item.behavior.BlockItem;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.sound.SoundData;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.inventory.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/** Source bottle items place one intact bottle instead of ejecting their paper carrier. */
public final class BottleDispenser implements Listener,AutoCloseable {
    private static final Set<String> PLAIN_BOTTLES=Set.of("kaleidoscope_tavern:empty_bottle","kaleidoscope_tavern:molotov");
    private final KaleidoscopeTavernPlugin plugin;
    private final long activation;
    private final Set<Inventory> busy=ConcurrentHashMap.newKeySet();
    private volatile Map<String,Key> bottles=Map.of();
    private volatile boolean closed;
    public BottleDispenser(KaleidoscopeTavernPlugin plugin){this.plugin=plugin;activation=plugin.activation();rebuild();net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);}
    private void rebuild(){
        if(closed)return;var next=new HashMap<String,Key>();
        for(var item:CraftEngine.instance().itemManager().loadedItems().values()){
            var placed=item.behavior().getFirst(BlockItem.class);if(placed==null)continue;
            var block=CraftEngineBlocks.byId(placed.block());var drink=block==null?null:block.defaultState().behavior().getFirst(DrinkBehavior.class);
            if(drink!=null&&(drink.bottled||PLAIN_BOTTLES.contains(placed.block().asString()))&&item.id().asString().equals(drink.storedItem))next.put(item.id().asString(),placed.block());
        }
        if(!closed)bottles=Map.copyOf(next);
    }
    @EventHandler public void reloaded(CraftEngineReloadEvent event){rebuild();}
    private boolean active(){return !closed&&plugin.isEnabled()&&plugin.activation()==activation&&!CraftEngine.instance().isReloading();}
    private static boolean owned(Block block){return block.getY()>=block.getWorld().getMinHeight()&&block.getY()<block.getWorld().getMaxHeight()&&block.getWorld().isChunkLoaded(block.getX()>>4,block.getZ()>>4)&&Bukkit.isOwnedByCurrentRegion(block.getLocation());}
    private static boolean source(Block block,Inventory inventory){return owned(block)&&block.getType()==Material.DISPENSER&&block.getState(false) instanceof Dispenser tile&&tile.getInventory().equals(inventory);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void before(BlockPreDispenseEvent event){
        if(closed||!plugin.isEnabled()||!owned(event.getBlock())||event.getBlock().getType()!=Material.DISPENSER)return;
        Key bottle=bottles.get(Items.id(event.getItemStack()));if(bottle==null)return;
        event.setCancelled(true);if(!active())return;
        Block origin=event.getBlock();var data=(Directional)origin.getBlockData();Direction facing=Direction.valueOf(data.getFacing().name());var target=origin.getRelative(data.getFacing());
        if(!owned(target)){cue(origin,facing,false);return;}
        if(!(origin.getState(false) instanceof Dispenser tile))return;var inventory=tile.getInventory();int slot=event.getSlot();
        if(slot<0||slot>=inventory.getSize())return;var held=inventory.getItem(slot);
        if(held==null||held.isEmpty()||!held.isSimilar(event.getItemStack()))return;var snapshot=held.clone();if(!busy.add(inventory))return;
        long generation=plugin.contentGeneration();
        try{net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin,origin.getLocation(),task->{
            try{if(active()&&event.isCancelled()&&plugin.contentGeneration()==generation&&source(origin,inventory)&&sameFacing(data,origin.getBlockData())&&snapshot.equals(inventory.getItem(slot)))execute(origin,target,facing,data,inventory,snapshot,slot,bottle,generation);}
            catch(RuntimeException|LinkageError error){plugin.getLogger().log(java.util.logging.Level.WARNING,"Bottle dispenser transfer failed",error);}
            finally{busy.remove(inventory);}
        });}catch(RuntimeException error){busy.remove(inventory);throw error;}
    }
    private static final class Placement extends BlockItemBehavior {
        Placement(Key id){super(id);}
        ImmutableBlockState prepare(BlockPlaceContext context,BlockDefinition block){var state=getPlacementState(context,block);return state==null?null:updateBlockStateProperties(state,context.getItem());}
    }
    static Direction horizontal(Direction facing){return facing.axis().isVertical()?Direction.NORTH:facing;}
    static boolean sameFacing(BlockData before,BlockData after){return before instanceof Directional first&&after instanceof Directional second&&first.getFacing()==second.getFacing();}
    private void execute(Block origin,Block target,Direction facing,BlockData sourceData,Inventory inventory,ItemStack before,int slot,Key bottle,long generation){
        boolean committed=false;
        try{
            String input=Items.id(before);
            BooleanSupplier live=()->source(origin,inventory)&&owned(target);
            BooleanSupplier ready=()->active()&&plugin.contentGeneration()==generation&&live.getAsBoolean()&&sameFacing(sourceData,origin.getBlockData())&&Objects.equals(bottles.get(input),bottle);
            BooleanSupplier unchanged=()->ready.getAsBoolean()&&before.equals(inventory.getItem(slot));
            if(!unchanged.getAsBoolean())return;BlockData previous=target.getBlockData();var previousCustom=CraftEngineBlocks.getCustomBlockState(target);
            var event=new BlockDispenseEvent(origin,before.asOne(),target.getLocation().toVector());
            if(!event.callEvent()||!event.getItem().equals(before.asOne())||!unchanged.getAsBoolean()||!target.getBlockData().equals(previous)||CraftEngineBlocks.getCustomBlockState(target)!=previousCustom)return;
            var definition=CraftEngineBlocks.byId(bottle);if(definition==null)return;
            var drink=definition.defaultState().behavior().getFirst(DrinkBehavior.class);if(drink==null||!input.equals(drink.storedItem)||!drink.bottled&&!PLAIN_BOTTLES.contains(bottle.asString()))return;
            var item=ItemStackUtils.wrap(before.asOne());var world=BukkitAdaptor.adapt(target.getWorld());var pos=new BlockPos(target.getX(),target.getY(),target.getZ());
            Direction direction=horizontal(facing);
            var context=new BlockPlaceContext(world,null,InteractionHand.MAIN_HAND,item,new BlockHitResult(new Vec3d(pos.x()+.5,pos.y()+.5,pos.z()+.5),direction,pos,false)){
                @Override public BlockPos getClickedPos(){return getHitResult().blockPos();}
                @Override public boolean canPlace(){return getLevel().getBlock(getClickedPos()).canBeReplaced(this);}
                @Override public Direction getHorizontalDirection(){return direction;}
            };
            if(!context.canPlace())return;var state=new Placement(bottle).prepare(context,definition);
            if(state==null||!unchanged.getAsBoolean()||!target.getBlockData().equals(previous)||CraftEngineBlocks.getCustomBlockState(target)!=previousCustom)return;
            var receiver=DrinkController.placeDispensed(target.getLocation(),state,before.asOne(),unchanged,()->commitDebit(inventory,before,slot,ready,()->source(origin,inventory)));
            if(receiver==null)return;receiver.facing(direction.opposite());committed=true;
            try{
                DrinkController.publish(target.getLocation(),previous,target.getBlockData());
                plugin.context().craftEngine().blockPlaceSound(state.settings().sounds())
                        .ifPresent(sound -> world.playBlockSound(new Vec3d(pos.x()+.5,pos.y()+.5,pos.z()+.5), (SoundData) sound));
                net.momirealms.craftengine.bukkit.util.LevelUtils.sendGameEvent(target.getWorld(),null,GameEvent.BLOCK_PLACE,target.getLocation().toVector());
            }catch(RuntimeException|LinkageError notification){plugin.getLogger().log(java.util.logging.Level.WARNING,"Bottle placed but its notification failed; committed result retained",notification);}
        }finally{if(!closed&&plugin.isEnabled()&&owned(origin))cue(origin,facing,committed);}
    }
    static boolean commitDebit(Inventory inventory,ItemStack before,int slot,BooleanSupplier ready,BooleanSupplier owned){
        if(slot<0||slot>=inventory.getSize()||before==null||before.isEmpty())throw new IllegalArgumentException("Expected one source bottle slot");
        if(!ready.getAsBoolean()||!before.equals(inventory.getItem(slot)))return false;
        var after=before.getAmount()==1?null:before.asQuantity(before.getAmount()-1);
        try{inventory.setItem(slot,after);if(ready.getAsBoolean()&&Objects.equals(after,inventory.getItem(slot)))return true;}
        catch(RuntimeException failure){try{restore(inventory,before,after,slot,owned);}catch(RuntimeException rollback){failure.addSuppressed(rollback);}throw failure;}
        restore(inventory,before,after,slot,owned);return false;
    }
    private static void restore(Inventory inventory,ItemStack before,ItemStack after,int slot,BooleanSupplier owned){if(owned.getAsBoolean()&&Objects.equals(inventory.getItem(slot),after))inventory.setItem(slot,before);}
    private static void cue(Block source,Direction facing,boolean success){var world=BukkitAdaptor.adapt(source.getWorld());var pos=new BlockPos(source.getX(),source.getY(),source.getZ());world.levelEvent(success?1000:1001,pos,0);world.levelEvent(2000,pos,facing.data3d());}
    @Override public void close(){closed=true;bottles=Map.of();busy.clear();HandlerList.unregisterAll(this);}
}
