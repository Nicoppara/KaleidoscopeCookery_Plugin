package com.dirges.kaleidoscope.tavern.lighting;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.*;

/** The real CE block owns light, water and normal block drops; furniture supplies the source-sized interaction area. */
public final class StringLightsBehavior extends WaterloggedBlockBehavior {
    public final boolean palette;
    @SuppressWarnings("unchecked")
    public StringLightsBehavior(BlockDefinition block,boolean palette) { super(block, (Property<Boolean>) block.getProperty("waterlogged"));this.palette=palette; }
    @Override public net.momirealms.craftengine.core.item.Item itemToPickup(net.momirealms.craftengine.core.world.World world,net.momirealms.craftengine.core.world.BlockPos pos,ImmutableBlockState state,net.momirealms.craftengine.core.entity.player.Player player){
        var at=new Location((World)world.platformWorld(),pos.x(),pos.y(),pos.z());
        var controller=StringLightsController.at(at);var item=controller==null?null:controller.sourceItem();return item==null?super.itemToPickup(world,pos,state,player):item;
    }
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state){
        if(context.getPlayer()==null||context.isSecondaryUseActive())return InteractionResult.PASS;
        var point=context.getClickedPos();var location=new Location((World)context.getLevel().platformWorld(),point.x(),point.y(),point.z());
        if(!Bukkit.isOwnedByCurrentRegion(location))return InteractionResult.FAIL;
        var controller=StringLightsController.at(location);
        return controller==null?InteractionResult.FAIL:controller.dye((org.bukkit.entity.Player)context.getPlayer().platformPlayer(),context.getHand()==net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND?org.bukkit.inventory.EquipmentSlot.HAND:org.bukkit.inventory.EquipmentSlot.OFF_HAND,(org.bukkit.inventory.ItemStack)context.getItem().platformItem(),state);
    }
    @Override public void affectNeighborsAfterRemoval(Object block, Object[] args) {
        super.affectNeighborsAfterRemoval(block, args);
        var pos = LocationUtils.fromBlockPos(args[2]);
        var location = new Location(LevelProxy.INSTANCE.getWorld(args[1]), pos.x(), pos.y(), pos.z());
        if (!Bukkit.isOwnedByCurrentRegion(location)) return;
        var state = CraftEngineBlocks.getCustomBlockState(location.getBlock());
        if (state != null && StringLightRules.light(state.owner().value().id().asString())) return;
        var controller = StringLightsController.at(location);
        if (controller != null) controller.removedFromBlock();
    }
}
