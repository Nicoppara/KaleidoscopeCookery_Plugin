package com.dirges.kaleidoscope.grilling.grill;

import com.dirges.kaleidoscope.runtime.block.entity.WorkstationController;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.recipe.StationRecipe;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.grilling.consumption.GrillingListener;
import com.dirges.kaleidoscope.grilling.pantry.SeasoningData;
import com.dirges.kaleidoscope.grilling.skewers.SkewerData;
import com.dirges.kaleidoscope.grilling.pantry.OilPotData;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import static com.dirges.kaleidoscope.grilling.grill.GrillAutomationApi.Status.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.util.Direction;
import com.dirges.kaleidoscope.runtime.block.entity.render.FunctionalBlockModel;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.world.BukkitContainer;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.world.WorldlyContainer;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftInventoryProxy;
import org.bukkit.Material;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.GameMode;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.entity.Player;
import net.kyori.adventure.text.Component;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import java.util.function.BooleanSupplier;
import java.util.ArrayList;
import java.util.List;

public final class GrillController extends WorkstationController {
    @Override protected net.kaleidoscope.lib.api.protection.ProtectionService.Action pickupAction(){return net.kaleidoscope.lib.api.protection.ProtectionService.Action.PICKUP;}

    private final GrillProcess process = new GrillProcess();
    private boolean refreshState=true;
    private boolean seasoned;
    private boolean failed,automating;
    private final GrillAccessLease automation=new GrillAccessLease();
    private Location automationAt;
    public enum Operation { INSERT,OIL,FLIP,SEASON,EXTRACT,IGNITE,EXTINGUISH }
    private int heatTicks;
    private List<String> spices = List.of();
    private final GrillContents contents;
    private final FunctionalBlockModel model;
    private Direction facing=Direction.NORTH;
    private boolean legged;
    private final Object container;
    private final org.bukkit.inventory.Inventory containerInventory;
    private boolean visualCookedChecked;
    private int slots;
    private java.util.UUID ambienceWorld;
    private boolean ambienceLit,ambienceOccupied;
    public record HudData(int count,int phase,int ticks,int flips,boolean seasoned){ }
    public HudData hudData(){return owned()?new HudData(inputs.size(),process.phase,process.age,process.flips,seasoned):null;}

    public GrillController(BlockEntity entity, AddonPlugin plugin) { super(entity, plugin, "grill");contents=new GrillContents((KaleidoscopeGrillingPlugin)plugin,entity.pos);model=new FunctionalBlockModel(plugin,entity.pos);container=CraftEngine.instance().platform().createContainer(new Skewers());containerInventory=CraftInventoryProxy.INSTANCE.newInstance(container); }
    public void visualState(Direction direction){if(direction!=null&&direction.axis().isHorizontal())facing=direction;refreshState=true;if(blockEntity.world!=null)blockEntity.world.blockEntityChanged(blockEntity.pos);}
    public void legged(boolean value){if(legged==value)return;legged=value;changed();}

