package com.dirges.kaleidoscope.runtime.block.entity;

import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.recipe.StationRecipe;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.PreparedPlayerOutput;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;

import org.bukkit.Bukkit;
import org.bukkit.inventory.EquipmentSlot;
import java.util.function.BooleanSupplier;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import java.util.*;

public class WorkstationController extends BlockEntityController {
    protected final AddonPlugin plugin;
    protected final String station;
    protected final List<ItemStack> inputs = new ArrayList<>();
    protected final List<ItemStack> outputs = new ArrayList<>();
    protected ItemStack pending;
    protected ItemStack remainder;
    protected int remaining;
    private int tickCounter;
    private boolean delivering;
    private long revision;

    public WorkstationController(BlockEntity entity, AddonPlugin plugin, String station) {
        super(entity);
        this.plugin = plugin;
        this.station = station;
    }

    public net.momirealms.craftengine.core.entity.player.InteractionResult use(Player player) {
        interact(player);
        return net.momirealms.craftengine.core.entity.player.InteractionResult.SUCCESS_AND_CANCEL;
    }

    public void interact(Player player) {
        if(delivering||!sourceOwned()||!Bukkit.isOwnedByCurrentRegion(player))return;
        ItemStack held = player.getInventory().getItemInMainHand().clone();
        if (held.isEmpty()) {
            if (!outputs.isEmpty()) {
                returnItems(player,outputs,outputs.size());
            } else if (pending==null && player.isSneaking() && !begin()) {
                returnItems(player,inputs,inputs.size());
            }
        } else {
            ItemStack added=prepareInsertion(held);
            if(added==null)return;
            var before=copyItems(inputs);ItemStack remaining=player.getGameMode()==org.bukkit.GameMode.CREATIVE?held:held.asQuantity(held.getAmount()-1);
            replaceHand(player,EquipmentSlot.HAND,held,remaining,()->pending==null&&outputs.isEmpty()&&before.equals(inputs)&&blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos,false)==blockEntity&&blockEntity.world.getBlockStateAtIfLoaded(blockEntity.pos)==blockEntity.blockState,()->{inputs.add(added);return true;});
        }
    }

    public boolean insert(ItemStack item) {
        ItemStack prepared=prepareInsertion(item);if(prepared==null)return false;inputs.add(prepared);changed();return true;
    }
    protected ItemStack prepareInsertion(ItemStack item){
        if (delivering || pending != null || !outputs.isEmpty() || inputs.size() >= 16
                || item==null||item.isEmpty()||!plugin.recipes().accepts(station, Items.id(item))) return null;
        return item.asOne();
    }

    public boolean begin() {
        if (delivering || pending != null || !outputs.isEmpty()) return false;
        StationRecipe recipe = plugin.recipes().match(station, inputs.stream().map(Items::id).toList());
        if (recipe == null) return false;
        ItemStack result = Items.create(recipe.result(), recipe.count());
        ItemStack extra = recipe.remainder().isEmpty() ? null : Items.create(recipe.remainder(), 1);
        if (result == null || (!recipe.remainder().isEmpty() && extra == null)) return false;
        pending = result;
        remainder = extra;
        remaining = recipe.ticks();
        changed();
        return true;
    }

    public void tick() {
        if (delivering || !plugin.isEnabled() || pending == null) return;
        remaining--;
        if (remaining <= 0) {
            finish();
        } else if (++tickCounter >= 20) {
            tickCounter = 0;
            changed();
        }
    }

    protected void finish() {
        outputs.add(pending);
        if (remainder != null) outputs.add(remainder);
        inputs.clear();
        pending = null;
        remainder = null;
        remaining = 0;
        changed();
    }

    protected final void changed() {
        revision++;
        if (blockEntity.world != null) blockEntity.world.blockEntityChanged(blockEntity.pos);
        processChanged();
    }
    protected void processChanged() { }
    protected final boolean delivering(){return delivering;}
    protected final boolean sourceOwned(){
        if(!plugin.isEnabled()||blockEntity.world==null||!blockEntity.isValid())return false;
        var world=(org.bukkit.World)blockEntity.world.world().platformWorld();return world.isChunkLoaded(blockEntity.pos.x()>>4,blockEntity.pos.z()>>4)&&Bukkit.isOwnedByCurrentRegion(world,blockEntity.pos.x()>>4,blockEntity.pos.z()>>4);
    }
    protected net.kaleidoscope.lib.api.protection.ProtectionService.Action accessAction() {
        return net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT;
    }
    protected Action pickupAction(){return accessAction();}
    protected final boolean pickupAllowed(Player player) {
        return claimAllowed(player,Action.PICKUP_CHECK);
    }
    private boolean claimAllowed(Player player,Action action){
        if(!sourceOwned()||!Bukkit.isOwnedByCurrentRegion(player))return false;var world=(org.bukkit.World)blockEntity.world.world().platformWorld();
        var location=new Location(world,blockEntity.pos.x()+.5,blockEntity.pos.y()+.5,blockEntity.pos.z()+.5);
        if(player.getWorld()!=world||!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,action,location))return false;
        if(!sourceOwned()||!Bukkit.isOwnedByCurrentRegion(player))return false;
        return sourceOwned()&&Bukkit.isOwnedByCurrentRegion(player);
    }
    protected static List<ItemStack> copyItems(List<ItemStack> items){return items.stream().map(ItemStack::clone).toList();}
    protected final boolean returnItems(Player player,List<ItemStack> source,int count){
        var before=copyItems(source);if(count<0||count>before.size())throw new IllegalArgumentException("Invalid workstation return count");
        return claim(player,before.subList(0,count),()->PreparedPlayerOutput.same(before,source),()->source.subList(0,count).clear());
    }
    protected final boolean claim(Player player,List<ItemStack> rewards,BooleanSupplier valid,Runnable remove){return transfer(player,rewards,null,false,pickupAction(),valid,()->{remove.run();return true;});}
    protected final boolean claimConfirmed(Player player,List<ItemStack> rewards,BooleanSupplier valid,BooleanSupplier remove){return transfer(player,rewards,null,false,Action.PICKUP,valid,remove);}
    protected final boolean exchange(Player player,EquipmentSlot hand,ItemStack reward,BooleanSupplier valid,Runnable remove){return transfer(player,List.of(reward),hand,false,accessAction(),valid,()->{remove.run();return true;});}
    protected final boolean consume(Player player,EquipmentSlot hand,List<ItemStack> rewards,BooleanSupplier valid,Runnable remove){return transfer(player,rewards,hand,true,accessAction(),valid,()->{remove.run();return true;});}
    protected final boolean take(Player player,List<ItemStack> rewards,BooleanSupplier valid,BooleanSupplier remove){return transfer(player,rewards,null,false,Action.PICKUP_BLOCK,valid,remove);}
    private boolean transfer(Player player,List<ItemStack> rewards,EquipmentSlot hand,boolean consumeCreative,Action action,BooleanSupplier valid,BooleanSupplier remove){
        return transfer(player,action,valid,remove,(allowed,commit)->hand==null?PreparedPlayerOutput.claim(player,rewards,plugin,allowed,commit)
                :consumeCreative?PreparedPlayerOutput.consume(player,hand,rewards,plugin,allowed,commit)
                :PreparedPlayerOutput.exchange(player,hand,rewards.getFirst(),plugin,allowed,commit));
    }
    protected final boolean replaceHand(Player player,EquipmentSlot hand,ItemStack before,ItemStack after,BooleanSupplier valid,BooleanSupplier remove){
        return transfer(player,before.isEmpty() ? pickupAction() : accessAction(),valid,remove,(allowed,commit)->PreparedPlayerOutput.replaceHand(player,hand,before,after,List.of(),plugin,allowed,commit));
    }
    private boolean transfer(Player player,Action action,BooleanSupplier valid,BooleanSupplier remove,java.util.function.BiFunction<BooleanSupplier,BooleanSupplier,Boolean> publish){
        if(delivering||!sourceOwned())return false;delivering=true;long version=revision;var world=blockEntity.world;var state=blockEntity.blockState;
        BooleanSupplier same=()->sourceOwned()&&revision==version&&blockEntity.world==world&&blockEntity.blockState==state&&valid.getAsBoolean();
        BooleanSupplier commit=()->same.getAsBoolean()&&remove.getAsBoolean();
        BooleanSupplier allowed=()->claimAllowed(player,action)&&same.getAsBoolean();
        try{
            boolean done=publish.apply(allowed,commit);
            if(done&&blockEntity.isValid())changed();return done;
        }finally{delivering=false;}
    }


    public List<ItemStack> contents() { return List.copyOf(inputs); }
    public List<ItemStack> results() { return List.copyOf(outputs); }
    public int remainingTicks() { return remaining; }

    @Override
    public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState state) {
        return createTickerHelper((BlockEntityTicker<WorkstationController>) (level, pos, block, controller) -> controller.tick());
    }

    @Override
    public void onRemove() {
        // Pending output still owns its original inputs; drop only one side of that transaction.
        var drops = new ArrayList<ItemStack>(inputs.size() + outputs.size());
        drops.addAll(inputs);
        drops.addAll(outputs);
        // Detach before spawning: ItemSpawnEvent handlers can re-enter block removal.
        inputs.clear();
        outputs.clear();
        pending = null;
        remainder = null;
        if (blockEntity.world == null) return;
        org.bukkit.World world = (org.bukkit.World) blockEntity.world.world().platformWorld();
        if (!Boolean.TRUE.equals(world.getGameRuleValue(org.bukkit.GameRule.DO_TILE_DROPS))) return;
        Location location = new Location(world, blockEntity.pos.x() + 0.5, blockEntity.pos.y() + 0.5, blockEntity.pos.z() + 0.5);
        for (ItemStack item : drops) world.dropItem(location, item);
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        CompoundTag data = new CompoundTag();
        data.putInt("version", 1);
        data.putInt("remaining", remaining);
        saveItems(data, "input", inputs);
        saveItems(data, "output", outputs);
        if (pending != null) data.putString("pending", encode(pending));
        if (remainder != null) data.putString("remainder", encode(remainder));
        saveProcess(data);
        StationStorage.workstation(plugin.namespace()).write(tag, data);
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        revision++;
        CompoundTag data = StationStorage.workstation(plugin.namespace()).read(tag);
        if (data == null) return;
        loadItems(data, "input", inputs);
        loadItems(data, "output", outputs);
        pending = data.containsKey("pending") ? decode(data.getString("pending")) : null;
        remainder = data.containsKey("remainder") ? decode(data.getString("remainder")) : null;
        remaining = Math.max(0, data.getInt("remaining", 0));
        loadProcess(data);
    }

    protected void saveProcess(CompoundTag data) { }
    protected void loadProcess(CompoundTag data) { }

    private static void saveItems(CompoundTag data, String key, List<ItemStack> items) {
        data.putInt(key + "_count", items.size());
        for (int i = 0; i < items.size(); i++) data.putString(key + i, encode(items.get(i)));
    }

    private static void loadItems(CompoundTag data, String key, List<ItemStack> items) {
        items.clear();
        int count = data.getInt(key + "_count", 0);
        if (count < 0 || count > 16) throw new IllegalArgumentException("Invalid workstation inventory size: " + count);
        for (int i = 0; i < count; i++) items.add(decode(data.getString(key + i)));
    }

    private static String encode(ItemStack item) { return Base64.getEncoder().encodeToString(item.serializeAsBytes()); }
    private static ItemStack decode(String value) { return ItemStack.deserializeBytes(Base64.getDecoder().decode(value)); }
}
