package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.runtime.block.entity.WorkstationController;
import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import com.dirges.kaleidoscope.runtime.compat.ItemComponentAccess;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.EmptyBlockDefinition;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import com.dirges.kaleidoscope.runtime.util.NativeBlockUpdates;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.*;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

public final class DrinkController extends WorkstationController implements DrinkFurniture.Vessel {
    private record Pending(java.util.UUID world, long pos) { }
    private static final Object PLAYER_PLACEMENT = new Object();
    private static final ThreadLocal<Map<Pending,Object>> PENDING = new ThreadLocal<>();
    private final int maxCount;
    private final String itemId;
    private final String storedItem;
    private final boolean populateDefault;
    private final boolean bottled;
    private final ItemDisplaySlots display;
    private final DrinkFurniture furniture;
    private boolean suppressDrops;
    private boolean dirty = true;
    private boolean pendingDelivery;
    private Object pendingToken;
    private Direction facing;
    public DrinkController(BlockEntity entity, AddonPlugin plugin, int maxCount, boolean bottled, String storedItem, boolean populateDefault, boolean collisionFurniture) {
        super(entity, plugin, "drink"); this.maxCount = maxCount; this.bottled = bottled; itemId = entity.blockState.owner().value().id().asString();
        this.storedItem = storedItem; this.populateDefault = populateDefault;
        facing=entity.blockState.get(entity.blockState.<Direction>getProperty("facing"),Direction.NORTH);
        display = new ItemDisplaySlots(plugin, entity.pos, 1);
        // Light-backed drinks use the furniture for both the visible model and the hitbox.
        furniture = collisionFurniture ? new DrinkFurniture(this, (com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin) plugin) : null;
    }
    public String itemId() { return itemId; }
    public void facing(Direction value){if(value!=null&&value.axis().isHorizontal()){facing=value;dirty=true;changed();}}
    public boolean pendingDelivery(){return pendingDelivery;}
    @Override public Location location() { return new Location((org.bukkit.World) blockEntity.world.world().platformWorld(), blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z()); }
    @Override public boolean furnitureReady() { return !pendingDelivery && !delivering() && owned(); }
    /** The collision furniture's source item is only a display model. Pick the same bottle as an empty-hand take. */
    public Item itemToPickup() {
        if (!furnitureReady()) return null;
        return ItemComponentAccess.wrap(copyTop(inputs));
    }

