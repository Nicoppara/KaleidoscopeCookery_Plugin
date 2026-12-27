package com.dirges.kaleidoscope.tavern.vineyard;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.*;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import java.util.*;

public final class GrapeCropBehavior extends BukkitBlockBehavior implements BonemealableBlock,RandomTickBlock,EntityBlock,
        com.dirges.kaleidoscope.cookery.harvest.HarvestableCrop {
    @Override public boolean harvest(net.momirealms.craftengine.core.world.World world,
            net.momirealms.craftengine.core.world.BlockPos point, ImmutableBlockState state,
            net.momirealms.craftengine.core.entity.player.Player player) {
        Object level = world.minecraftWorld(), pos = LocationUtils.toBlockPos(point);
        var fruit = GrapeAccess.data(level,pos);
        if (fruit == null || fruit.age()!=5 || GrapeAccess.state(level,pos)!=state) return false;
        syncFruit(level,pos,fruit);
        var actor = (org.bukkit.entity.Player) player.platformPlayer();
        var block = ((org.bukkit.World)world.platformWorld()).getBlockAt(point.x(),point.y(),point.z());
        var strain = fruit.strain();
        var drops = new ArrayList<org.bukkit.inventory.ItemStack>();
        if (!player.canInstabuild()) {
            var random = java.util.concurrent.ThreadLocalRandom.current();
            drops.add(GrapeAccess.item("kaleidoscope_tavern:"+strain.fruit,random.nextInt(1,3)));
            if (random.nextFloat()<.3f) drops.add(GrapeAccess.item("kaleidoscope_tavern:green_grape",random.nextInt(1,3)));
        }
        var event = new org.bukkit.event.player.PlayerHarvestBlockEvent(actor,block,org.bukkit.inventory.EquipmentSlot.HAND,drops);
        if (!event.callEvent() || !org.bukkit.Bukkit.isOwnedByCurrentRegion(actor)
                || actor.getWorld()!=block.getWorld() || GrapeAccess.data(level,pos)!=fruit
                || fruit.strain()!=strain || !fruit.harvestOnce()) return false;
        if (!player.canInstabuild() && Boolean.TRUE.equals(block.getWorld().getGameRuleValue(org.bukkit.GameRule.DO_TILE_DROPS))) {
            var center=block.getLocation().add(.5,.5,.5);
            for (var drop:event.getItemsHarvested()) if(drop!=null&&!drop.isEmpty()) block.getWorld().dropItemNaturally(center,drop);
        }
        return true;
    }
    private final KaleidoscopeTavernPlugin plugin;
    private final GrapeRules climates;
    public GrapeCropBehavior(BlockDefinition definition,ConfigSection section,KaleidoscopeTavernPlugin plugin){super(definition);this.plugin=plugin;climates=new GrapeRules(section);}
    @Override public void initControllerId(int id){ }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity){return new GrapeData(entity,plugin);}
    @Override public boolean canRandomlyTick(ImmutableBlockState state){return true;}
    @Override public boolean canSurvive(Object block,Object[] args){
        Object above=LocationUtils.above(args[2]);if(GrapeAccess.outside(args[1],above))return false;if(!GrapeAccess.readable(args[1],above))return true;
        var support=GrapeAccess.state(args[1],above);return support!=null&&support.behavior().getFirst(TrellisBehavior.class)!=null&&TrellisBehavior.planted(args[1],above)&&TrellisBehavior.age(args[1],above)==3;
    }
    @Override public Object updateShape(Object block,Object[] args){return canSurvive(block,new Object[]{args[0],args[updateShape$level],args[updateShape$blockPos]})?args[0]:BlocksProxy.AIR$defaultState;}
    // CE can attach the fruit controller after the spread event has returned.
    public static void syncFruit(Object level,Object pos,GrapeData fruit){
        Object above=LocationUtils.above(pos);
        if(GrapeAccess.outside(level,above)||!GrapeAccess.readable(level,above))return;
        var support=GrapeAccess.state(level,above);
        if(support==null || support.behavior().getFirst(TrellisBehavior.class)==null)return;
        var vine=GrapeAccess.data(level,above);
        if(vine==null || vine.age()!=3)return;
        var strain=fruit.strain().inherited(vine.strain());
        if(strain!=fruit.strain())fruit.update(strain,fruit.age(),false);
    }
    @Override public void randomTick(Object block,Object[] args){var data=GrapeAccess.data(args[1],args[2]);if(data!=null)syncFruit(args[1],args[2],data);if(data!=null&&data.age()<5&&GrapeAccess.randomDouble(args[3])<climates.chance(data.strain(),GrapeAccess.temperature(args[1],args[2])))grow(args[1],args[2],data,args[3]);}
    private void grow(Object level,Object pos,GrapeData data,Object random){int next=Math.min(5,data.age()+1+GrapeAccess.randomInt(random,2));GrapeAccess.changeData(level,pos,data,()->data.age(next));}
    @Override public boolean isValidBonemealTarget(Object block,Object[] args){var data=GrapeAccess.data(args[0],args[1]);return data!=null&&data.age()<5;}
    @Override public boolean isBonemealSuccess(Object block,Object[] args){return true;}
    @Override public void performBonemeal(Object block,Object[] args){var data=GrapeAccess.data(args[0],args[2]);if(data!=null)syncFruit(args[0],args[2],data);if(data!=null&&data.age()<5)grow(args[0],args[2],data,args[1]);}
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state){
        Object level=context.getLevel().minecraftWorld(),pos=LocationUtils.toBlockPos(context.getClickedPos());var data=GrapeAccess.data(level,pos);if(data==null)return InteractionResult.FAIL;
        if(GrapeAccess.shears(context)&&data.age()==5){
            if(GrapeAccess.player(context)==null)return InteractionResult.FAIL;
            syncFruit(level,pos,data);
            var drops=new ArrayList<org.bukkit.inventory.ItemStack>();drops.add(GrapeAccess.item("kaleidoscope_tavern:"+data.strain().fruit,3));
            Object random=LevelProxy.INSTANCE.getRandom(level);if(GrapeAccess.randomFloat(random)<.3f)drops.add(GrapeAccess.item("kaleidoscope_tavern:green_grape",1+GrapeAccess.randomInt(random,2)));
            GrapeAccess.shear(context,state,null,drops,"minecraft:block.beehive.shear");return InteractionResult.SUCCESS_AND_CANCEL;
        }
        if(context.getItem().vanillaId().asString().equals("minecraft:bone_meal")&&data.age()<5&&GrapeAccess.player(context)!=null){context.getPlayer().swingHand(context.getHand());return InteractionResult.SUCCESS;}
        return InteractionResult.PASS;
    }
}
