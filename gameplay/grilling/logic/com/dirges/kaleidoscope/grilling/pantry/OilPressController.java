package com.dirges.kaleidoscope.grilling.pantry;

import com.dirges.kaleidoscope.grilling.pantry.OilPressApi.InspectionResult;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.block.entity.WorkstationController;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.PreparedEntityOutput;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.world.BukkitContainer;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftInventoryProxy;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.GameRule;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.Particle;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.util.Vector;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class OilPressController extends WorkstationController {
    @Override protected net.kaleidoscope.lib.api.protection.ProtectionService.Action pickupAction(){return net.kaleidoscope.lib.api.protection.ProtectionService.Action.PICKUP_CHECK;}

    private static final String CAKE = "kaleidoscope_grilling:oil_cake";
    private final OilPressProcess process = new OilPressProcess();
    private final Object container;
    private final Inventory inventory;
    private final com.dirges.kaleidoscope.runtime.block.entity.render.FunctionalBlockModel model;
    private boolean dirty = true, suppressDrops, finishing;
    private long lifecycle;
    private long lastFailure = Long.MIN_VALUE;
    private long hudProbeTick=Long.MIN_VALUE;
    private HudTarget hudContainer;
    public record HudData(int cakes,int progress){ }
    public record HudTarget(OilPressContainerApi.TransferResult result,int amount){ }
    public HudData hudData(){return owned()?new HudData(cakes(),process.progress):null;}
    public HudTarget hudContainer(){
        if(!owned())return new HudTarget(new OilPressContainerApi.TransferResult(OilPressContainerApi.Status.REGION_UNAVAILABLE,null,null),-1);
        long now=world().getGameTime();if(hudContainer==null||hudProbeTick!=now){var result=OilPressContainerApi.inspectNearby(location(),4);int amount=-1;if(result.containerPos()!=null){var pos=result.containerPos();var vat=OilPressApi.controller(new Location(world(),pos.x(),pos.y(),pos.z()),VatController.class);if(vat!=null)amount=vat.amount();}hudContainer=new HudTarget(result,amount);hudProbeTick=now;}return hudContainer;
    }
    public OilPressController(BlockEntity entity, AddonPlugin plugin) {
        super(entity, plugin, "oil_press"); container = CraftEngine.instance().platform().createContainer(new Cakes());
        inventory = CraftInventoryProxy.INSTANCE.newInstance(container);
        model=new com.dirges.kaleidoscope.runtime.block.entity.render.FunctionalBlockModel(plugin,entity.pos);
    }
    @Override public boolean hasElement(){return true;}
    @Override public void gatherElements(java.util.function.Consumer<net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement> consumer){consumer.accept(model.display);}
    private KaleidoscopeGrillingPlugin grilling() { return (KaleidoscopeGrillingPlugin) plugin; }
    private org.bukkit.World world() { return (org.bukkit.World) blockEntity.world.world().platformWorld(); }
    private Location location() { return new Location(world(), blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z()); }
    private void playBlockSound(Sound sound,float volume,float pitch) {
        world().playSound(location().add(.5,.5,.5),sound,SoundCategory.BLOCKS,volume,pitch);
    }
    public boolean owned() { return !finishing && !delivering() && sourceOwned(); }
    public Object container() { return owned() ? container : null; }
    private ItemStack stack() { return inputs.isEmpty() ? ItemStack.empty() : inputs.getFirst(); }
    public int cakes() { return stack().getAmount(); }
    @Override public boolean begin() { return false; }
    @Override public boolean insert(ItemStack item) {
        ItemStack next=prepareCake(item);if(next==null)return false;
        inputs.clear(); inputs.add(next); changed(); return true;
    }
    private ItemStack prepareCake(ItemStack item){return !owned()||!Items.id(item).equals(CAKE)||cakes()>=OilPressProcess.CAPACITY?null:Items.create(CAKE,cakes()+1);}
    private int power(ItemStack held) {
        return com.dirges.kaleidoscope.grilling.pantry.OilPressTools.progress(held,plugin.getConfig().getStringList("press-stones"));
    }
    @Override public void interact(Player player) { interact(player, EquipmentSlot.HAND); }
    public void interact(Player player, EquipmentSlot hand) {
        if (!owned() || !Bukkit.isOwnedByCurrentRegion(player)) return;
        if (process.waiting) { inspectForContainer(); return; }
        ItemStack held = player.getInventory().getItem(hand);
        if (held.isEmpty() && !outputs.isEmpty()) { returnItems(player,outputs,outputs.size()); return; }
        if (Items.id(held).equals(CAKE)) {
            ItemStack next=prepareCake(held);
            if(next==null){player.sendActionBar(Component.translatable("message.kaleidoscope_grilling.press_full"));return;}
            var before=copyItems(inputs);ItemStack original=held.clone(),remaining=player.getGameMode()==org.bukkit.GameMode.CREATIVE?original:original.asQuantity(original.getAmount()-1);
            if(replaceHand(player,hand,original,remaining,()->before.equals(inputs)&&!process.waiting,()->{inputs.clear();inputs.add(next);return true;}))playBlockSound(Sound.BLOCK_GRASS_PLACE,.8f,1);
            return;
        }
        int power = power(held);
        if (power > 0) {
            if (cakes() < 4) player.sendActionBar(Component.translatable("message.kaleidoscope_grilling.press_need_full_batch", Component.text(cakes()), Component.text(4)));
            if (process.press(player.getUniqueId(), world().getGameTime(), power, cakes()))
                OilPressAnimation.start(plugin,player,hand,hand==EquipmentSlot.HAND||power(player.getInventory().getItemInMainHand())>0);
            return;
        }
        player.sendActionBar(status());
    }
    private Component status() { return Component.translatable("message.kaleidoscope_grilling.press_status", Component.text(cakes()), Component.text(process.progress), Component.text(16)); }
    public boolean addProgress(int power) { if (!owned() || !process.addProgress(power, cakes())) return false; changed(); return true; }
    public InspectionResult inspectForContainer(){
        if(!owned()||!process.waiting)return InspectionResult.NOT_WAITING;
        return tryFinish()?InspectionResult.COMPLETED:InspectionResult.WAITING;
    }
    @Override public void tick() {
        if(!dirty&&!process.needsTick())return;
        if (!owned()) return;
        if (process.advance()) tryFinish();
        for (UUID playerId : process.impacts(cakes())) {
            playBlockSound(Sound.BLOCK_ANVIL_LAND,1.15f,.82f + ThreadLocalRandom.current().nextFloat() * .12f);
            world().spawnParticle(Particle.CRIT, location().add(.5, .9, .5), 14, .32, .18, .32, .08);
            Player player = Bukkit.getPlayer(playerId); Component status = status();
            if (player != null) net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin, task -> player.sendActionBar(status), null);
            changed();
        }
        sync();
    }
    private boolean tryFinish() {
        if (!owned() || CraftEngine.instance().isReloading() || cakes()!=4 || process.progress<OilPressProcess.REQUIRED&&!process.waiting) return false;
        long activation=plugin.activation(),generation=plugin.contentGeneration();
        var recipe = plugin.recipes().match(station, Collections.nCopies(4, CAKE));
        var fluid = recipe == null ? null : grilling().vatFluids().filled(recipe.result());
        ItemStack residue = recipe == null || recipe.remainder().isEmpty() ? null : Items.create(recipe.remainder(), 4);
        if (fluid == null || !fluid.fluid().equals(OilPressContainerApi.CANOLA) || fluid.amount() != 1000 || recipe.count() > 8 || residue == null) {
            process.noContainer(); changed(); failure("message.kaleidoscope_grilling.press_no_vat"); return false;
        }
        Direction facing = blockEntity.blockState.get(blockEntity.blockState.<Direction>getProperty("facing"), Direction.NORTH);
        Location spawn = location().add(.5 + facing.stepX() * .72, .58, .5 + facing.stepZ() * .72);
        var before=copyItems(inputs);var ownerWorld=blockEntity.world;var state=blockEntity.blockState;long version=lifecycle;
        int progress=process.progress,delay=process.delay;boolean waiting=process.waiting;
        java.util.function.BooleanSupplier same=()->sourceOwned()&&blockEntity.world==ownerWorld&&ownerWorld.getBlockEntityAtIfLoaded(blockEntity.pos,false)==blockEntity
                &&before.equals(inputs)&&process.progress==progress&&process.delay==delay&&process.waiting==waiting;
        java.util.function.BooleanSupplier valid=()->same.getAsBoolean()&&lifecycle==version&&blockEntity.blockState==state&&CraftEngineBlocks.getCustomBlockState(location().getBlock())==state
                &&plugin.activation()==activation&&plugin.contentGeneration()==generation;
        var status=new OilPressContainerApi.Status[]{OilPressContainerApi.Status.REGION_UNAVAILABLE};boolean done=false;finishing=true;
        try{
            status[0]=OilPressContainerApi.probeNearby(location(),recipe.count());
            if(status[0]==OilPressContainerApi.Status.SUCCESS)done=PreparedEntityOutput.give(spawn,residue,plugin,item->{item.setPickupDelay(10);item.setVelocity(new Vector(facing.stepX()*.22,.18,facing.stepZ()*.22));},valid,()->{
                if(!valid.getAsBoolean())return false;changed();status[0]=OilPressContainerApi.insertNearby(location(),recipe.count());
                if(status[0]!=OilPressContainerApi.Status.SUCCESS)return false;
                inputs.clear();process.completed();return true;
            });
        }catch(RuntimeException failure){plugin.getLogger().log(java.util.logging.Level.WARNING,"Oil press output refused; uncommitted inputs retained",failure);}
        finally{finishing=false;if(!done&&same.getAsBoolean()&&!CraftEngine.instance().isReloading()){process.noContainer();changed();}}
        if(!done){
            if(sourceOwned()) {
                if(status[0]==OilPressContainerApi.Status.FULL)failure("message.kaleidoscope_grilling.press_vat_full");
                else if(status[0]==OilPressContainerApi.Status.INCOMPATIBLE)failure("message.kaleidoscope_grilling.press_wrong_vat");
                else if(status[0]==OilPressContainerApi.Status.NO_CONTAINER)failure("message.kaleidoscope_grilling.press_no_vat");
                else failure(Component.text("暂时无法完成出油，油饼已保留；请检查容器和输出限制后再试"));
            }
            return false;
        }
        if(sourceOwned())try{playBlockSound(Sound.BLOCK_PISTON_CONTRACT,.8f,.9f);}catch(RuntimeException failure){plugin.getLogger().log(java.util.logging.Level.WARNING,"Oil press committed but its sound failed",failure);}return true;
    }
    private void failure(String key) { failure(Component.translatable(key)); }
    private void failure(Component message) {
        long now = world().getGameTime(); if (lastFailure != Long.MIN_VALUE && now - lastFailure < 40) return;
        lastFailure = now; var world = world(); var pos = blockEntity.pos;
        for (Player player : Bukkit.getOnlinePlayers()) net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin, task -> {
            var location = player.getLocation();
            if (location.getWorld().equals(world) && location.getX() >= pos.x() - 6 && location.getX() <= pos.x() + 7
                    && location.getY() >= pos.y() - 6 && location.getY() <= pos.y() + 7 && location.getZ() >= pos.z() - 6 && location.getZ() <= pos.z() + 7)
                player.sendActionBar(message);
        }, null);
    }
    @Override protected void processChanged() { dirty = true;hudProbeTick=Long.MIN_VALUE; }
    private void sync() {
        if (!dirty || !owned()) return; dirty = false;
        var state = blockEntity.blockState;
        if(state.getProperty("cake_count")==null){
            var facing=state.get(state.<Direction>getProperty("facing"),Direction.NORTH);
            float yaw=switch(facing){case EAST->90;case SOUTH->180;case WEST->270;default->0;};
            model.update("show:kaleidoscope_grilling/oil_press/"+cakes()+"/"+process.visualStage(),yaw);return;
        }
        var next = state.with(state.<Integer>getProperty("cake_count"), cakes()).with(state.<Integer>getProperty("press_stage"), process.visualStage());
        if (next != state) { CraftEngineBlocks.place(location(), next, false); blockEntity.setBlockState(next); }
    }
    @Override public void onLoad() { lifecycle++;model.display.activate();dirty = true; sync(); }
    @Override public void onUnload() { lifecycle++;model.display.deactivate();process.unload(); }
    public void suppressDrops(boolean value) { suppressDrops = value; }
    @Override public void onRemove() {
        model.display.deactivate();
        process.unload();
        if (suppressDrops || blockEntity.world != null && !Boolean.TRUE.equals(world().getGameRuleValue(GameRule.DO_TILE_DROPS))) { inputs.clear(); outputs.clear(); }
        super.onRemove();
    }
    @Override protected void saveProcess(CompoundTag data) {
        data.putBoolean("source_press", true); data.putInt("progress", process.progress); data.putInt("completion_delay", process.delay); data.putBoolean("waiting_for_container", process.waiting);
    }
    @Override protected void loadProcess(CompoundTag data) {
        lifecycle++;
        if (data.getBoolean("source_press", false)) {
            if (inputs.size() > 1 || !inputs.isEmpty() && (!Items.id(stack()).equals(CAKE) || cakes() < 1 || cakes() > 4)) throw new IllegalArgumentException("Invalid oil press contents");
            process.progress = Math.clamp(data.getInt("progress", 0), 0, 16); process.delay = Math.clamp(data.getInt("completion_delay", 0), 0, 10); process.waiting = data.getBoolean("waiting_for_container", false);
        } else {
            outputs.addAll(inputs); inputs.clear(); pending = null; remainder = null; remaining = 0;
        }
        dirty = true;
    }
    private final class Cakes implements BukkitContainer, WorldlyContainer, InventoryHolder {
        @Override public int containerSize() { return 1; }
        @Override public boolean isEmpty() { return !owned() || stack().isEmpty(); }
        @Override public Item getItem(int slot) { return slot == 0 && owned() ? ItemStackUtils.wrap(stack()) : Item.empty(); }
        @Override public Item removeItem(int slot, int amount) { return Item.empty(); }
        @Override public Item removeItemNoUpdate(int slot) { return Item.empty(); }
        @Override public void setItem(int slot, Item item) {
            if (slot != 0 || !owned() || !item.id().asString().equals(CAKE) || item.count() < cakes() || item.count() > 4) return;
            ItemStack clean = Items.create(CAKE, item.count()); if (clean == null) return;
            inputs.clear(); inputs.add(clean); changed();
        }
        @Override public int maxStackSize() { return 4; }
        @Override public void setChanged() { if (owned()) changed(); }
        @Override public boolean stillValid(net.momirealms.craftengine.core.entity.player.Player player) { return owned(); }
        @Override public void clearContent() { }
        @Override public List<Item> contents() { return List.of(getItem(0)); }
        @Override public void setMaxStackSize(int size) { }
        @Override public WorldPosition position() { return blockEntity.world == null ? null : new WorldPosition(blockEntity.world.world(), blockEntity.pos); }
        @Override public int[] getSlotsForFace(Direction direction) { return owned() ? new int[]{0} : new int[0]; }
        @Override public boolean canPlaceItem(int slot, Item item) { return slot == 0 && owned() && cakes() < 4 && item.id().asString().equals(CAKE); }
        @Override public boolean canPlaceItemThroughFace(int slot, Item item, Direction direction) { return canPlaceItem(slot, item); }
        @Override public boolean canTakeItemThroughFace(int slot, Item item, Direction direction) { return false; }
        @Override public void onOpen(HumanEntity player) { }
        @Override public void onClose(HumanEntity player) { }
        @Override public List<HumanEntity> getViewers() { return List.of(); }
        @Override public InventoryHolder getOwner() { return this; }
        @Override public Inventory getInventory() { return inventory; }
    }
}
