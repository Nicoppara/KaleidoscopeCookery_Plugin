package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import com.dirges.kaleidoscope.runtime.util.PreparedPlayerOutput;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;

import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.bukkit.world.BukkitContainer;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftInventoryProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.GameRule;
import org.bukkit.entity.Player;
import org.bukkit.entity.HumanEntity;
import org.bukkit.inventory.*;
import java.util.*;

/** Two complete stacks, source side selection and one exclusive irregular item. */
public final class BarCabinetController extends BlockEntityController {
    private final KaleidoscopeTavernPlugin plugin;
    private final Key profile;
    private final boolean comparator;
    private final ItemStack[] items={ItemStack.empty(),ItemStack.empty()};
    private final int[] epochs={0,0};
    private record Removed(ItemStack item,boolean wide,int epoch) { }
    private final Removed[] removed=new Removed[2];
    private record Admission(Key id,CabinetItems.Kind kind,int epoch) { }
    private final Admission[] admitted=new Admission[2];
    private final Object container;
    private final Inventory inventory;
    private final BarCabinetContents contents;
    private boolean wide,dirty=true,busy,destroyed,transientDirty;
    private int lastSignal=-1;
    private long version=-1,contentVersion=-1;
    private long revision;
    public BarCabinetController(BlockEntity entity,KaleidoscopeTavernPlugin plugin,Key profile,boolean comparator) {
        super(entity);this.plugin=plugin;this.profile=profile;this.comparator=comparator;contents=new BarCabinetContents(plugin,entity.pos,profile);
        container=CraftEngine.instance().platform().createContainer(new Container());inventory=CraftInventoryProxy.INSTANCE.newInstance(container);
    }
    private org.bukkit.World world(){return (org.bukkit.World)blockEntity.world.world().platformWorld();}
    private Location location(){return new Location(world(),blockEntity.pos.x()+.5,blockEntity.pos.y()+.5,blockEntity.pos.z()+.5);}
    private boolean valid(){return !destroyed&&plugin.cabinetItems().active()&&blockEntity.world!=null&&blockEntity.isValid()&&world().isChunkLoaded(blockEntity.pos.x()>>4,blockEntity.pos.z()>>4)&&Bukkit.isOwnedByCurrentRegion(world(),blockEntity.pos.x()>>4,blockEntity.pos.z()>>4)&&blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos,false)==blockEntity&&blockEntity.world.getBlockStateAtIfLoaded(blockEntity.pos)==blockEntity.blockState;}
    public boolean owned(){return !busy&&valid();}
    public Object container(){return owned()?container:null;}
    public int signal(){return CabinetLayout.signal(!items[0].isEmpty(),!items[1].isEmpty(),wide);}
    private static ItemStack copy(ItemStack item){return item.isEmpty()?ItemStack.empty():ItemStackUtils.ensureCraftItemStack(item.clone());}
    private void changed(){dirty=true;revision++;if(items[0].isEmpty())wide=false;if(blockEntity.world!=null)blockEntity.world.blockEntityChanged(blockEntity.pos);}
    private void slot(int slot,ItemStack value){items[slot]=copy(value);epochs[slot]++;removed[slot]=null;admitted[slot]=null;changed();}
    public boolean interact(Player player,boolean clickedLeft) {
        if(busy)return true;if(!owned()||!Bukkit.isOwnedByCurrentRegion(player)||player.getWorld()!=world())return false;
        long palette=plugin.cabinetItems().version();ItemStack held=copy(player.getInventory().getItemInMainHand());boolean insert=!held.isEmpty();
        CabinetItems.Kind kind=plugin.cabinetItems().kind(profile,held);if(insert&&kind==CabinetItems.Kind.NONE)return false;
        int index=CabinetLayout.target(insert,clickedLeft,!items[0].isEmpty(),!items[1].isEmpty(),wide,kind==CabinetItems.Kind.IRREGULAR);
        if(index<0)return false;
        ItemStack before=copy(items[index]);boolean wasWide=wide;var snapshot=Arrays.stream(items).map(BarCabinetController::copy).toArray(ItemStack[]::new);
        var sourceWorld=blockEntity.world;var state=blockEntity.blockState;long serial=revision;Location origin=location();
        ItemStack result=insert?copy(held.asQuantity(held.getAmount()-1)):copy(before);
        ItemStack stored=insert?copy(held.asOne()):ItemStack.empty();
        java.util.function.BooleanSupplier same=()->valid()&&blockEntity.world==sourceWorld&&blockEntity.blockState==state&&revision==serial&&wide==wasWide&&Arrays.equals(items,snapshot)&&plugin.cabinetItems().version()==palette;
        busy=true;
        boolean committed;
        try {
            committed=PreparedPlayerOutput.replaceHand(player,EquipmentSlot.HAND,held,result,List.of(),plugin,
                    ()->same.getAsBoolean()&&Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==origin.getWorld()&&com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.OPEN_CONTAINER,origin)
                            &&(insert||com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.PICKUP_CHECK,origin))&&same.getAsBoolean(),
                    ()->{if(!same.getAsBoolean())return false;items[index]=stored;wide=insert&&kind==CabinetItems.Kind.IRREGULAR;epochs[index]++;removed[index]=null;admitted[index]=null;return true;});
        } finally {busy=false;}
        if(!committed)return true;changed();
        if(valid()&&Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==origin.getWorld()) {
            var random=java.util.concurrent.ThreadLocalRandom.current();
            float pitch=(!insert||result.isEmpty()?.8f:.2f)+random.nextFloat()*.2f;
            origin.getWorld().playSound(origin,"minecraft:block.glass.place",.8f+random.nextFloat()*.2f,pitch);
        }
        return true;
    }
    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world,ImmutableBlockState state) {
        return createTickerHelper((BlockEntityTicker<BarCabinetController>)(level,pos,block,controller)->controller.tick());
    }
    private void tick() {
        if(transientDirty){Arrays.fill(removed,null);Arrays.fill(admitted,null);transientDirty=false;}
        if(!dirty&&version==plugin.cabinetItems().version()&&contentVersion==plugin.contentGeneration())return;
        if(!owned()||CraftEngine.instance().isReloading())return;
        if(version!=plugin.cabinetItems().version()||contentVersion!=plugin.contentGeneration()){version=plugin.cabinetItems().version();contentVersion=plugin.contentGeneration();contents.invalidate();}
        long before=revision;
        int signal=signal();if(comparator&&signal!=lastSignal){lastSignal=signal;LevelProxy.INSTANCE.updateNeighbourForOutputSignal(blockEntity.world.world().minecraftWorld(),LocationUtils.toBlockPos(blockEntity.pos),BlockStateUtils.getBlockOwner(blockEntity.blockState.customBlockState().minecraftState()));}
        if(!owned())return;
        contents.rebuild(items,wide,blockEntity.blockState.get(blockEntity.blockState.<Direction>getProperty("facing")));dirty=revision!=before;
    }
    @Override public boolean hasElement(){return true;}
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer){consumer.accept(contents.display);}
    @Override public void preBlockStateChange(ImmutableBlockState state){dirty=true;}
    @Override public void onLoad(){contents.display.activate();dirty=true;tick();}
    @Override public void onUnload(){contents.display.deactivate();Arrays.fill(removed,null);Arrays.fill(admitted,null);transientDirty=false;}
    @Override public void onRemove() {
        destroyed=true;
        contents.display.deactivate();
        ItemStack[] drops={copy(items[0]),copy(items[1])};Arrays.fill(items,ItemStack.empty());wide=false;Arrays.fill(removed,null);Arrays.fill(admitted,null);transientDirty=false;
        if(blockEntity.world!=null&&Boolean.TRUE.equals(world().getGameRuleValue(GameRule.DO_TILE_DROPS)))for(ItemStack drop:drops)if(!drop.isEmpty())world().dropItem(location(),drop);
    }
    @Override public void saveCustomData(CompoundTag tag) {
        var data=new CompoundTag();data.putInt("version",1);data.putBoolean("wide",wide);
        for(int index=0;index<2;index++)if(!items[index].isEmpty())data.putString("slot"+index,Base64.getEncoder().encodeToString(items[index].serializeAsBytes()));
        tag.put("tavern_bar_cabinet",data);
    }
    @Override public void loadCustomData(CompoundTag tag) {
        if(busy)throw new IllegalStateException("Cannot replace cabinet inventory during an item transfer");
        var data=tag.getCompound("tavern_bar_cabinet");if(data==null)return;
        if(data.getInt("version",0)!=1)throw new IllegalArgumentException("Unknown bar cabinet data version");
        var restored=new ItemStack[2];
        for(int index=0;index<2;index++) {
            String encoded=data.getString("slot"+index,"");if(encoded.length()>3_000_000)throw new IllegalArgumentException("Oversized cabinet item");
            restored[index]=encoded.isEmpty()?ItemStack.empty():copy(ItemStack.deserializeBytes(Base64.getDecoder().decode(encoded)));
        }
        System.arraycopy(restored,0,items,0,2);for(int index=0;index<2;index++){epochs[index]++;removed[index]=null;admitted[index]=null;}transientDirty=false;
        wide=data.getBoolean("wide",false)&&!items[0].isEmpty();dirty=true;
    }
    private boolean accepts(int index,ItemStack stack) {
        if(!owned()||index<0||index>1||stack.isEmpty())return false;
        var kind=plugin.cabinetItems().kind(profile,stack);
        boolean accepts=kind!=CabinetItems.Kind.NONE&&CabinetLayout.acceptsSlot(index,kind==CabinetItems.Kind.IRREGULAR,wide,!items[0].isEmpty(),!items[1].isEmpty());
        if(accepts){admitted[index]=new Admission(ItemStackUtils.wrap(stack).id(),kind,epochs[index]);transientDirty=true;}
        return accepts;
    }
    private final class Container implements BukkitContainer,WorldlyContainer,InventoryHolder {
        @Override public int containerSize(){return 2;}
        @Override public boolean isEmpty(){return !owned()||items[0].isEmpty()&&items[1].isEmpty();}
        @Override public Item getItem(int index){return owned()&&index>=0&&index<2&&!items[index].isEmpty()?ItemStackUtils.wrap(items[index]):Item.empty();}
        @Override public Item removeItem(int index,int amount) {
            if(!owned()||index<0||index>1||amount<=0||items[index].isEmpty())return Item.empty();
            ItemStack before=copy(items[index]);boolean wasWide=wide;int count=Math.min(amount,before.getAmount());ItemStack result=before.asQuantity(count);
            slot(index,before.asQuantity(before.getAmount()-count));removed[index]=new Removed(before,wasWide,epochs[index]);transientDirty=true;return ItemStackUtils.wrap(result);
        }
        @Override public Item removeItemNoUpdate(int index){return removeItem(index,Integer.MAX_VALUE);}
        @Override public void setItem(int index,Item value) {
            if(!owned()||index<0||index>1)return;
            ItemStack stack=value.isEmpty()?ItemStack.empty():copy((ItemStack)value.platformItem());var rollback=removed[index];
            if(rollback!=null&&rollback.epoch==epochs[index]&&stack.equals(rollback.item)) {
                slot(index,stack);wide=rollback.wide&&!items[0].isEmpty();return;
            }
            if(stack.isEmpty()){slot(index,stack);return;}
            if(stack.getAmount()>1)throw new IllegalArgumentException("Cabinet slots hold one item");
            var kind=plugin.cabinetItems().kind(profile,stack);Key id=ItemStackUtils.wrap(stack).id();var admission=admitted[index];
            // A validated hopper insertion must survive a CE reload beginning before its setter.
            if(kind==CabinetItems.Kind.NONE&&admission!=null&&admission.epoch==epochs[index]&&admission.id.equals(id))kind=admission.kind;
            if(kind==CabinetItems.Kind.NONE&&!items[index].isEmpty()&&ItemStackUtils.wrap(items[index]).id().equals(id))kind=wide&&index==0?CabinetItems.Kind.IRREGULAR:CabinetItems.Kind.NORMAL;
            boolean irregular=kind==CabinetItems.Kind.IRREGULAR;
            if(kind==CabinetItems.Kind.NONE||!CabinetLayout.acceptsSlot(index,irregular,index!=0&&wide,index!=0&&!items[0].isEmpty(),index!=1&&!items[1].isEmpty()))throw new IllegalArgumentException("Invalid cabinet slot replacement");
            slot(index,stack);wide=irregular||index!=0&&wide;
        }
        @Override public int maxStackSize(){return 1;}
        @Override public void setMaxStackSize(int size){ }
        @Override public void setChanged(){if(owned())changed();}
        @Override public boolean stillValid(net.momirealms.craftengine.core.entity.player.Player player){return owned();}
        @Override public void clearContent(){if(owned()){slot(0,ItemStack.empty());slot(1,ItemStack.empty());}}
        @Override public List<Item> contents(){return List.of(getItem(0),getItem(1));}
        @Override public WorldPosition position(){return blockEntity.world==null?null:new WorldPosition(blockEntity.world.world(),blockEntity.pos.x(),blockEntity.pos.y(),blockEntity.pos.z());}
        @Override public int[] getSlotsForFace(Direction side){return owned()?new int[]{0,1}:new int[0];}
        @Override public boolean canPlaceItem(int index,Item item){return accepts(index,item.isEmpty()?ItemStack.empty():(ItemStack)item.platformItem());}
        @Override public boolean canPlaceItemThroughFace(int index,Item item,Direction side){return canPlaceItem(index,item);}
        @Override public boolean canTakeItemThroughFace(int index,Item item,Direction side){return owned()&&index>=0&&index<2&&items[index].getAmount()==1;}
        @Override public void onOpen(HumanEntity player){ }
        @Override public void onClose(HumanEntity player){ }
        @Override public List<HumanEntity> getViewers(){return List.of();}
        @Override public InventoryHolder getOwner(){return this;}
        @Override public Inventory getInventory(){return inventory;}
    }
}