    private boolean containerReady(){return !automating&&!delivering()&&pending==null&&outputs.isEmpty()&&owned()&&sourceOwned()&&!CraftEngine.instance().isReloading()&&blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos,false)==blockEntity;}
    public Object container(){if(!containerReady())return null;reconcileContainerReferences();return container;}
    public org.bukkit.inventory.Inventory containerInventory(){return containerReady()?containerInventory:null;}
    private void reconcileContainerReferences(){
        int before=slots,index=0;for(int slot=0;slot<3;slot++)if((before&(1<<slot))!=0){if(inputs.get(index).isEmpty()){inputs.remove(index);slots&=~(1<<slot);}else index++;}
        if(before!=slots)changed();
    }
    private ItemStack containerItem(int slot){int index=GrillSlots.index(slots,slot);return index<0?ItemStack.empty():inputs.get(index);}
    private void containerSet(int slot,ItemStack item,boolean dirty){
        int index=GrillSlots.index(slots,slot);if(item.isEmpty()){if(index>=0){inputs.remove(index);slots&=~(1<<slot);}}
        else if(index>=0)inputs.set(index,item);else{inputs.add(Integer.bitCount(slots&((1<<slot)-1)),item);slots|=1<<slot;}
        if(dirty)changed();
    }
    private final class Skewers implements BukkitContainer,WorldlyContainer,org.bukkit.inventory.InventoryHolder {
        private boolean valid(int slot){return slot>=0&&slot<3&&containerReady();}
        @Override public int containerSize(){return 3;}
        @Override public boolean isEmpty(){if(!containerReady())return true;reconcileContainerReferences();return inputs.isEmpty();}
        @Override public Item getItem(int slot){if(!valid(slot))return Item.empty();reconcileContainerReferences();var value=containerItem(slot);return value.isEmpty()?Item.empty():ItemStackUtils.wrap(value);}
        @Override public Item removeItem(int slot,int amount){if(!valid(slot)||amount<1)return Item.empty();reconcileContainerReferences();var before=containerItem(slot);if(before.isEmpty())return Item.empty();int count=Math.min(amount,before.getAmount());var output=before.asQuantity(count);containerSet(slot,before.asQuantity(before.getAmount()-count),true);return ItemStackUtils.wrap(output);}
        @Override public Item removeItemNoUpdate(int slot){if(!valid(slot))return Item.empty();reconcileContainerReferences();var output=containerItem(slot);containerSet(slot,ItemStack.empty(),false);return output.isEmpty()?Item.empty():ItemStackUtils.wrap(output);}
        @Override public void setItem(int slot,Item item){if(!valid(slot))return;reconcileContainerReferences();var value=item==null||item.isEmpty()?ItemStack.empty():(ItemStack)item.platformItem();containerSet(slot,value.isEmpty()?ItemStack.empty():value.asOne(),true);}
        @Override public int maxStackSize(){return 1;}
        @Override public void setChanged(){if(containerReady()){reconcileContainerReferences();changed();}}
        @Override public boolean stillValid(net.momirealms.craftengine.core.entity.player.Player player){if(!containerReady()||player==null)return false;var actor=(org.bukkit.entity.Player)player.platformPlayer();return Bukkit.isOwnedByCurrentRegion(actor)&&actor.isValid()&&actor.getWorld()==location().getWorld()&&actor.getLocation().distanceSquared(location())<=64;}
        @Override public void clearContent(){if(containerReady()){inputs.clear();slots=0;changed();}}
        @Override public List<Item> contents(){return List.of(getItem(0),getItem(1),getItem(2));}
        @Override public void setMaxStackSize(int size){}
        @Override public WorldPosition position(){return blockEntity.world==null?null:new WorldPosition(blockEntity.world.world(),blockEntity.pos);}
        @Override public int[] getSlotsForFace(Direction face){return containerReady()?new int[]{0,1,2}:new int[0];}
        @Override public boolean canPlaceItem(int slot,Item item){return valid(slot);}
        public boolean canTakeItem(Object into,int slot,Item item){return valid(slot);}
        public boolean canTakeItem(net.momirealms.craftengine.core.world.Container into,int slot,Item item){return valid(slot);}
        @Override public boolean canPlaceItemThroughFace(int slot,Item item,Direction face){return valid(slot);}
        @Override public boolean canTakeItemThroughFace(int slot,Item item,Direction face){return valid(slot);}
        @Override public void onOpen(org.bukkit.entity.HumanEntity player){}
        @Override public void onClose(org.bukkit.entity.HumanEntity player){}
        @Override public List<org.bukkit.entity.HumanEntity> getViewers(){return List.of();}
        @Override public org.bukkit.inventory.InventoryHolder getOwner(){return this;}
        @Override public org.bukkit.inventory.Inventory getInventory(){return containerInventory;}
    }

    private Location location(){return new Location((org.bukkit.World)blockEntity.world.world().platformWorld(),blockEntity.pos.x()+.5,blockEntity.pos.y()+.5,blockEntity.pos.z()+.5);}
    private boolean owned(){return plugin.isEnabled()&&blockEntity.world!=null&&Bukkit.isOwnedByCurrentRegion((org.bukkit.World)blockEntity.world.world().platformWorld(),blockEntity.pos.x()>>4,blockEntity.pos.z()>>4)&&blockEntity.isValid();}
    private boolean lit(){var property=blockEntity.blockState.<Boolean>getProperty("lit");return property!=null&&blockEntity.blockState.get(property);}
    public boolean burning(){if(!owned())return false;syncState();return lit();}
    private boolean setState(ImmutableBlockState state) {
        if(!owned())return false;if(state==blockEntity.blockState)return true;
        blockEntity.world.world().setBlockState(blockEntity.pos.x(),blockEntity.pos.y(),blockEntity.pos.z(),state,UpdateFlags.UPDATE_ALL);
        if(!blockEntity.isValid()||blockEntity.world.getBlockStateAtIfLoaded(blockEntity.pos)!=state)return false;
        blockEntity.setBlockState(state);changed();return true;
    }
    private void syncState() {
        if(!refreshState || !owned())return;
        boolean actualLegged=GrillBehavior.legged(blockEntity.world.world().minecraftWorld(),blockEntity.pos);
        if(actualLegged!=legged){legged=actualLegged;changed();}
        refreshState=false;
    }
    private boolean setLit(boolean value){syncState();if(!owned())return false;var fire=blockEntity.blockState.<Boolean>getProperty("lit");if(fire==null)return false;return setState(blockEntity.blockState.with(fire,value));}
    private void sound(String id,float volume,float pitch){if(owned())location().getWorld().playSound(location(),id,org.bukkit.SoundCategory.BLOCKS,volume,pitch);}
    public void extinguish(boolean forceUnlock){
        if(automating||delivering())return;
        syncState();if(!owned()||!lit())return;
        if(forceUnlock)automationForceUnlock();
        if(setLit(false))sound("minecraft:block.fire.extinguish",.5f,2.6f+(java.util.concurrent.ThreadLocalRandom.current().nextFloat()-java.util.concurrent.ThreadLocalRandom.current().nextFloat())*.8f);
    }
    @Override public boolean hasElement(){return true;}
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer){consumer.accept(contents.display);consumer.accept(model.display);}
    @Override protected void processChanged(){contents.invalidate();}
    @Override public void preBlockStateChange(ImmutableBlockState state){contents.invalidate();}
    @Override public void onLoad(){refreshState=true;visualCookedChecked=false;contents.load();model.display.activate();if(automation.owner!=null)trackAutomation();}
    @Override public void onUnload(){untrackAutomation();clearAmbience();contents.unload();model.display.deactivate();}
    private void clearAmbience(){if(ambienceWorld!=null){((KaleidoscopeGrillingPlugin)plugin).grillAmbience().update(ambienceWorld,blockEntity.pos,this,false,false);ambienceWorld=null;}}
    private void updateAmbience(boolean fire){
        boolean occupied=!inputs.isEmpty();
        if(ambienceWorld==null||fire!=ambienceLit||occupied!=ambienceOccupied){
            ambienceWorld=((org.bukkit.World)blockEntity.world.world().platformWorld()).getUID();ambienceLit=fire;ambienceOccupied=occupied;
            ((KaleidoscopeGrillingPlugin)plugin).grillAmbience().update(ambienceWorld,blockEntity.pos,this,fire,occupied);
        }
    }

    @Override
    public boolean insert(ItemStack item) {
        int next=insertionSlots(item);if(next<0)return false;
        int index=GrillSlots.index(next,Integer.numberOfTrailingZeros(next^slots));
        inputs.add(index,item.asOne());slots=next;changed();return true;
    }
    private int insertionSlots(ItemStack item){
        if(automating||delivering()||item==null||item.isEmpty()||process.phase!=0||inputs.size()>=3||pending!=null||!outputs.isEmpty()||!acceptsRaw(item))return -1;
        if(SkewerData.secret(item)&&(SkewerData.cooked(item)||SkewerData.raw(item).size()!=3))return -1;
        return GrillSlots.insert(slots);
    }
    private boolean acceptsRaw(ItemStack item){return plugin.recipes().accepts(station,Items.id(item))||((KaleidoscopeGrillingPlugin)plugin).skewers().raw(item);}

    public static boolean automationRaw(KaleidoscopeGrillingPlugin plugin,ItemStack item){
        return item!=null&&!item.isEmpty()&&(plugin.recipes().accepts("grill",Items.id(item))||plugin.skewers().raw(item))&&(!SkewerData.secret(item)||!SkewerData.cooked(item)&&SkewerData.raw(item).size()==3);
    }
    private boolean automationReady(){return !automating&&!delivering()&&pending==null&&outputs.isEmpty()&&owned()&&sourceOwned()&&!net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading();}
    private long automationTime(){return ((org.bukkit.World) blockEntity.world.world().platformWorld()).getGameTime();}
    private void trackAutomation(){automationAt=location();GrillAutomationApi.trackLoadedLease(this,automationAt,plugin);}
    private void untrackAutomation(){if(automationAt!=null){GrillAutomationApi.untrackExpiredLease(this,automationAt);automationAt=null;}}
    private void expireAutomation(){if(automation.owner != null && automation.expire(automationTime())){untrackAutomation();changed();}}
    public GrillAutomationApi.Snapshot automationSnapshot(){if(!automationReady())return null;expireAutomation();return new GrillAutomationApi.Snapshot(lit(),process.phase,process.flips,inputs.size(),process.cooldown,seasoned,failed,automation.owner);}
    public boolean automationAcquire(java.util.UUID owner){if(!automationReady()||!automation.acquire(owner,automationTime()))return false;trackAutomation();changed();return true;}
    public boolean automationHeartbeat(java.util.UUID owner) {
        if (!automationReady() || automation.owner == null) return false;
        boolean renewed = automation.heartbeat(owner, automationTime());
        if (automation.owner == null) untrackAutomation();
        if (renewed || automation.owner == null) changed();
        return renewed;
    }
    public boolean automationRelease(java.util.UUID owner){if(!automationReady()||!automation.release(owner))return false;untrackAutomation();changed();return true;}
    public boolean automationForceUnlock(){if(!automationReady()||!automation.force(automationTime()))return false;untrackAutomation();changed();return true;}
    private static void replaceStack(ItemStack target,ItemStack source){
        if(target==source)return;if(source.isEmpty()){target.setAmount(0);return;}target.setType(source.getType());if(!target.setItemMeta(source.getItemMeta()))throw new IllegalStateException("Cannot preserve automation item components");target.setAmount(source.getAmount());
    }
    private static final class AutomationDamage {
        static ItemStack apply(ItemStack item,org.bukkit.entity.LivingEntity actor,EquipmentSlot slot){return com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().damageItem(item,actor,slot,1);}
    }
    public GrillAutomationApi.Result automate(Operation action,ItemStack item,org.bukkit.entity.LivingEntity actor,EquipmentSlot slot,boolean simulate,boolean consume){
        if(!automationReady())return GrillAutomationApi.Result.failure(NOT_READY);
        if(action==null||item==null||slot==null)return GrillAutomationApi.Result.failure(INVALID_INPUT);
        if(actor!=null&&(!Bukkit.isOwnedByCurrentRegion(actor)||actor.getWorld()!=location().getWorld()))return GrillAutomationApi.Result.failure(REGION_UNAVAILABLE);
        automating=true;
        try{return switch(action){
            case INSERT->{
                if(!automationRaw((KaleidoscopeGrillingPlugin)plugin,item))yield GrillAutomationApi.Result.failure(INVALID_INPUT);
                if(!lit())yield GrillAutomationApi.Result.failure(NOT_LIT);if(process.phase!=0)yield GrillAutomationApi.Result.failure(WRONG_PHASE);if(inputs.size()>=3)yield GrillAutomationApi.Result.failure(FULL);
                if(!simulate){int next=GrillSlots.insert(slots),index=GrillSlots.index(next,Integer.numberOfTrailingZeros(next^slots));var added=item.asOne();if(consume)item.subtract(1);inputs.add(index,added);slots=next;changed();}yield GrillAutomationApi.Result.success(1);
            }
            case OIL->{
                if(!OilPotData.pot(item)||item.getAmount()!=1)yield GrillAutomationApi.Result.failure(INVALID_INPUT);if(process.phase!=0)yield GrillAutomationApi.Result.failure(WRONG_PHASE);int needed=inputs.size();if(needed==0)yield GrillAutomationApi.Result.failure(EMPTY);
                var oil=OilPotData.read(item);if(oil.points()<needed)yield GrillAutomationApi.Result.failure(INSUFFICIENT_RESOURCE);int heat=((KaleidoscopeGrillingPlugin)plugin).oils().heatTicks(oil.type());
                if(!simulate){if(consume){oil.consume(needed);var next=OilPotData.write(item,oil,(KaleidoscopeGrillingPlugin)plugin);if(next==null)yield GrillAutomationApi.Result.failure(NOT_READY);replaceStack(item,next);}process.oil();heatTicks=heat;changed();}yield GrillAutomationApi.Result.success(needed);
            }
            case FLIP->{
                if(process.phase!=1)yield GrillAutomationApi.Result.failure(WRONG_PHASE);if(process.cooldown>0)yield GrillAutomationApi.Result.failure(COOLDOWN);
                if(!simulate){process.flip();if(process.phase==2){failed=false;for(var input:inputs)SkewerData.ensureCooked(input,(KaleidoscopeGrillingPlugin)plugin);}changed();}yield GrillAutomationApi.Result.success(inputs.size());
            }
            case SEASON->{
                if(!Items.id(item).equals("kaleidoscope_grilling:special_seasoning")||item.getAmount()!=1)yield GrillAutomationApi.Result.failure(INVALID_INPUT);if(process.phase!=2||seasoned)yield GrillAutomationApi.Result.failure(WRONG_PHASE);int needed=inputs.size();if(needed==0)yield GrillAutomationApi.Result.failure(EMPTY);if(16-SeasoningData.used(item)<needed)yield GrillAutomationApi.Result.failure(INSUFFICIENT_RESOURCE);
                ItemStack replacement=ItemStack.empty();if(!simulate){var values=List.copyOf(SeasoningData.ingredients(item));if(consume){var next=SeasoningData.afterUse(item,needed,(KaleidoscopeGrillingPlugin)plugin);if(next==null)yield GrillAutomationApi.Result.failure(NOT_READY);if(Items.id(next).equals(Items.id(item)))replaceStack(item,next);else replacement=next;}seasoned=true;spices=values;changed();}yield new GrillAutomationApi.Result(SUCCESS,needed,ItemStack.empty(),replacement);
            }
            case EXTRACT->{
                if(process.phase!=3&&(process.phase!=2||!seasoned))yield GrillAutomationApi.Result.failure(NOT_READY);if(inputs.isEmpty())yield GrillAutomationApi.Result.failure(EMPTY);var output=buildResult(inputs.getFirst());
                if(!simulate){inputs.removeFirst();slots=GrillSlots.removeFirst(slots,1);if(inputs.isEmpty())reset();changed();}yield new GrillAutomationApi.Result(SUCCESS,1,output,ItemStack.empty());
            }
            case IGNITE->{
                if(item.getType()!=Material.FLINT_AND_STEEL||item.isEmpty())yield GrillAutomationApi.Result.failure(INVALID_INPUT);if(lit())yield GrillAutomationApi.Result.success(0);
                if(!simulate){var event=new BlockIgniteEvent(location().getBlock(),BlockIgniteEvent.IgniteCause.FLINT_AND_STEEL,(org.bukkit.entity.Entity)actor);if(!event.callEvent()||!owned()||!sourceOwned()||!setLit(true))yield GrillAutomationApi.Result.failure(NOT_READY);
                    sound("minecraft:item.flintandsteel.use",1,.8f+java.util.concurrent.ThreadLocalRandom.current().nextFloat()*.4f);
                    if(actor!=null)replaceStack(item,AutomationDamage.apply(item,actor,slot));else{Integer maximum=com.dirges.kaleidoscope.runtime.item.component.Components.get(item,com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes.MAX_DAMAGE);if(maximum!=null&&!com.dirges.kaleidoscope.runtime.item.component.Components.has(item,com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes.UNBREAKABLE)){int next=com.dirges.kaleidoscope.runtime.item.component.Components.getOrDefault(item,com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes.DAMAGE,0)+1;if(next>=maximum)item.subtract(1);else com.dirges.kaleidoscope.runtime.item.component.Components.set(item,com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes.DAMAGE,next);}}
                }yield GrillAutomationApi.Result.success(1);
            }
            case EXTINGUISH->{if(!lit())yield GrillAutomationApi.Result.success(0);if(!simulate){if(!setLit(false))yield GrillAutomationApi.Result.failure(NOT_READY);sound("minecraft:block.fire.extinguish",.5f,2.6f+(java.util.concurrent.ThreadLocalRandom.current().nextFloat()-java.util.concurrent.ThreadLocalRandom.current().nextFloat())*.8f);}yield GrillAutomationApi.Result.success(1);}
        };}finally{automating=false;}
    }

    @Override
    public boolean begin() { return false; }

    @Override
    public void interact(Player player) {
        use(player,EquipmentSlot.HAND);
    }

    public BooleanSupplier inputGuard(Player player,EquipmentSlot hand){
        if(!owned()||!Bukkit.isOwnedByCurrentRegion(player))return ()->false;
        var session=Bukkit.getPlayer(player.getUniqueId());if(session!=null&&session!=player)return ()->false;
        long activation=plugin.activation(),generation=plugin.contentGeneration();
        return inputGuard(player,hand,()->plugin.activation()==activation&&plugin.contentGeneration()==generation
                &&!net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading()&&owned()
                &&Bukkit.isOwnedByCurrentRegion(player)&&Bukkit.getPlayer(player.getUniqueId())==session&&player.getWorld()==location().getWorld());
    }
    static BooleanSupplier inputGuard(Player player,EquipmentSlot hand,BooleanSupplier ready){
        if(hand!=EquipmentSlot.HAND&&hand!=EquipmentSlot.OFF_HAND||!ready.getAsBoolean()||!player.isValid()||player.isDead()||player.getGameMode()==GameMode.SPECTATOR)return ()->false;
        var inventory=player.getInventory();int selected=inventory.getHeldItemSlot();var origin=player.getLocation();var mode=player.getGameMode();
        var held=inventory.getItem(hand);if(held==null)return ()->false;var before=held.clone();
        return ()->ready.getAsBoolean()&&player.isValid()&&!player.isDead()&&player.getGameMode()==mode
                &&player.getInventory()==inventory&&inventory.getHeldItemSlot()==selected&&origin.equals(player.getLocation())&&before.equals(inventory.getItem(hand));
    }

    public boolean takingOutput(Player player, EquipmentSlot hand) {
        return player.getInventory().getItem(hand).isEmpty()
                && (!outputs.isEmpty() || process.phase == 3 || process.phase == 2 && seasoned);
    }

    public boolean use(Player player,EquipmentSlot hand) {
        if(automating||delivering())return true;
        syncState();
        var contextValid=inputGuard(player,hand);if(!contextValid.getAsBoolean())return false;
        ItemStack held = player.getInventory().getItem(hand);
        String id = Items.id(held);
        if (held.isEmpty() && !outputs.isEmpty()) {
            returnItems(player,outputs,outputs.size());
        } else if (held.getType() == Material.FLINT_AND_STEEL) {
            if(lit())return true;var event=new BlockIgniteEvent(location().getBlock(),BlockIgniteEvent.IgniteCause.FLINT_AND_STEEL,player);
            if(!event.callEvent()||!contextValid.getAsBoolean()||!setLit(true))return true;
            if(contextValid.getAsBoolean())player.damageItemStack(hand,1);
            sound("minecraft:item.flintandsteel.use",1,.8f+java.util.concurrent.ThreadLocalRandom.current().nextFloat()*.4f);
        } else if (OilPotData.pot(held)) {
            if(inputs.isEmpty()||process.phase!=0){player.sendActionBar(Component.translatable("message.kaleidoscope_grilling.no_brushable_skewers"));return true;}
            var grilling = (KaleidoscopeGrillingPlugin) plugin;
            ItemStack before=held.clone();var original=copyItems(inputs);int mask=slots,age=process.age,flips=process.flips,cooldown=process.cooldown;long generation=plugin.contentGeneration(),activation=plugin.activation();
            var oil = OilPotData.read(held);
            int duration = grilling.oils().heatTicks(oil.type());
            String brush=oil.type().id.isEmpty()?"canola":oil.type().id;
            if (!oil.consume(inputs.size())) { player.sendActionBar(Component.translatable("message.kaleidoscope_grilling.not_enough_oil")); return true; }
            ItemStack replacement = OilPotData.write(held, oil, grilling);
            if (replacement == null) { return true; }
            if(!replaceHand(player,hand,before,replacement,()->plugin.contentGeneration()==generation&&plugin.activation()==activation&&original.equals(inputs)&&mask==slots&&process.phase==0&&process.age==age&&process.flips==flips&&process.cooldown==cooldown,
                    ()->{if(!process.oil())return false;heatTicks=duration;return true;}))return true;
            grilling.advancements().award(player,"gleaming_with_oil");
            grilling.grillActions().start(player,hand,brush,replacement);
            sound("kaleidoscope_grilling:grill_flip", .75f, 1);
            player.sendActionBar(Component.translatable("message.kaleidoscope_grilling.oiled", Component.text(inputs.size())));
            return true;
        } else if (id.equals("kaleidoscope_grilling:special_seasoning")) {
            if(process.phase!=2||seasoned||inputs.isEmpty()){player.sendActionBar(Component.translatable("message.kaleidoscope_grilling.no_seasonable_skewers"));return true;}
            var grilling = (KaleidoscopeGrillingPlugin) plugin;
            ItemStack before=held.clone();var original=copyItems(inputs);int mask=slots,age=process.age,flips=process.flips,cooldown=process.cooldown;long generation=plugin.contentGeneration(),activation=plugin.activation();var preparedSpices=List.copyOf(SeasoningData.ingredients(held));
            if (16 - SeasoningData.used(held) < inputs.size()) { player.sendActionBar(Component.translatable("message.kaleidoscope_grilling.not_enough_seasoning")); return true; }
            ItemStack replacement = SeasoningData.afterUse(held, inputs.size(), grilling);
            if (replacement == null) { return true; }
            if(!replaceHand(player,hand,before,replacement,()->plugin.contentGeneration()==generation&&plugin.activation()==activation&&original.equals(inputs)&&mask==slots&&process.phase==2&&!seasoned&&process.age==age&&process.flips==flips&&process.cooldown==cooldown,
                    ()->{seasoned=true;spices=preparedSpices;return true;}))return true;
            if(hand==EquipmentSlot.HAND&&Items.id(replacement).equals("kaleidoscope_grilling:special_seasoning"))grilling.grillActions().start(player,hand,"season",replacement);
            sound("kaleidoscope_grilling:season",.85f,1);
            player.sendActionBar(Component.translatable("message.kaleidoscope_grilling.grill_ready_to_take").color(net.kyori.adventure.text.format.NamedTextColor.RED));
            return true;
        } else if (held.isEmpty() && process.phase == 1) {
            if (process.flip()) {if(process.phase==2){failed=false;for(var input:inputs)SkewerData.ensureCooked(input,(KaleidoscopeGrillingPlugin)plugin);}sound("kaleidoscope_grilling:grill_flip",.75f,1);player.sendActionBar(Component.translatable("message.kaleidoscope_grilling.grill_wait_flip",Component.text(process.flips),Component.text(4)));}
        } else if (held.isEmpty() && (process.phase == 3 || process.phase == 2 && seasoned)) {
            var before=copyItems(inputs);int phase=process.phase,mask=slots,heat=heatTicks;boolean wasSeasoned=seasoned;var originalSpices=spices;
            int count = player.isSneaking() ? inputs.size() : 1;
            List<ItemStack> prepared = inputs.subList(0,count).stream().map(this::buildResult).toList();
            if(claim(player,prepared,()->phase==process.phase&&mask==slots&&heat==heatTicks&&wasSeasoned==seasoned&&originalSpices.equals(spices)&&before.equals(inputs),()->{
                inputs.subList(0,count).clear();slots=GrillSlots.removeFirst(slots,count);if(inputs.isEmpty())reset();
            }))sound("kaleidoscope_grilling:pickup_item",.8f,1);
        } else if (!held.isEmpty()&&acceptsRaw(held)&&!lit()) {
            player.sendActionBar(Component.translatable("message.kaleidoscope_grilling.grill_need_heat"));
        } else if (!held.isEmpty()) {
            int next=insertionSlots(held);if(next<0)return false;var before=copyItems(inputs);int previousSlots=slots,index=GrillSlots.index(next,Integer.numberOfTrailingZeros(next^slots));
            ItemStack original=held.clone(),added=original.asOne(),remaining=player.getGameMode()==org.bukkit.GameMode.CREATIVE?original:original.asQuantity(original.getAmount()-1);
            if(!replaceHand(player,hand,original,remaining,()->owned()&&lit()&&process.phase==0&&slots==previousSlots&&before.equals(inputs)&&pending==null&&outputs.isEmpty(),()->{inputs.add(index,added);slots=next;return true;}))return true;
            sound("kaleidoscope_grilling:action_success",.65f,1);
            return true;
        } else if(held.isEmpty()&&process.phase==0&&!inputs.isEmpty())player.sendActionBar(Component.translatable("message.kaleidoscope_grilling.grill_need_oil"));
        else if(held.isEmpty()&&process.phase==2&&!seasoned)player.sendActionBar(Component.translatable("message.kaleidoscope_grilling.grill_need_seasoning"));
        else return false;
        changed();
        return true;
    }

    private List<ItemStack> buildResults() {
        return inputs.stream().map(this::buildResult).toList();
    }
    private ItemStack buildResult(ItemStack input) {
            StationRecipe recipe = plugin.recipes().match(station, List.of(Items.id(input)));
            String resultId = process.phase == 3 ? "kaleidoscope_grilling:dark_grilling"
                    : failed || recipe == null || process.phase != 2 || !seasoned ? "kaleidoscope_grilling:mysterious_skewer" : recipe.result();
            ItemStack result = process.phase == 2 && seasoned && !failed && !SkewerData.secret(input)
                    ? com.dirges.kaleidoscope.grilling.skewers.SkewerCompatApi.customCookedResult(input) : ItemStack.empty();
            if(result.isEmpty()&&process.phase==2&&seasoned&&!failed&&recipe==null){String inferred=((KaleidoscopeGrillingPlugin)plugin).skewers().cookedResult(Items.id(input));if(!inferred.isEmpty())result=Items.create(inferred,1);}
            if (result == null || result.isEmpty()) result = Items.create(resultId, 1);
            if (result == null) throw new IllegalStateException("Unregistered grill result: " + resultId);
            SkewerData.copy(input, result, process.phase == 2 && seasoned&&!failed, (KaleidoscopeGrillingPlugin) plugin);
            if (process.phase == 2 && seasoned&&!failed) SeasoningData.ingredients(result, spices);
            if (process.phase == 2 && seasoned&&!failed) GrillingListener.setHeat(result, ((org.bukkit.World) blockEntity.world.world().platformWorld()).getGameTime() + heatTicks);
            return result;
    }

    @Override
    public void tick() {
        if (automating || delivering() || !owned()) return;
        if (slots != 0) reconcileContainerReferences();
        expireAutomation();
        syncState();
        boolean fire = lit();
        boolean cooking = fire && !inputs.isEmpty();
        process.tick(cooking);
        if (!cooking) { render(fire); return; }
        if (process.ashes()) {
            inputs.clear();
            reset();changed();
            var world = (org.bukkit.World) blockEntity.world.world().platformWorld();
            if (Boolean.TRUE.equals(world.getGameRuleValue(org.bukkit.GameRule.DO_TILE_DROPS))) world.dropItem(
                    new org.bukkit.Location(world, blockEntity.pos.x() + .5, blockEntity.pos.y() + .5, blockEntity.pos.z() + .5),
                    new ItemStack(Material.CHARCOAL, java.util.concurrent.ThreadLocalRandom.current().nextInt(1, 3)));
            if (owned()) render(lit()); // drop callbacks can remove or change the block
            return;
        }
        if (process.age % 20 == 0) changed();
        render(fire);
    }
    private void render(boolean fire) {
        updateAmbience(fire);
        if(!visualCookedChecked){visualCookedChecked=true;if(!failed&&(process.phase==2||process.phase==3&&process.flips>=4)){for(var input:inputs)SkewerData.ensureCooked(input,(KaleidoscopeGrillingPlugin)plugin);changed();}}
        String body = legged
                ? (fire ? "show:kaleidoscope_grilling/grill_legged_lit" : "show:kaleidoscope_grilling/grill_legged")
                : (fire ? "show:kaleidoscope_grilling/grill_flat_lit" : "show:kaleidoscope_grilling/grill_flat");
        float yaw=switch(facing){case EAST->90;case SOUTH->180;case WEST->270;default->0;};
        model.update(body,yaw);
        contents.render(inputs, slots, process.phase, process.flips, facing);
    }

    private void reset() { process.reset();slots=0; seasoned = failed = false; spices = List.of(); heatTicks = 0; }

    @Override
    public void onRemove() {
        untrackAutomation();automation.release(automation.owner);
        clearAmbience();
        contents.unload();model.display.deactivate();
        var drops=new ArrayList<>(outputs);drops.addAll(process.phase>0?buildResults():List.copyOf(inputs));
        inputs.clear();outputs.clear();pending=null;remainder=null;remaining=0;reset();
        // Detach the batch before drop callbacks can remove/re-enter this block again.
        if(blockEntity.world!=null&&Boolean.TRUE.equals(location().getWorld().getGameRuleValue(org.bukkit.GameRule.DO_TILE_DROPS)))for(var item:drops)location().getWorld().dropItem(location(),item);
    }

    @Override
    protected void saveProcess(CompoundTag data) {
        data.putInt("grill_state_version",1);
        data.putBoolean("seasoned", seasoned);
        data.putBoolean("failed",failed);data.putString("automation_owner",automation.owner==null?"":automation.owner.toString());data.putLong("automation_heartbeat",automation.heartbeat);data.putString("automation_blocked_owner",automation.blockedOwner==null?"":automation.blockedOwner.toString());data.putLong("automation_blocked_until",automation.blockedUntil);
        data.putInt("phase", process.phase);
        data.putInt("flips", process.flips);
        data.putInt("age", process.age);
        data.putInt("heat_ticks", heatTicks);
        data.putString("spices", String.join(",", spices));
        data.putInt("flip_cooldown", process.cooldown);
        data.putInt("occupied_slots",slots);
        data.putString("grill_facing",facing.name());data.putBoolean("grill_legged",legged);
    }

    @Override
    protected void loadProcess(CompoundTag data) {
        slots=GrillSlots.restore(data.getInt("occupied_slots"),inputs.size());
        int stateVersion=data.getInt("grill_state_version",0);if(stateVersion!=1)throw new IllegalArgumentException("Unknown grill state data version");
        refreshState=true;
        try{var savedFacing=Direction.valueOf(data.getString("grill_facing","NORTH"));if(savedFacing.axis().isHorizontal())facing=savedFacing;}catch(IllegalArgumentException ignored){facing=Direction.NORTH;}
        legged=data.getBoolean("grill_legged",false);
        seasoned = data.getBoolean("seasoned", false);
        failed=data.getBoolean("failed",false);String owner=data.getString("automation_owner",""),blocked=data.getString("automation_blocked_owner","");automation.owner=owner.isEmpty()?null:java.util.UUID.fromString(owner);automation.heartbeat=data.getLong("automation_heartbeat",0);automation.blockedOwner=blocked.isEmpty()?null:java.util.UUID.fromString(blocked);automation.blockedUntil=data.getLong("automation_blocked_until",0);
        process.phase = Math.clamp(data.getInt("phase", 0), 0, 3);
        process.flips = Math.clamp(data.getInt("flips", 0), 0, 4);
        process.age = Math.max(0, data.getInt("age", 0));
        heatTicks = data.containsKey("heat_ticks") ? Math.clamp(data.getInt("heat_ticks", 0), 0, 1_728_000)
                : (int) Math.clamp(data.getInt("heat_seconds", 30) * 20L, 0, 1_728_000);
        String savedSpices = data.getString("spices", "");
        spices = savedSpices.isEmpty() ? List.of() : java.util.Arrays.stream(savedSpices.split(",")).limit(8).toList();
        process.cooldown = Math.clamp(data.getInt("flip_cooldown", 0), 0, 20);
    }
}