    static ItemStack copyTop(List<ItemStack> contents) {
        return contents.isEmpty() ? null : contents.getLast().asOne();
    }
    public boolean blocksDirectBreak(Player player) { return furniture != null && furniture.blocksDirectBreak(player); }
    public boolean furnitureAllowsDrops() { return furniture == null || furniture.allowsDrops(); }
    @Override public boolean hasElement() { return true; }
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer) { consumer.accept(display); }
    @Override protected void processChanged() { dirty = true; }
    @Override public void preBlockStateChange(net.momirealms.craftengine.core.block.ImmutableBlockState state) { dirty = true; }
    @Override public void onLoad() {
        var pending = PENDING.get();
        if (pending != null && pending.containsKey(new Pending(((org.bukkit.World) blockEntity.world.world().platformWorld()).getUID(), blockEntity.pos.asLong()))) {
            pendingDelivery = true; suppressDrops = true;pendingToken=pending.get(new Pending(((org.bukkit.World)blockEntity.world.world().platformWorld()).getUID(),blockEntity.pos.asLong()));
        }
        display.activate();
        if (inputs.isEmpty() && !bottled && populateDefault && !pendingDelivery) {
            ItemStack fallback = Items.create(storedItem, 1);
            if (fallback != null && itemId.equals("kaleidoscope_tavern:water_bottle")) fallback.editMeta(org.bukkit.inventory.meta.PotionMeta.class,
                    meta -> meta.setBasePotionType(org.bukkit.potion.PotionType.WATER));
            if (fallback != null) inputs.add(fallback.asOne());
        }
        if(inputs.size()>maxCount||inputs.stream().anyMatch(item->item.getAmount()!=1||!Items.id(item).equals(storedItem)))throw new IllegalArgumentException("Invalid drink group contents");
        dirty = true;render();
    }
    @Override public void onUnload() { if (furniture != null) furniture.unload(); display.deactivate(); }
    @Override public void loadCustomDataFromItem(Item item) {
        if (pendingDelivery && pendingToken != PLAYER_PLACEMENT) return;
        seed((ItemStack) item.platformItem());
        if (pendingToken == PLAYER_PLACEMENT) allowDrops();
    }
    public boolean add(ItemStack item) {
        if (pendingDelivery || delivering() || !owned() || item.isEmpty() || inputs.size() >= maxCount || !Items.id(item).equals(storedItem)) return false;
        inputs.add(item.asOne()); changed(); return true;
    }
    public void seed(ItemStack item) {
        if(delivering())throw new IllegalStateException("Drink group is delivering an item");
        if (!Items.id(item).equals(storedItem)) throw new IllegalArgumentException("Wrong stored item for " + itemId);
        inputs.clear(); inputs.add(item.asOne()); changed();
    }
    private boolean owned(){return sourceOwned()&&blockEntity.world.getBlockStateAtIfLoaded(blockEntity.pos)==blockEntity.blockState&&blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos,false)==blockEntity;}
    // Upstream BottleBlock and GlasswareBlock set AIR on hand pickup. DrinkBlock and
    // projectile shattering use removeBlock, which restores the original fluid.
    static boolean retainWater(boolean waterlogged, boolean manualPickup, boolean bottled) {
        return waterlogged && (!manualPickup || bottled);
    }
    private boolean removeContents(boolean manualPickup){
        var world=blockEntity.world;var original=blockEntity.blockState;boolean previous=suppressDrops,removed=false;suppressDrops=true;
        try{
            boolean wet=original.get(original.<Boolean>getProperty("waterlogged"),false);
            var remainder=org.bukkit.Bukkit.createBlockData(retainWater(wet, manualPickup, bottled)
                    ? org.bukkit.Material.WATER : org.bukkit.Material.AIR);
            removed=LevelWriterProxy.INSTANCE.setBlock(world.world().minecraftWorld(),LocationUtils.toBlockPos(blockEntity.pos),BlockStateUtils.blockDataToBlockState(remainder),UpdateFlags.UPDATE_ALL);return removed;
        }
        catch(RuntimeException failure){
            if(!blockEntity.isValid()&&known(location())&&world.getBlockStateAtIfLoaded(blockEntity.pos)!=original){removed=true;plugin.getLogger().log(java.util.logging.Level.WARNING,"Drink group removed but neighbour callback failed; committed result retained",failure);return true;}
            throw failure;
        }finally{if(removed){inputs.clear();outputs.clear();pending=null;}else suppressDrops=previous;}
    }
    public boolean interact(Player player, InteractionHand hand) {
        if(pendingDelivery)return true;
        if(delivering()||!owned()||!org.bukkit.Bukkit.isOwnedByCurrentRegion(player)||player.getWorld()!=location().getWorld())return false;
        var slot=hand==InteractionHand.MAIN_HAND?org.bukkit.inventory.EquipmentSlot.HAND:org.bukkit.inventory.EquipmentSlot.OFF_HAND;
        Location origin=location();ItemStack held = player.getInventory().getItem(slot).clone();var before=copyItems(inputs);
        java.util.function.BooleanSupplier same=()->!pendingDelivery&&owned()&&before.equals(inputs);
        boolean taking=held.isEmpty();
        if (taking && hand != InteractionHand.MAIN_HAND) return false;
        if (taking) {
            boolean last=before.size()<=1;
            if(!claimConfirmed(player,before.isEmpty()?List.of():List.of(before.getLast()),same,()->{if(last)return removeContents(true);inputs.removeLast();return true;}))return true;
        } else {
            if(inputs.size()>=maxCount||!Items.id(held).equals(storedItem))return false;
            ItemStack added=held.asOne(),remaining=player.getGameMode()==org.bukkit.GameMode.CREATIVE?held:held.asQuantity(held.getAmount()-1);
            if(!replaceHand(player,slot,held,remaining,same,()->{inputs.add(added);return true;}))return true;
        }
        if(org.bukkit.Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==origin.getWorld())
            origin.getWorld().playSound(origin,taking&&!bottled?"minecraft:block.stone.place":"minecraft:block.glass.place",taking&&!bottled?org.bukkit.SoundCategory.PLAYERS:org.bukkit.SoundCategory.BLOCKS,1,taking?1:.8f);
        return true;
    }
    @Override public void interact(Player player){interact(player,InteractionHand.MAIN_HAND);}
    public void suppressDrops() { suppressDrops = true; }
    // Dirty/physics notifications belong after the source commit, not inside its final field update.
    public void allowDrops() { suppressDrops = false; pendingDelivery = false;pendingToken=null; }
    /** A prepared receiver must not mint default drops before the source transaction commits. */
    public static boolean placePending(Location location, net.momirealms.craftengine.core.block.ImmutableBlockState state) {
        return placePending(location,state,UpdateFlags.UPDATE_ALL_IMMEDIATE,PLAYER_PLACEMENT);
    }
    private static boolean placePending(Location location,ImmutableBlockState state,int flags,Object token) {
        var previous = PENDING.get();
        Map<Pending,Object> targets = previous == null ? new HashMap<>() : previous;
        Pending target = new Pending(location.getWorld().getUID(), new net.momirealms.craftengine.core.world.BlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ()).asLong());
        if (targets.putIfAbsent(target,token)!=null) return false;
        PENDING.set(targets);
        try {
            if (!CraftEngineBlocks.place(location, state, flags, false)) return false;
            var entity = net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt(location.getWorld()).storageWorld().getBlockEntityAtIfLoaded(
                    new net.momirealms.craftengine.core.world.BlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ()), true);
            var controller = entity == null ? null : entity.controller.get(DrinkController.class, 0);
            if (controller != null && controller.pendingToken==token && controller.blockEntity.blockState==state) { controller.inputs.clear(); controller.dirty = true; }
            return true;
        }
        finally { targets.remove(target); if (previous == null) PENDING.remove(); }
    }
    public boolean matches(ImmutableBlockState state,ItemStack single){
        return matches(state,List.of(single));
    }
    public boolean matches(ImmutableBlockState state,List<ItemStack> contents){return !pendingDelivery&&owned()&&blockEntity.blockState==state&&inputs.equals(contents)&&outputs.isEmpty()&&pending==null;}
    /** Quiet replacement keeps neighbour callbacks outside the inventory/source commit. */
    public DrinkController replaceWith(ImmutableBlockState next,ItemStack item,java.util.function.BooleanSupplier sourceValid,Runnable recoverCarrier){
        return replaceWith(next,item,sourceValid,()->true,recoverCarrier);
    }
    public DrinkController replaceWith(ImmutableBlockState next,ItemStack item,java.util.function.BooleanSupplier valid,java.util.function.BooleanSupplier commit,Runnable recover){
        if(!sourceOwned())return null;
        return mutate(this,location(),next,item,valid,commit,recover).receiver();
    }
    public boolean removeWith(java.util.function.BooleanSupplier valid,java.util.function.BooleanSupplier commit,Runnable recover){
        if(!sourceOwned())return false;
        return mutate(this,location(),null,null,valid,commit,recover).committed();
    }
    static DrinkController placeWith(Location location,ImmutableBlockState next,ItemStack item,java.util.function.BooleanSupplier valid,java.util.function.BooleanSupplier commit){
        if(!known(location)||!location.getBlock().getType().isAir()||CraftEngineBlocks.getCustomBlockState(location.getBlock())!=null)return null;
        return mutate(null,location,next,item,valid,commit,()->{}).receiver();
    }
    /** The dispenser caller validates CE placement/collision before entering this quiet transaction. */
    public static DrinkController placeDispensed(Location location,ImmutableBlockState next,ItemStack item,java.util.function.BooleanSupplier valid,java.util.function.BooleanSupplier commit){
        if(!known(location))return null;
        var world=net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt(location.getWorld()).storageWorld();
        if(world==null||world.getBlockEntityAtIfLoaded(LocationUtils.toBlockPos(location),false)!=null)return null;
        return mutate(null,location,next,item,valid,commit,()->{}).receiver();
    }
    private record Change(boolean committed,DrinkController receiver){ }
    private static final Change REFUSED=new Change(false,null);
    private static Change mutate(DrinkController previous,Location location,ImmutableBlockState next,ItemStack item,java.util.function.BooleanSupplier valid,java.util.function.BooleanSupplier commit,Runnable recover){
        if(!known(location)||previous!=null&&(previous.pendingDelivery||!previous.sourceOwned()||previous.inputs.size()!=1||!previous.outputs.isEmpty()||previous.pending!=null))return REFUSED;
        var world=net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt(location.getWorld()).storageWorld();var pos=LocationUtils.toBlockPos(location);
        var original=previous==null?null:previous.blockEntity.blockState;var originalCustom=CraftEngineBlocks.getCustomBlockState(location.getBlock());var originalData=location.getBlock().getBlockData();var saved=new CompoundTag();if(previous!=null)previous.saveCustomData(saved);
        var removal=next==null?org.bukkit.Bukkit.createBlockData(original!=null&&original.get(original.<Boolean>getProperty("waterlogged"),false)?org.bukkit.Material.WATER:org.bukkit.Material.AIR):null;
        Object token=new Object();boolean committed=false,removed=false;DrinkController filled=null;
        if(previous!=null){previous.pendingDelivery=true;previous.suppressDrops=true;}
        try{
            if(!valid.getAsBoolean())return REFUSED;
            if(next!=null){
                if(!placePending(location,next,UpdateFlags.UPDATE_SKIP_ALL_SIDEEFFECTS,token))return REFUSED;
                var entity=world.getBlockEntityAtIfLoaded(pos,false);filled=entity==null?null:entity.controller.get(DrinkController.class,0);
                if(filled==null||filled.pendingToken!=token||filled.blockEntity.blockState!=next)return REFUSED;filled.seed(item);if(previous!=null)filled.facing(previous.facing);
            }else{
                if(previous==null||!setQuiet(location,originalData,removal))return REFUSED;
                removed=true;world.getChunkAtIfLoaded(pos).removeBlockEntity(pos);world.setBlockStateAtIfLoaded(pos,EmptyBlockDefinition.STATE);
            }
            if(!valid.getAsBoolean()||!known(location))return REFUSED;
            if(next!=null&&(world.getBlockEntityAtIfLoaded(pos,false)!=filled.blockEntity||filled.blockEntity.blockState!=next||filled.pendingToken!=token||filled.inputs.size()!=1||!filled.inputs.getFirst().equals(item)))return REFUSED;
            if(next==null&&(!location.getBlock().getBlockData().equals(removal)||world.getBlockEntityAtIfLoaded(pos,false)!=null))return REFUSED;
            if(!commit.getAsBoolean())return REFUSED;
            if(filled!=null)filled.allowDrops();committed=true;return new Change(true,filled);
        }finally{
            try{if(!committed){
                boolean restored=previous==null;
                try{
                    if(known(location)){
                        var live=world.getBlockEntityAtIfLoaded(pos,false);var own=live==null?null:live.controller.get(DrinkController.class,0);
                        if(previous!=null&&live==previous.blockEntity&&live.isValid()&&live.blockState==original){previous.allowDrops();restored=true;}
                        else if(own!=null&&own.pendingToken==token&&live.blockState==next||removed&&live==null&&location.getBlock().getBlockData().equals(removal)){
                            if(previous!=null&&placePending(location,original,UpdateFlags.UPDATE_SKIP_ALL_SIDEEFFECTS,token)){
                                var returned=world.getBlockEntityAtIfLoaded(pos,false);var controller=returned==null?null:returned.controller.get(DrinkController.class,0);
                                if(controller!=null&&controller.pendingToken==token&&returned.blockState==original){controller.loadCustomData(saved);controller.allowDrops();restored=true;}
                            }else if(previous==null&&setQuiet(location,location.getBlock().getBlockData(),originalData)){
                                world.getChunkAtIfLoaded(pos).removeBlockEntity(pos);world.setBlockStateAtIfLoaded(pos,originalCustom==null?EmptyBlockDefinition.STATE:originalCustom);
                            }
                        }
                    }
                }catch(RuntimeException failure){if(previous!=null)previous.plugin.getLogger().log(java.util.logging.Level.WARNING,"Cannot restore original drink receiver",failure);}
                if(!restored){if(filled!=null&&filled.pendingToken==token){filled.inputs.clear();filled.dirty=true;}recover.run();}
            }}finally{if(previous!=null)previous.hideIfRemoved();if(filled!=null)filled.hideIfRemoved();}
        }
    }
    private void hideIfRemoved(){
        if (!blockEntity.isValid()) try {
            onUnload();
        } catch (RuntimeException | LinkageError failure) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Cannot hide replaced drink visual; item commit retained", failure);
        }
    }
    private static boolean known(Location location){return location.getWorld().isChunkLoaded(location.getBlockX()>>4,location.getBlockZ()>>4)&&org.bukkit.Bukkit.isOwnedByCurrentRegion(location);}
    public static void publish(Location location,ImmutableBlockState before,ImmutableBlockState after){
        if(!known(location)||CraftEngineBlocks.getCustomBlockState(location.getBlock())!=after)return;
        publishNative(location,before.customBlockState().minecraftState(),after.customBlockState().minecraftState());
    }
    public static void publish(Location location,org.bukkit.block.data.BlockData before,org.bukkit.block.data.BlockData after){
        if(!known(location)||!location.getBlock().getBlockData().equals(after))return;
        publishNative(location,BlockStateUtils.blockDataToBlockState(before),BlockStateUtils.blockDataToBlockState(after));
    }
    private static void publishNative(Location location,Object before,Object after){
        NativeBlockUpdates.publish(location,before,after);
    }
    static boolean setQuiet(Location location,org.bukkit.block.data.BlockData before,org.bukkit.block.data.BlockData after){
        if(!known(location)||!location.getBlock().getBlockData().equals(before))return false;
        var world=net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt(location.getWorld());
        try{return LevelWriterProxy.INSTANCE.setBlock(world.minecraftWorld(),LocationUtils.toBlockPos(location.getBlockX(),location.getBlockY(),location.getBlockZ()),BlockStateUtils.blockDataToBlockState(after),UpdateFlags.UPDATE_SKIP_ALL_SIDEEFFECTS)||location.getBlock().getBlockData().equals(after);}
        catch(RuntimeException failure){if(known(location)&&location.getBlock().getBlockData().equals(after))return true;throw failure;}
    }
    @Override protected void saveProcess(CompoundTag data){data.putBoolean("drink_pending_delivery",pendingDelivery);data.putString("drink_facing",facing.name());}
    @Override protected void loadProcess(CompoundTag data){pendingDelivery=data.getBoolean("drink_pending_delivery",false);suppressDrops=pendingDelivery;try{facing=Direction.valueOf(data.getString("drink_facing",facing.name()));}catch(IllegalArgumentException ignored){facing=Direction.NORTH;}}
    /** Returns complete contents after confirmed removal, or null when the source was retained. */
    public List<ItemStack> shatter() {
        if(pendingDelivery||delivering()||!owned())return null;
        List<ItemStack> contents = inputs.stream().map(ItemStack::asOne).toList();
        return removeContents(false)?contents:null;
    }
    // Bottle models face north. The vanilla item display renderer adds a half-turn
    // after entity rotation, so a south-facing label uses Bukkit yaw zero.
    static float displayYaw(Direction facing) {
        return switch (facing) {
            case SOUTH -> 0;
            case WEST -> 90;
            case NORTH, UP, DOWN -> 180;
            case EAST -> -90;

        };
    }

    private void render() {
        if ((!dirty && (furniture == null || !furniture.needsRefresh())) || !furnitureReady()) return;
        int count = Math.max(1, Math.min(maxCount, inputs.size()));
        String modelName=itemId.startsWith("kaleidoscope_tavern:") ? itemId.substring(itemId.indexOf(':')+1) : itemId.replace(':','/');
        Item helper = Item.byId(Key.of("show:kaleidoscope_tavern/drink/" + modelName + "/" + count));
        if (helper == null) return;
        if (net.momirealms.craftengine.core.util.VersionHelper.isOrAbove1_21_4 && !inputs.isEmpty()) {
            var colors = com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().component(inputs.getFirst(),"minecraft:custom_model_data");
            if (colors != null) com.dirges.kaleidoscope.runtime.item.component.Components.nativeValue(helper.minecraftItem(),"minecraft:custom_model_data", colors);
            if (storedItem.equals("minecraft:potion") && inputs.getFirst().getItemMeta() instanceof org.bukkit.inventory.meta.PotionMeta potion) {
                com.dirges.kaleidoscope.runtime.item.component.Components.nativeValue(helper.minecraftItem(),"minecraft:custom_model_data", Map.of("colors", List.of(com.dirges.kaleidoscope.runtime.util.PotionData.color(potion).asRGB())));
            }
        }
        float yaw = displayYaw(facing);
        if (itemId.equals("kaleidoscope_world_liquor:maotai")) yaw += 180;
        if (furniture != null && furniture.refresh(helper, yaw, count)) {
            display.publish(List.of());
        } else if (dirty) {
            display.publish(List.of(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(helper, new Vector3f(1),
                    new Quaternionf().rotateY((float) Math.toRadians(-yaw)), (byte) 0, -1), new Vector3f())));
        }
        dirty = false;
    }
    @Override public void tick() {
        if (pendingDelivery || delivering()) return;
        render();
    }
    @Override public boolean insert(ItemStack item) { return add(item); }
    @Override public boolean begin() { return false; }
    @Override public void onRemove() {
        if (furniture != null) furniture.unload();
        display.deactivate();
        if(suppressDrops||pendingDelivery||blockEntity.world!=null&&!Boolean.TRUE.equals(location().getWorld().getGameRuleValue(org.bukkit.GameRule.DO_TILE_DROPS))){inputs.clear();outputs.clear();}
        super.onRemove();
    }
}
