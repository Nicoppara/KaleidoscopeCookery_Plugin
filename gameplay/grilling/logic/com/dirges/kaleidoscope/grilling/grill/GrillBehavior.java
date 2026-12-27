package com.dirges.kaleidoscope.grilling.grill;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.behavior.WorldlyContainerHolder;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.*;

import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.SupportTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import java.util.List;

public final class GrillBehavior extends BukkitBlockBehavior implements EntityBlock,WorldlyContainerHolder {
    private final KaleidoscopeGrillingPlugin plugin;
    private final List<Key> extinguish;
    public GrillBehavior(BlockDefinition definition,KaleidoscopeGrillingPlugin plugin,ConfigSection config){super(definition);this.plugin=plugin;extinguish=config.getStringList("extinguish_tags").stream().map(Key::of).toList();}
    @Override public void initControllerId(int id){if(id!=0)throw new IllegalArgumentException("Grill requires its first controller slot");}
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity){return new GrillController(entity,plugin);}
    @Override public Object getContainer(Object block,Object[] args){
        var pos=LocationUtils.fromBlockPos(args[2]);var at=new Location(net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy.INSTANCE.getWorld(args[1]),pos.x(),pos.y(),pos.z());
        var controller=com.dirges.kaleidoscope.grilling.pantry.OilPressApi.controller(at,GrillController.class);return controller==null?null:controller.container();
    }
    public static boolean legged(Object level,BlockPos pos){Object below=LocationUtils.toBlockPos(pos.below());Object state=BlockGetterProxy.INSTANCE.getBlockState(level,below);return !BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isFaceSturdy(state,level,below,DirectionProxy.UP,SupportTypeProxy.FULL);}
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state){var pos=context.getClickedPos();var world=(World)context.getLevel().platformWorld();if(!world.isChunkLoaded(pos.x()>>4,pos.z()>>4)||!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4))return null;return state.with(state.<Boolean>getProperty("lit"),false);}
    @Override public void placeMultiState(Object block,Object[] args){
        com.dirges.kaleidoscope.runtime.block.PlacementFacing.apply(args,GrillController.class,GrillController::visualState,plugin.getLogger());
    }
    @Override public Object updateShape(Object block,Object[] args) {
        if(DirectionUtils.fromNMSDirection(args[updateShape$direction])!=Direction.DOWN)return args[0];
        var pos=LocationUtils.fromBlockPos(args[updateShape$blockPos]);var world=LevelProxy.INSTANCE.getWorld(args[updateShape$level]);
        var entity=BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(pos,false);
        var controller=entity==null?null:entity.controller.get(GrillController.class,0);if(controller!=null)controller.legged(legged(args[updateShape$level],pos));
        return args[0];
    }
    @Override public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context,ImmutableBlockState state){
        if(context.getPlayer()==null)return false;var player=(Player)context.getPlayer().platformPlayer();
        if(!Bukkit.isOwnedByCurrentRegion(player)||!player.isValid()||player.isDead()||player.getGameMode()==GameMode.SPECTATOR)return false;
        if(player.getInventory().getItemInMainHand().isEmpty())return true;
        // The source's held extinguisher still operates while crouching, but other held items bypass the grill.
        var lit=state.<Boolean>getProperty("lit");
        return lit!=null&&state.get(lit)&&isExtinguisher(context.getItem());
    }
    private boolean isExtinguisher(Item item){return extinguish.stream().anyMatch(tag->item.hasPluginTag(tag)||item.hasVanillaTag(tag));}
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state) {
        if(!plugin.isEnabled()||context.getPlayer()==null)return InteractionResult.PASS;
        Player player=(Player)context.getPlayer().platformPlayer();var pos=context.getClickedPos();var at=new Location((World)context.getLevel().platformWorld(),pos.x(),pos.y(),pos.z());
        if(!Bukkit.isOwnedByCurrentRegion(player)||!Bukkit.isOwnedByCurrentRegion(at)||player.getWorld()!=at.getWorld()||player.getGameMode()==GameMode.SPECTATOR)return InteractionResult.FAIL;
        var entity=context.getLevel().storageWorld().getBlockEntityAtIfLoaded(pos);var grill=entity==null?null:entity.controller.get(GrillController.class,0);if(grill==null)return InteractionResult.PASS;
        EquipmentSlot hand=context.getHand()==InteractionHand.MAIN_HAND?EquipmentSlot.HAND:EquipmentSlot.OFF_HAND;
        // Loading/normalizing the legs can change the state. Snapshot the interaction afterwards.
        boolean burning=grill.burning();
        var contextValid=grill.inputGuard(player,hand);
        if(!contextValid.getAsBoolean()||!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.forHand(grill.takingOutput(player, hand)),at)||!contextValid.getAsBoolean())return InteractionResult.FAIL;
        var held=ItemStackUtils.wrap(player.getInventory().getItem(hand));
        if(!contextValid.getAsBoolean())return InteractionResult.FAIL;
        if(burning&&isExtinguisher(held)){grill.extinguish(player.isSneaking());return InteractionResult.SUCCESS_AND_CANCEL;}
        if(grill.use(player,hand))return InteractionResult.SUCCESS_AND_CANCEL;
        return contextValid.getAsBoolean()?InteractionResult.PASS:InteractionResult.FAIL;
    }
}
