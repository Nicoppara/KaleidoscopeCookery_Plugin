package com.dirges.kaleidoscope.tavern.mixology;

import net.kaleidoscope.lib.api.client.StationPreview;

import com.dirges.kaleidoscope.runtime.block.entity.WorkstationController;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.Bukkit;
import java.util.*;

/** A placed shaker is a three-slot filling vessel; shaking is performed while held. */
public final class ShakerController extends WorkstationController implements DrinkFurniture.Vessel, StationPreview {
    private record Chunk(UUID world,int x,int z) {}
    private static final Map<Chunk,Integer> loaded=new java.util.concurrent.ConcurrentHashMap<>();
    private Chunk indexedChunk;
    public static boolean anyLoaded(){return !loaded.isEmpty();}
    public static boolean present(org.bukkit.World world,int minX,int minZ,int maxX,int maxZ){
        if(loaded.isEmpty())return false;
        UUID id=world.getUID();
        for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++)
            if(loaded.containsKey(new Chunk(id,x,z)))return true;
        return false;
    }
    private void unindex(){
        if(indexedChunk==null)return;
        loaded.computeIfPresent(indexedChunk,(id,n)->n==1?null:n-1);
        indexedChunk=null;
    }
    private boolean initialized, suppressDrops, removed;
    private final DrinkFurniture furniture;
    private long displayedGeneration=Long.MIN_VALUE;
    private long animationStart=Long.MIN_VALUE;
    private net.kyori.adventure.text.Component ingredientHint;
    private long hintGeneration=Long.MIN_VALUE;
    public ShakerController(BlockEntity entity, AddonPlugin plugin) {
        super(entity, plugin, "shaker");
        furniture = new DrinkFurniture(this, tavern());
    }
    @Override public boolean furnitureReady(){
        return initialized && !removed && !delivering() && sourceOwned()
                && blockEntity.world.getBlockStateAtIfLoaded(blockEntity.pos)==blockEntity.blockState
                && blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos,false)==blockEntity;
    }
    @Override public Item itemToPickup(){
        // Creative pick must never duplicate the contents of a placed vessel.
        return furnitureReady() ? ShakerElement.emptyShaker() : null;
    }
    public boolean blocksDirectBreak(Player player){return furniture.blocksDirectBreak(player);}
    public boolean furnitureAllowsDrops(){return furniture.allowsDrops();}
    @Override protected void processChanged(){ingredientHint=null;}
    public net.kyori.adventure.text.Component ingredientHint(){
        if(!sourceOwned())return net.kyori.adventure.text.Component.empty();
        long generation=plugin.contentGeneration();
        if(ingredientHint==null||hintGeneration!=generation){ingredientHint=com.dirges.kaleidoscope.tavern.mixology.ShakerOverlay.ingredients(inputs,tavern().cocktailIngredients());hintGeneration=generation;}
        return ingredientHint;
    }
    @Override public void onLoad(){
        if (!ShakerItemBehavior.placing(blockEntity)) initialized = true;
        if(indexedChunk==null){
            indexedChunk=new Chunk(location().getWorld().getUID(),blockEntity.pos.x()>>4,blockEntity.pos.z()>>4);
            loaded.merge(indexedChunk,1,Integer::sum);
        }
        ingredientHint=null;
        animationStart=Long.MIN_VALUE;
        displayedGeneration=Long.MIN_VALUE;
    }
    @Override public void onUnload(){
        unindex();
        ingredientHint=null;
        animationStart=Long.MIN_VALUE;
        furniture.unload();
    }
    @Override public Location location() { return new Location((org.bukkit.World) blockEntity.world.world().platformWorld(), blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z()); }
    private KaleidoscopeTavernPlugin tavern() { return (KaleidoscopeTavernPlugin) plugin; }
    @Override public void loadCustomDataFromItem(Item item) {
        ItemStack stack = (ItemStack) item.platformItem();
        var ingredients = ShakerData.ingredients(stack);
        var result = ShakerData.result(stack);
        inputs.clear(); inputs.addAll(ingredients); pending = result; remaining = 0;
        initialized = true;
        changed();
    }
    private ItemStack prepareIngredient(ItemStack item) {
        if(!initialized||removed||delivering()||!sourceOwned())return null;
        var ingredient = tavern().cocktailIngredients().get(Items.id(item));
        if (pending != null || inputs.size() >= 3 || ingredient == null || DrinkData.quality(item) < tavern().brewingSettings().shaker().requiredQuality(ingredient.minimumQuality())) return null;
        var added=item.asOne();var next = new ArrayList<>(inputs); next.add(added);
        var packed = Items.create("kaleidoscope_tavern:shaker", 1);
        if (packed == null) return null;
        ShakerData.write(packed, next, null, tavern().cocktailIngredients(), tavern().brewingSettings().shaker().minimumIngredients());
        return added;
    }
    @Override public boolean insert(ItemStack item) {
        var before=copyItems(inputs);var added=prepareIngredient(item);
        if(added==null||!sourceOwned()||pending!=null||!before.equals(inputs))return false;
        inputs.add(added);animationStart=location().getWorld().getGameTime();changed();return true;
    }
    @Override public net.momirealms.craftengine.core.entity.player.InteractionResult use(Player player) {
        ItemStack held=player.getInventory().getItemInMainHand();
        if(!held.isEmpty()&&tavern().cocktailIngredients().get(Items.id(held))==null)return net.momirealms.craftengine.core.entity.player.InteractionResult.PASS;
        return super.use(player);
    }
    @Override public void interact(Player player) {
        if(!initialized||removed||delivering()||!sourceOwned()||!Bukkit.isOwnedByCurrentRegion(player))return;
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.isEmpty()) {
            var originalInputs=copyItems(inputs);var originalOutputs=copyItems(outputs);var originalPending=pending==null?null:pending.clone();
            ItemStack shaker = packed();
            if (shaker == null) { return; }
            var location = location();
            var rewards=new ArrayList<ItemStack>();rewards.add(shaker);rewards.addAll(originalOutputs);
            if(!take(player,rewards,()->originalInputs.equals(inputs)&&originalOutputs.equals(outputs)&&Objects.equals(originalPending,pending),this::removeForPickup))return;
            player.getWorld().playSound(location, "minecraft:block.lantern.break", org.bukkit.SoundCategory.BLOCKS, 1, 1); return;
        }
        var ingredient = tavern().cocktailIngredients().get(Items.id(held));
        if (ingredient == null) return;
        if (DrinkData.quality(held) < tavern().brewingSettings().shaker().requiredQuality(ingredient.minimumQuality())) {
            player.sendMessage(net.kyori.adventure.text.Component.translatable("message.kaleidoscope_tavern.shaker.brew_level_too_low"));
            return;
        }
        ItemStack container = ingredient.container().isEmpty() ? null : Items.create(ingredient.container(), 1);
        if (!ingredient.container().isEmpty() && container == null) { return; }
        var before=copyItems(inputs);var added=prepareIngredient(held);
        if (added==null) { return; }
        // The original consumes one portion and returns its container immediately, including creative.
        long start=location().getWorld().getGameTime();
        if(!consume(player,EquipmentSlot.HAND,container==null?List.of():List.of(container),()->pending==null&&before.equals(inputs),()->{inputs.add(added);animationStart=start;}))return;
        var location = location().add(0.5, 0.75, 0.5);
        player.getWorld().playSound(location, container == null ? "minecraft:entity.item_frame.add_item" : "minecraft:item.bottle.empty", org.bukkit.SoundCategory.BLOCKS, 0.75f, 1);
        player.getWorld().spawnParticle(Particle.BUBBLE_POP, location, 8, 0.2, 0.3, 0.2, 0);
    }
    private boolean removeForPickup(){
        var world=blockEntity.world;var original=blockEntity.blockState;boolean removed=false;suppressDrops=true;
        try{
            removed=LevelProxy.INSTANCE.removeBlock(world.world().minecraftWorld(),LocationUtils.toBlockPos(blockEntity.pos),false);return removed;
        }catch(RuntimeException failure){
            // A neighbour callback can throw after removal; never undo a delivered copy if its source is gone.
            if(!blockEntity.isValid()&&Bukkit.isOwnedByCurrentRegion(location())&&location().getWorld().isChunkLoaded(blockEntity.pos.x()>>4,blockEntity.pos.z()>>4)&&world.getBlockStateAtIfLoaded(blockEntity.pos)!=original){
                removed=true;plugin.getLogger().log(java.util.logging.Level.WARNING,"Shaker removed but its neighbour callback failed; prepared contents retained",failure);return true;
            }
            throw failure;
        }finally{if(removed){inputs.clear();outputs.clear();pending=null;}else suppressDrops=false;}
    }
    private ItemStack packed() {
        ItemStack shaker = Items.create("kaleidoscope_tavern:shaker", 1);
        if (shaker != null) ShakerData.write(shaker, inputs, pending, tavern().cocktailIngredients(), tavern().brewingSettings().shaker().minimumIngredients());
        return shaker;
    }
    public void suppressDrops(boolean suppress) { suppressDrops = suppress; }
    @Override public boolean begin() { return false; }
    @Override public void tick() {
        if(!initialized||removed||delivering()||!sourceOwned())return;
        long generation=plugin.contentGeneration();
        if(animationStart==Long.MIN_VALUE && generation==displayedGeneration && !furniture.needsRefresh())return;
        if(!furnitureReady())return;
        long age=animationStart==Long.MIN_VALUE ? -1 : location().getWorld().getGameTime()-animationStart;
        var model=ShakerElement.frame(age);
        if(model!=null)furniture.refresh(model,0,1);
        displayedGeneration=generation;
        if(age>=ShakerTransform.DURATION)animationStart=Long.MIN_VALUE;
    }
    @Override public void onRemove() {
        if (removed) return;
        unindex();
        removed = true;
        try {
            if (!initialized || suppressDrops || blockEntity.world == null
                    || !com.dirges.kaleidoscope.runtime.compat.WorldGameRules.blockDrops(location().getWorld())) return;
            ItemStack shaker = packed();
            if (shaker == null) throw new IllegalStateException("Cannot return a shaker while its CE item is unavailable");
            var extras = new ArrayList<>(outputs);
            inputs.clear(); outputs.clear(); pending = null;
            var location = location().add(0.5, 0.5, 0.5);
            location.getWorld().dropItem(location, shaker);
            for (ItemStack extra : extras) location.getWorld().dropItem(location, extra);
        } finally { furniture.unload(); }
    }
    @Override protected void saveProcess(CompoundTag data) { data.putBoolean("shaker_native", true); }
    @Override protected void loadProcess(CompoundTag data) {
        initialized=true;
        ingredientHint=null;
        remaining = 0;
    }

    @Override public String preview(Player viewer, Output out) {
        if (!initialized || removed || !sourceOwned()) return "";
        if (pending != null && !pending.isEmpty()) {
            out.item(pending);
            return "雪克杯 · 可倒入空酒杯";
        }
        inputs.forEach(out::item);
        return inputs.size() < tavern().brewingSettings().shaker().minimumIngredients()
                ? "雪克杯 · 添加原料" : "雪克杯 · 可摇制";
    }
}
