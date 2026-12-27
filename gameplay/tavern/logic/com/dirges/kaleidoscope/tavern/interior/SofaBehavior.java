package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.world.context.*;

/** The source sofa combines IConnectionBlock, waterlogging and its existing seat lifecycle. */
public final class SofaBehavior extends StoolBehavior {
    private final ConnectedDecorationBehavior connections;
    private final Key models;
    private final boolean palette;
    public SofaBehavior(BlockDefinition definition,StoolSeats seats,ConfigSection config){
        super(definition,seats,config);
        String prefix=config.getString("models","");models=prefix.isEmpty()?null:Key.of(prefix);
        palette=config.getBoolean("palette",false);
        connections=new ConnectedDecorationBehavior(definition,seats.plugin(),SofaBehavior.class,seats::active);
    }
    public ConnectedDecorationBehavior connectionUpdates(){return connections;}
    @Override public net.momirealms.craftengine.core.item.Item itemToPickup(net.momirealms.craftengine.core.world.World world,net.momirealms.craftengine.core.world.BlockPos pos,ImmutableBlockState state,net.momirealms.craftengine.core.entity.player.Player player){
        var entity=net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt((org.bukkit.World)world.platformWorld()).storageWorld().getBlockEntityAtIfLoaded(pos,false);
        var sofa=entity==null?null:entity.controller.get(SofaController.class,0);
        return sofa==null?super.itemToPickup(world,pos,state,player):net.momirealms.craftengine.core.item.Item.byId(Key.of(sofa.itemId()));
    }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity){return models==null?super.createBlockEntityController(entity):new SofaController(entity,seats,seat,models,palette);}
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state){return useWithoutItem(context,state);}
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state){return connections.updateStateForPlacement(context,super.updateStateForPlacement(context,state));}
    @Override public Object updateShape(Object block,Object[] args){return connections.update(args,super.updateShape(block,args));}
    @Override public void onPlace(Object block,Object[] args){connections.onPlace(block,args);}
    @Override public void affectNeighborsAfterRemoval(Object block,Object[] args){connections.affectNeighborsAfterRemoval(block,args);}
}
