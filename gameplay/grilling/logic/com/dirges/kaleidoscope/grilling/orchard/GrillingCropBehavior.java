package com.dirges.kaleidoscope.grilling.orchard;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import io.papermc.paper.event.entity.EntityInsideBlockEvent;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.block.behavior.CropBlockBehavior;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.block.CraftBlockProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.event.CraftEventFactoryProxy;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.util.RandomSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import org.bukkit.*;
import org.bukkit.block.data.type.Farmland;
import org.bukkit.entity.Ravager;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.block.BlockPhysicsEvent;

import java.lang.reflect.Method;

public final class GrillingCropBehavior extends BukkitBlockBehavior implements RandomTickBlock, BonemealableBlock {
    private final Property<Integer> age;
    private final Property<Boolean> red;
    private final CropBlockBehavior bonemeal;
    private final KaleidoscopeGrillingPlugin plugin;
    private static final Method NEXT_INT = method(RandomSourceProxy.CLASS, "nextInt", int.class);
    private static final Method NEXT_FLOAT = method(RandomSourceProxy.CLASS, "nextFloat");
    private static final Method DESTROY = method(LevelProxy.CLASS, "destroyBlock", BlockPosProxy.CLASS, boolean.class, EntityProxy.CLASS);

    public GrillingCropBehavior(BlockDefinition block, ConfigSection section,KaleidoscopeGrillingPlugin plugin) {
        super(block);
        this.plugin=plugin;
        age = BlockBehaviorFactory.getProperty(section.path(), block, "age", Integer.class);
        if (!(age instanceof net.momirealms.craftengine.core.block.property.IntegerProperty range) || range.min != 0 || range.max != 7)
            throw new IllegalArgumentException("Grilling crops require age 0..7");
        red = BlockBehaviorFactory.getOptionalProperty(block, "red_variant", Boolean.class);
        bonemeal = CropBlockBehavior.FACTORY.create(block, section);
    }

    @Override public boolean canRandomlyTick(ImmutableBlockState state) { return plugin.isEnabled()&&state.get(age) < 7; }

    @Override public boolean canSurvive(Object block, Object[] args) {
        Object level = args[1], pos = args[2];
        var ground = BlockStateUtils.fromBlockData(BlockGetterProxy.INSTANCE.getBlockState(level, LocationUtils.below(pos)));
        return red != null && ground.getMaterial() == Material.SOUL_SAND
                || ground.getMaterial() == Material.FARMLAND && CropBlockBehavior.getRawBrightness(level, pos) >= 8;
    }

