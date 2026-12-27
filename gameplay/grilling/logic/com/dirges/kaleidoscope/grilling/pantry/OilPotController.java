package com.dirges.kaleidoscope.grilling.pantry;

import com.dirges.kaleidoscope.grilling.oil.OilContainerRefund;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.PreparedPlayerOutput;
import com.dirges.kaleidoscope.runtime.block.entity.render.FunctionalBlockModel;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.world.CEWorld;

import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** A complete pot stack owns both its contents and user metadata, including after breaking. */
public final class OilPotController extends BlockEntityController {
    private static final String DATA = "kaleidoscope_grilling:oil_pot";
    private record Pending(UUID world, int x, int y, int z) { }
    private static final Set<Pending> PLACING = ConcurrentHashMap.newKeySet();
    private static final ThreadLocal<Map<Pending,Object>> PREPARING=new ThreadLocal<>();
    private static Pending key(Location location) { return new Pending(location.getWorld().getUID(), location.getBlockX(), location.getBlockY(), location.getBlockZ()); }
    public static void placing(Location location, KaleidoscopeGrillingPlugin plugin) {
        Pending key = key(location); PLACING.add(key);
        net.kaleidoscope.lib.api.runtime.ModuleTasks.region().runDelayed(plugin, location, task -> PLACING.remove(key), 1);
    }
    public static void clearPlacements() { PLACING.clear(); }
    private final KaleidoscopeGrillingPlugin plugin;
    private final FunctionalBlockModel model;
    private Direction facing=Direction.NORTH;
    private ItemStack pot;
    private HudData hud;
    public record HudData(OilPotState.Type type,int points){ }
    public HudData hudData(){return !pendingDelivery&&plugin.isEnabled()&&blockEntity.world!=null&&blockEntity.isValid()&&Bukkit.isOwnedByCurrentRegion(location())?hud:null;}
    private boolean suppressDrops, delivering, dirty, pendingDelivery;
    private Object pendingToken;
    private long revision;
    public OilPotController(BlockEntity entity, KaleidoscopeGrillingPlugin plugin) { super(entity); this.plugin = plugin;model=new FunctionalBlockModel(plugin,entity.pos); }
    public void facing(Direction value){if(value!=null&&value.axis().isHorizontal()){facing=value;dirty=true;if(blockEntity.world!=null)blockEntity.world.blockEntityChanged(blockEntity.pos);}}
    @Override public boolean hasElement(){return blockEntity.blockState.getProperty("oil")==null;}
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer){if(hasElement())consumer.accept(model.display);}
    @Override public void preBlockStateChange(ImmutableBlockState state){dirty=true;}
    @Override public void onUnload(){model.display.deactivate();}
    private Location location() { return new Location((World) blockEntity.world.world().platformWorld(), blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z()); }
    public void initialize(ItemStack stack) {
        if(delivering||pendingDelivery)throw new IllegalStateException("Oil pot has an active item transaction");
        contents(stack);sync();
    }
    private void contents(ItemStack stack){var state=OilPotData.read(stack);pot=stack.asOne();hud=new HudData(state.type(),state.points());revision++;dirty=true;}
    @Override public void loadCustomDataFromItem(Item item) {
        ItemStack stack = (ItemStack) item.platformItem();
        ItemStack prepared = OilPotData.write(stack, OilPotData.read(stack), plugin);
        if (prepared == null) throw new IllegalStateException("Oil pot CE items are unavailable");
        initialize(prepared);
    }
    private boolean owned(){
        if(!plugin.isEnabled()||blockEntity.world==null||!blockEntity.isValid())return false;
        var world=(World)blockEntity.world.world().platformWorld();
        return world.isChunkLoaded(blockEntity.pos.x()>>4,blockEntity.pos.z()>>4)&&Bukkit.isOwnedByCurrentRegion(world,blockEntity.pos.x()>>4,blockEntity.pos.z()>>4)
                &&blockEntity.world.getBlockStateAtIfLoaded(blockEntity.pos)==blockEntity.blockState;
    }
    private void sync() {
        if(!dirty||delivering||pendingDelivery||!owned())return;
        long version=revision;
        blockEntity.world.blockEntityChanged(blockEntity.pos);
        var state = blockEntity.blockState;
        var oil=state.<Integer>getProperty("oil");int visual=pot==null?0:OilPotData.read(pot).visual();
        var next = oil==null?state:state.with(oil,visual);
        if (next != state) {
            blockEntity.world.world().setBlockState(blockEntity.pos.x(),blockEntity.pos.y(),blockEntity.pos.z(),next,UpdateFlags.UPDATE_ALL);
            if(!blockEntity.isValid()||blockEntity.world.getBlockStateAtIfLoaded(blockEntity.pos)!=next)return;
            blockEntity.setBlockState(next);
        }
        if(oil==null){
            String variant=switch(visual){case 1->"fat";case 2->"canola";case 3->"secret_chili";case 4->"premium_chili";default->"empty";};
            model.update("show:kaleidoscope_grilling/oil_pot/"+variant,switch(facing){case EAST->-90;case SOUTH->0;case WEST->90;default->180;});
        }
        dirty=revision!=version;
    }
    public boolean interact(Player player) {
        if(pendingDelivery)return true;
        if (delivering||!owned()||!Bukkit.isOwnedByCurrentRegion(player)||player.getWorld()!=location().getWorld()||pot==null) return false;
        if(player.getGameMode()==GameMode.SPECTATOR||player.getGameMode()==GameMode.ADVENTURE)return true;
        Location origin=location();ItemStack before=pot.clone(),held = player.getInventory().getItemInMainHand().clone();
        OilPotState state = OilPotData.read(pot);
        var profile = plugin.oils().bucket(Items.id(held));
        if (profile != null) {
            if (!state.fill(profile.type(), profile.bucketPoints())) { player.sendActionBar(net.kyori.adventure.text.Component.translatable("message.kaleidoscope_grilling.oil_type_mismatch")); return true; }
            ItemStack result = OilPotData.write(pot, state, plugin);
            if (result == null) return true;
            var bucketReturn=OilContainerRefund.prepare(held,player.getGameMode());
            if(deliver(player,before,held,bucketReturn.hand(),result,state,bucketReturn.overflow())&&Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==origin.getWorld())pour(origin.add(.5,.5,.5), state);
            return true;
        }
        if (state.type() != OilPotState.Type.FAT) return true;
        if (held.isEmpty()) {
            int count = state.takeFat(64);
            if (count == 0) return true;
            ItemStack fat = Items.create("kaleidoscopecookery:oil", count);
            ItemStack result = OilPotData.write(pot, state, plugin);
            if (fat == null || result == null) return true;
            if(!deliver(player,before,held,fat,result,state,java.util.List.of()))return true;
        } else if (Items.id(held).equals("kaleidoscopecookery:oil")) {
            int count = state.addFat(held.getAmount());
            if (count == 0) return true;
            ItemStack result = OilPotData.write(pot, state, plugin);
            if (result == null) return true;
            ItemStack remaining=player.getGameMode()==GameMode.CREATIVE?held:held.asQuantity(held.getAmount()-count);
            if(!deliver(player,before,held,remaining,result,state,java.util.List.of()))return true;
        } else return false;
        if(Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==origin.getWorld())origin.getWorld().playSound(origin, Sound.BLOCK_LANTERN_HIT,org.bukkit.SoundCategory.BLOCKS, 1, held.isEmpty() ? .9f : 1.1f);
        return true;
    }
    private boolean deliver(Player player,ItemStack before,ItemStack held,ItemStack remaining,ItemStack result,OilPotState contents,java.util.List<ItemStack> returns){
        if(delivering||!owned())return false;
        var world=blockEntity.world;var state=blockEntity.blockState;long version=revision;Location origin=location();
        java.util.function.BooleanSupplier same=()->owned()&&blockEntity.world==world&&blockEntity.blockState==state&&revision==version&&before.equals(pot);
        ItemStack prepared=result.asOne();HudData nextHud=new HudData(contents.type(),contents.points());
        delivering=true;
        boolean committed;
        try{committed=PreparedPlayerOutput.replaceHand(player,EquipmentSlot.HAND,held,remaining,returns,plugin,
                ()->same.getAsBoolean()&&Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==origin.getWorld()
                        &&com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.forHand(held.isEmpty()),origin)&&same.getAsBoolean(),
                ()->{if(!same.getAsBoolean())return false;pot=prepared;hud=nextHud;revision++;dirty=true;return true;});}
        finally{delivering=false;}
        if(committed)sync();return committed;
    }
    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world,ImmutableBlockState state){
        return createTickerHelper((BlockEntityTicker<OilPotController>)(level,pos,block,controller)->controller.sync());
    }
    public static void pour(Location location, OilPotState state) {
        pour(location,state,SoundCategory.BLOCKS);
    }
    public static void pour(Location location, OilPotState state,SoundCategory category) {
        location.getWorld().playSound(location, state.type() == OilPotState.Type.PREMIUM_CHILI ? Sound.ITEM_BUCKET_EMPTY_LAVA : Sound.ITEM_BUCKET_EMPTY, category, .9f, .8f + .5f * state.points() / 64);
    }
    public void suppressDrops(boolean value) { suppressDrops = value; }
    public static boolean placePrepared(Location location,ImmutableBlockState state,Object token){
        var previous=PREPARING.get();Map<Pending,Object> targets=previous==null?new HashMap<>():previous;Pending key=key(location);
        if(targets.putIfAbsent(key,token)!=null)return false;PREPARING.set(targets);
        try{return CraftEngineBlocks.place(location,state,UpdateFlags.UPDATE_SKIP_ALL_SIDEEFFECTS,false);}
        finally{targets.remove(key);if(previous==null)PREPARING.remove();}
    }
    public boolean prepared(Object token,ImmutableBlockState state,ItemStack expected){
        return pendingDelivery&&pendingToken==token&&owned()&&blockEntity.blockState==state
                &&blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos,false)==blockEntity&&expected.equals(pot);
    }
    public boolean preparing(Object token){return pendingDelivery&&pendingToken==token;}
    public boolean seedPrepared(Object token,ItemStack stack){if(!preparing(token)||!owned())return false;contents(stack);return true;}
    public boolean acceptPrepared(Object token){
        if(!preparing(token)||!owned())return false;pendingDelivery=false;pendingToken=null;suppressDrops=false;dirty=true;return true;
    }
    public void discardPrepared(Object token){if(preparing(token)){pot=null;hud=null;dirty=false;}}
    @Override public void onRemove() {
        model.display.deactivate();
        ItemStack drop = pot;
        pot = null;
        hud = null;
        if (drop != null && !pendingDelivery && !suppressDrops && blockEntity.world != null
                && Boolean.TRUE.equals(location().getWorld().getGameRuleValue(GameRule.DO_TILE_DROPS))) {
            location().getWorld().dropItem(location().add(.5, .5, .5), drop);
        }
    }
    @Override public void saveCustomData(CompoundTag tag) {
        if (pot != null) tag.putString(DATA, Base64.getEncoder().encodeToString(pot.serializeAsBytes()));
        if(pendingDelivery)tag.putBoolean(DATA+"_pending",true);
        tag.putString(DATA+"_facing",facing.name());
    }
    @Override public void loadCustomData(CompoundTag tag) {
        if(delivering||pendingDelivery&&pendingToken!=null)throw new IllegalStateException("Oil pot has an active item transaction");
        revision++;dirty=true;
        try{var loadedFacing=Direction.valueOf(tag.getString(DATA+"_facing","NORTH"));if(loadedFacing.axis().isHorizontal())facing=loadedFacing;}catch(IllegalArgumentException ignored){facing=Direction.NORTH;}
        pendingDelivery=tag.getBoolean(DATA+"_pending",false);pendingToken=null;if(pendingDelivery)suppressDrops=true;
        if (tag.containsKey(DATA)) {
            pot = ItemStack.deserializeBytes(Base64.getDecoder().decode(tag.getString(DATA)));
            if (pot.getAmount() != 1) throw new IllegalArgumentException("Invalid oil pot stack count");
            var state=OilPotData.read(pot);hud=new HudData(state.type(),state.points());
        }
    }
    @Override public void onLoad() {
        if(hasElement())model.display.activate();else model.display.deactivate();
        var preparing=PREPARING.get();if(preparing!=null&&preparing.containsKey(key(location()))){pendingDelivery=true;suppressDrops=true;pendingToken=preparing.get(key(location()));}
        // Command-created empty pots are real containers; tentative item placements must not mint rollback drops.
        if (pot == null && !pendingDelivery && !PLACING.contains(key(location()))) {
            ItemStack empty = Items.create(OilPotData.FALLBACK_EMPTY, 1);
            if (empty != null) pot = OilPotData.write(empty, new OilPotState(OilPotState.Type.FAT, 0), plugin);
        }
        if (pot != null) {if(hud==null){var state=OilPotData.read(pot);hud=new HudData(state.type(),state.points());}dirty=true;sync();}
    }
}
