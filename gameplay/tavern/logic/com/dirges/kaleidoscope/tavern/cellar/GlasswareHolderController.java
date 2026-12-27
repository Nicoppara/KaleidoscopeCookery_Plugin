package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.PreparedPlayerOutput;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;

import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import java.util.*;

/** Four one-cup cells, with the source's creative insertion and one-at-a-time extraction. */
public final class GlasswareHolderController extends BlockEntityController {
    private static final String CUP="kaleidoscope_tavern:empty_glassware";
    private final KaleidoscopeTavernPlugin plugin;
    private final ItemStack[] items=new ItemStack[4];
    private final GlasswareHolderContents contents;
    private boolean busy,destroyed,dirty=true;
    private long version=Long.MIN_VALUE;
    public GlasswareHolderController(BlockEntity entity,KaleidoscopeTavernPlugin plugin){super(entity);this.plugin=plugin;Arrays.fill(items,ItemStack.empty());contents=new GlasswareHolderContents(plugin,entity.pos);}
    private org.bukkit.World world(){return (org.bukkit.World)blockEntity.world.world().platformWorld();}
    private Location location(){return new Location(world(),blockEntity.pos.x()+.5,blockEntity.pos.y()+.5,blockEntity.pos.z()+.5);}
    private boolean exists(){return !destroyed&&blockEntity.world!=null&&blockEntity.isValid()&&world().isChunkLoaded(blockEntity.pos.x()>>4,blockEntity.pos.z()>>4)&&Bukkit.isOwnedByCurrentRegion(world(),blockEntity.pos.x()>>4,blockEntity.pos.z()>>4)&&blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos,false)==blockEntity&&blockEntity.world.getBlockStateAtIfLoaded(blockEntity.pos)==blockEntity.blockState;}
    private boolean valid(){return plugin.isEnabled()&&!CraftEngine.instance().isReloading()&&exists();}
    private static ItemStack copy(ItemStack value){return value.isEmpty()?ItemStack.empty():ItemStackUtils.ensureCraftItemStack(value.clone());}
    private void changed(){dirty=true;if(blockEntity.world!=null)blockEntity.world.blockEntityChanged(blockEntity.pos);}
    public InteractionResult interact(Player player,int slot) {
        if(busy||!valid()||!Bukkit.isOwnedByCurrentRegion(player)||player.getWorld()!=world()||slot<0||slot>3)return InteractionResult.PASS;
        ItemStack held=copy(player.getInventory().getItemInMainHand());
        var transfer=GlassHolderLayout.transfer(items[slot].isEmpty()?0:items[slot].getAmount(),held.isEmpty()?0:held.getAmount(),!held.isEmpty()&&Items.id(held).equals(CUP),player.getGameMode()==GameMode.CREATIVE);
        if(transfer.action()==GlassHolderLayout.Action.PASS)return InteractionResult.PASS;
        if(transfer.action()==GlassHolderLayout.Action.OCCUPIED)return InteractionResult.SUCCESS_AND_CANCEL;
        boolean insert=transfer.action()==GlassHolderLayout.Action.PUT;
        if(insert&&held.asOne().serializeAsBytes().length>2_250_000)return InteractionResult.FAIL;
        ItemStack before=copy(items[slot]);var snapshot=Arrays.stream(items).map(GlasswareHolderController::copy).toArray(ItemStack[]::new);
        ItemStack hand=copy((insert?held:before).asQuantity(transfer.hand()));
        ItemStack stored=copy((insert?held:before).asQuantity(transfer.stored()));var sourceWorld=blockEntity.world;var state=blockEntity.blockState;Location origin=location();
        java.util.function.BooleanSupplier same=()->valid()&&blockEntity.world==sourceWorld&&blockEntity.blockState==state&&Arrays.equals(items,snapshot);
        busy=true;boolean committed;
        try{committed=PreparedPlayerOutput.replaceHand(player,org.bukkit.inventory.EquipmentSlot.HAND,held,hand,List.of(),plugin,
                ()->same.getAsBoolean()&&Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==origin.getWorld()&&com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.OPEN_CONTAINER,origin)
                            &&(insert||com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.PICKUP_CHECK,origin))&&same.getAsBoolean(),
                ()->{if(!same.getAsBoolean())return false;items[slot]=stored;return true;});}
        finally{busy=false;}
        if(!committed)return InteractionResult.SUCCESS_AND_CANCEL;changed();tick();
        if(valid()&&Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==origin.getWorld())origin.getWorld().playSound(origin,"minecraft:block.amethyst_block.place",1,1);
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world,ImmutableBlockState state){return createTickerHelper((BlockEntityTicker<GlasswareHolderController>)(level,pos,block,value)->value.tick());}
    private void tick(){long current=plugin.contentGeneration();if(!dirty&&version==current||!valid())return;version=current;contents.rebuild(items,current);dirty=false;}
    @Override public boolean hasElement(){return true;}
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer){consumer.accept(contents.display);}
    @Override public void onLoad(){contents.display.activate();dirty=true;tick();}
    @Override public void onUnload(){contents.display.deactivate();}
    @Override public void onRemove(){if(destroyed)return;destroyed=true;contents.display.deactivate();var drops=Arrays.stream(items).map(GlasswareHolderController::copy).toList();Arrays.fill(items,ItemStack.empty());if(blockEntity.world!=null&&Boolean.TRUE.equals(world().getGameRuleValue(GameRule.DO_TILE_DROPS)))for(var item:drops)if(!item.isEmpty())world().dropItem(location(),item);}
    @Override public void saveCustomData(CompoundTag tag){var data=new CompoundTag();data.putInt("version",1);for(int slot=0;slot<4;slot++)if(!items[slot].isEmpty())data.putString("slot"+slot,Base64.getEncoder().encodeToString(items[slot].serializeAsBytes()));tag.put("tavern_glassware_holder",data);}
    @Override public void loadCustomData(CompoundTag tag) {
        if(busy)throw new IllegalStateException("Cannot replace cup cells during a transfer");
        var data=tag.getCompound("tavern_glassware_holder");if(data==null)return;if(data.getInt("version",0)!=1)throw new IllegalArgumentException("Unknown glassware holder data version");var restored=new ItemStack[4];
        for(int slot=0;slot<4;slot++){String value=data.getString("slot"+slot,"");if(value.length()>3_000_000)throw new IllegalArgumentException("Oversized cup data");restored[slot]=value.isEmpty()?ItemStack.empty():copy(ItemStack.deserializeBytes(Base64.getDecoder().decode(value)));}
        System.arraycopy(restored,0,items,0,4);dirty=true;
    }
}