    @Override public Object updateShape(Object block, Object[] args) {
        Object level = args[updateShape$level], pos = args[updateShape$blockPos];
        if (canSurvive(block, new Object[]{args[0], level, pos})) return args[0];
        if (LevelProxy.CLASS.isInstance(level)) {
            var target = CraftBlockProxy.INSTANCE.at(level, pos);
            if (!new BlockPhysicsEvent(target, BlockStateUtils.fromBlockData(args[0])).callEvent()) return args[0];
        }
        return BlocksProxy.AIR$defaultState;
    }

    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        if (red == null) return state;
        Object level = context.getLevel().minecraftWorld(), pos = LocationUtils.toBlockPos(context.getClickedPos());
        return state.with(red, soulSand(level, pos) || (float) invoke(NEXT_FLOAT, LevelProxy.INSTANCE.getRandom(level)) < .3f);
    }

    @Override public void randomTick(Object block, Object[] args) {
        if(!plugin.isEnabled())return;
        Object level = args[1], pos = args[2];
        ImmutableBlockState before = BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);
        if (before == null || before.get(age) >= 7) return;
        if (CropBlockBehavior.getRawBrightness(level, pos) >= 9) {
            var center = LocationUtils.fromBlockPos(pos);
            World world = LevelProxy.INSTANCE.getWorld(level);
            int[] soil = new int[9]; boolean[] crops = new boolean[9];
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                int bx = center.x() + x, bz = center.z() + z, i = (x + 1) * 3 + z + 1;
                if(!world.isChunkLoaded(bx>>4,bz>>4)){preserveVariant(level,pos,before);return;}
                if (!Bukkit.isOwnedByCurrentRegion(world,bx>>4,bz>>4)) {
                    long generation=plugin.contentGeneration(),activation=plugin.activation();
                    Object targetPos=LocationUtils.toBlockPos(center);
                    java.util.function.BooleanSupplier live=()->plugin.isEnabled()&&plugin.activation()==activation&&plugin.contentGeneration()==generation&&!net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading();
                    plugin.plantNeighborhoods().requestCrop(world,center.x(),center.y(),center.z(),before,live,cell->{
                        var data=world.getBlockAt(cell.x(),center.y(),cell.z()).getBlockData();
                        var neighbor=BlockStateUtils.getOptionalCustomBlockState(BlockStateUtils.blockDataToBlockState(data)).orElse(null);
                        var ground=world.getBlockAt(cell.x(),center.y()-1,cell.z()).getBlockData();
                        return new PlantNeighborhoods.Value(ground instanceof Farmland farmland?farmland.getMoisture():-1,neighbor!=null&&neighbor.owner().value()==blockDefinition);
                    },(sample,attempts)->{
                        if(!live.getAsBoolean()||BlockStateUtils.getOptionalCustomBlockState(BlockGetterProxy.INSTANCE.getBlockState(level,targetPos)).orElse(null)!=before||CropBlockBehavior.getRawBrightness(level,targetPos)<9)return;
                        var current=before;
                        for(int attempt=0;attempt<attempts&&current.get(age)<7;attempt++){
                            grow(level,targetPos,current,LevelProxy.INSTANCE.getRandom(level),sample.values(),sample.matches());
                            if(!live.getAsBoolean())return;
                            current=BlockStateUtils.getOptionalCustomBlockState(BlockGetterProxy.INSTANCE.getBlockState(level,targetPos)).orElse(null);
                            if(current==null||current.owner().value()!=blockDefinition)return;
                        }
                    });
                    preserveVariant(level, pos, before); return;
                }
                Object neighbor = BlockGetterProxy.INSTANCE.getBlockState(level, LocationUtils.toBlockPos(bx, center.y(), bz));
                crops[i] = BlockStateUtils.getOptionalCustomBlockState(neighbor).filter(s -> s.owner().value() == blockDefinition).isPresent();
                var data = BlockStateUtils.fromBlockData(BlockGetterProxy.INSTANCE.getBlockState(level, LocationUtils.toBlockPos(bx, center.y() - 1, bz)));
                soil[i] = data instanceof Farmland farmland ? farmland.getMoisture() : -1;
            }
            grow(level,pos,before,args[3],soil,crops);return;
        }
        preserveVariant(level, pos, before);
    }

    private void grow(Object level,Object pos,ImmutableBlockState before,Object random,int[] soil,boolean[] crops){
        if((int)invoke(NEXT_INT,random,CropGrowthRate.growthBound(soil,crops))==0)CraftEventFactoryProxy.INSTANCE.handleBlockGrowEvent(level,pos,
            blockDefinition.defaultState().with(age,before.get(age)+1).customBlockState().minecraftState(),UpdateFlags.UPDATE_CLIENTS);
        preserveVariant(level,pos,before);
    }

    @Override public boolean isValidBonemealTarget(Object block, Object[] args) { return bonemeal.isValidBonemealTarget(block, args); }
    @Override public boolean isBonemealSuccess(Object block, Object[] args) { return true; }
    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) { return bonemeal.useOnBlock(context, state); }
    @Override public void performBonemeal(Object block, Object[] args) {
        ImmutableBlockState before = BlockStateUtils.getOptionalCustomBlockState(args[3]).orElse(null);
        // Source getStateForAge proposes the default green state, then restores the previous variant after the grow event.
        Object[] growth = args;
        if (before != null && red != null) { growth = args.clone(); growth[3] = before.with(red, false).customBlockState().minecraftState(); }
        bonemeal.performBonemeal(block, growth);
        if (before != null) preserveVariant(args[0], args[2], before);
    }

    private void preserveVariant(Object level, Object pos, ImmutableBlockState before) {
        if (red == null) return;
        var current = BlockStateUtils.getOptionalCustomBlockState(BlockGetterProxy.INSTANCE.getBlockState(level, pos)).orElse(null);
        if (current == null || current.owner().value() != blockDefinition) return;
        boolean value = soulSand(level, pos) || before.get(red);
        if (current.get(red) != value) LevelWriterProxy.INSTANCE.setBlock(level, pos, current.with(red, value).customBlockState().minecraftState(), UpdateFlags.UPDATE_CLIENTS);
    }

    private boolean soulSand(Object level, Object pos) {
        return BlockStateUtils.fromBlockData(BlockGetterProxy.INSTANCE.getBlockState(level, LocationUtils.below(pos))).getMaterial() == Material.SOUL_SAND;
    }

    @Override public void entityInside(Object block, Object[] args) {
        var entity = EntityProxy.INSTANCE.getBukkitEntity(args[3]);
        var target = CraftBlockProxy.INSTANCE.at(args[1], args[2]);
        if (!new EntityInsideBlockEvent(entity, target).callEvent() || !(entity instanceof Ravager)) return;
        var change = new EntityChangeBlockEvent(entity, target, Material.AIR.createBlockData());
        change.setCancelled(!Boolean.TRUE.equals(target.getWorld().getGameRuleValue(GameRule.MOB_GRIEFING)));
        if (change.callEvent()) invoke(DESTROY, args[1], args[2], true, args[3]);
    }

    private static Method method(Class<?> type, String name, Class<?>... params) {
        try { return type.getMethod(name, params); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException("Missing native crop method " + name, e); }
    }
    private static Object invoke(Method method, Object target, Object... args) {
        try { return method.invoke(target, args); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException("Native crop operation failed: " + method.getName(), e); }
    }
}
