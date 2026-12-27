package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.entity.player.*;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.*;

import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import org.bukkit.*;
import org.bukkit.GameMode;

public final class CellarCabinetBehavior extends BarCabinetBehavior {
    public CellarCabinetBehavior(BlockDefinition definition,KaleidoscopeTavernPlugin plugin,ConfigSection data){super(definition,plugin,data);}
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity){return new BottleStorageController(entity,plugin,profile,comparator,automation,BottleStorageLayout.CELLAR);}
    private BottleStorageController cellar(org.bukkit.World world,BlockPos pos) {
        if(!plugin.cabinetItems().active()||!world.isChunkLoaded(pos.x()>>4,pos.z()>>4)||!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4))return null;
        var storage=BukkitAdaptor.adapt(world).storageWorld();var entity=storage==null?null:storage.getBlockEntityAtIfLoaded(pos);return entity==null?null:entity.controller.get(BottleStorageController.class,0);
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        var placed = super.updateStateForPlacement(context, state);
        return BottleStoragePower.place(placed, () -> SignalGetterProxy.INSTANCE.hasNeighborSignal(
                context.getLevel().minecraftWorld(), LocationUtils.toBlockPos(context.getClickedPos())));
    }
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state) {
        if(!plugin.cabinetItems().active()||context.getPlayer()==null||context.getHand()!=InteractionHand.MAIN_HAND)return InteractionResult.PASS;
        var player=(org.bukkit.entity.Player)context.getPlayer().platformPlayer();var pos=context.getClickedPos();var world=(org.bukkit.World)context.getLevel().platformWorld();
        if(player.getGameMode()==GameMode.SPECTATOR||!Bukkit.isOwnedByCurrentRegion(player)||!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.OPEN_CONTAINER,new Location(world,pos.x(),pos.y(),pos.z())))return InteractionResult.FAIL;
        var hit=context.getClickedLocation();int slot=CellarLayout.slot(state.get(facing),context.getClickedFace(),hit.x()-pos.x(),hit.y()-pos.y(),hit.z()-pos.z());if(slot<0)return InteractionResult.FAIL;
        var controller=cellar(world,pos);return controller==null?InteractionResult.PASS:controller.interact(player,slot);
    }
    @Override public void neighborChanged(Object block,Object[] args){var value=cellar(LevelProxy.INSTANCE.getWorld(args[1]),LocationUtils.fromBlockPos(args[2]));if(value!=null)value.powerChanged(SignalGetterProxy.INSTANCE.hasNeighborSignal(args[1],args[2]));}
    @Override public Object getContainer(Object block,Object[] args){if(!automation)return null;var value=cellar(LevelProxy.INSTANCE.getWorld(args[1]),LocationUtils.fromBlockPos(args[2]));return value==null?null:value.container();}
    @Override public int getAnalogOutputSignal(Object block,Object[] args){if(!comparator)return 0;var value=cellar(LevelProxy.INSTANCE.getWorld(args[1]),LocationUtils.fromBlockPos(args[2]));return value==null?0:value.signal();}
}
