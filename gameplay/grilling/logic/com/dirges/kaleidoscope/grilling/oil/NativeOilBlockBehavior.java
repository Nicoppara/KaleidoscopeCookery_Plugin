package com.dirges.kaleidoscope.grilling.oil;

import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.BucketPickup;
import net.momirealms.craftengine.core.block.behavior.LiquidBlockContainer;
import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidStateProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackProxy;
import org.bukkit.Bukkit;
import java.util.*;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import java.lang.invoke.*;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.*;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;

/** LiquidBlock's scheduling/pickup rules; native FlowingFluid owns spread and its protection events. */
public final class NativeOilBlockBehavior extends BukkitBlockBehavior implements BucketPickup,EntityBlock,LiquidBlockContainer {
    private final NativeOilRegistry.Pair oil;
    private final Key bucket;
    private final KaleidoscopeGrillingPlugin plugin;
    private static final MethodHandle SOURCE;
    private static final Class<?> DUMMY;
    static{try{SOURCE=MethodHandles.publicLookup().unreflect(Class.forName("net.minecraft.world.level.material.FluidState").getMethod("isSource")).asType(MethodType.methodType(boolean.class,Object.class));DUMMY=Class.forName("org.bukkit.craftbukkit.util.DummyLevelAccessor");}catch(ReflectiveOperationException error){throw new ExceptionInInitializerError(error);}}
    public NativeOilBlockBehavior(BlockDefinition definition,Key bucket,KaleidoscopeGrillingPlugin plugin, NativeOilRegistry.Pair oil) {
        super(definition);
        this.bucket = Objects.requireNonNull(bucket);
        this.plugin = Objects.requireNonNull(plugin);
        this.oil = Objects.requireNonNull(oil);
    }

    @Override public boolean canBeReplaced(BlockPlaceContext context, ImmutableBlockState state) {
        // CE normally rejects a block item targeting its own block. A flowing cell
        // can receive a full bucket through the usual CE placement transaction.
        Item held = context.getItem();
        if (held != null && bucket.equals(held.id())) {
            int level = state.get(state.<Integer>getProperty("level"));
            return plugin.worldOilsReady() && OilLevels.canFill(level);
        }
        return super.canBeReplaced(context, state);
    }

    // CE implements SimpleWaterloggedBlock even on our liquid carriers. FlowingFluid
    // checks canPlaceLiquid BEFORE ranking slopes, including cells already carrying
    // this stream. Rejecting those hides the closest drop on the next scheduled tick.
    @Override public boolean canPlaceLiquid(Object block, Object[] args) {
        if (!plugin.worldOilsReady() || args[0] != null) return false;
        Object incoming = args[args.length - 1];
        if (oil.source() == oil.flowing()) incoming = FluidStateProxy.INSTANCE.getType(incoming);
        return oil.acceptsFlowProbe(null, incoming);
    }

    // Never waterlog the carrier or replace the existing stream. NMS manages levels.
    @Override public boolean placeLiquid(Object block, Object[] args) { return false; }
    public KaleidoscopeGrillingPlugin plugin(){return plugin;}
    @Override public void initControllerId(int id){ }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity){return new com.dirges.kaleidoscope.grilling.oil.NativeOilRecovery(entity,this,plugin.oilParticles());}
    public void resume(Object level,net.momirealms.craftengine.core.world.BlockPos pos){
        Object rawPos=LocationUtils.toBlockPos(pos);if(!plugin.isEnabled()||!plugin.worldOilsRecovering()||!owned(level,rawPos))return;
        Object raw=BlockGetterProxy.INSTANCE.getBlockState(level,rawPos);var current=BlockStateUtils.getOptionalCustomBlockState(raw).orElse(null);
        if(current==null||current.behavior().getFirst(NativeOilBlockBehavior.class)!=this)return;
        if(plugin.worldOilsReady())schedule(level,raw,rawPos);
        else LevelAccessorProxy.INSTANCE.scheduleTick$0(level,rawPos,BlockStateUtils.getBlockOwner(raw),5);
    }
    @Override public void tick(Object block,Object[] args){resume(args[1],LocationUtils.fromBlockPos(args[2]));}
    private static boolean owned(Object world,Object rawPos){
        if(!LevelProxy.CLASS.isInstance(world)||LevelHeightAccessorProxy.INSTANCE.isOutsideBuildHeight(world,rawPos))return false;
        var pos=LocationUtils.fromBlockPos(rawPos);var bukkit=LevelProxy.INSTANCE.getWorld(world);
        return bukkit.isChunkLoaded(pos.x()>>4,pos.z()>>4)&&Bukkit.isOwnedByCurrentRegion(bukkit,pos.x()>>4,pos.z()>>4);
    }
    private static boolean source(Object state){try{Object fluid=net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.getFluidState(state);return (boolean)SOURCE.invokeExact(fluid);}catch(Throwable error){throw new IllegalStateException("Cannot query native oil source state",error);}}
    private static void schedule(Object ticks,Object state,Object pos){
        Object fluid=net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.getFluidState(state);
        Object type=FluidStateProxy.INSTANCE.getType(fluid);if(type!=net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidsProxy.EMPTY)LevelAccessorProxy.INSTANCE.scheduleTick$1(ticks,pos,type,5);
    }
    @Override public void onPlace(Object block,Object[] args){resume(args[1],LocationUtils.fromBlockPos(args[2]));}
    @Override public void neighborChanged(Object block,Object[] args){resume(args[1],LocationUtils.fromBlockPos(args[2]));}
    @Override public Object updateShape(Object block,Object[] args){
        if(plugin.isEnabled()&&plugin.worldOilsReady()&&owned(args[updateShape$level],args[updateShape$blockPos])&&(source(args[0])||source(args[6])))schedule(args[2],args[0],args[updateShape$blockPos]);
        return args[0];
    }
    @Override public Object pickupBlock(Object block,Object[] args){
        if(!plugin.isEnabled()||!plugin.worldOilsReady())return ItemStackProxy.EMPTY;
        boolean simulation=DUMMY.isInstance(args[1]);
        if(!simulation&&(!owned(args[1],args[2])||BlockGetterProxy.INSTANCE.getBlockState(args[1],args[2])!=args[3]))return ItemStackProxy.EMPTY;
        var state=BlockStateUtils.getOptionalCustomBlockState(args[3]).orElse(null);
        if(state==null||state.behavior().getFirst(NativeOilBlockBehavior.class)!=this||state.<Integer>get(state.getProperty("level"))!=0)return ItemStackProxy.EMPTY;
        var item=Item.byId(bucket);if(item==null||item.isEmpty()||!plugin.isEnabled()||!plugin.worldOilsReady())return ItemStackProxy.EMPTY;Object result=item.copyWithCount(1).minecraftItem();
        if(simulation)return result;
        if(!owned(args[1],args[2])||BlockGetterProxy.INSTANCE.getBlockState(args[1],args[2])!=args[3])return ItemStackProxy.EMPTY;
        if(!LevelWriterProxy.INSTANCE.setBlock(args[1],args[2],BlocksProxy.AIR$defaultState,UpdateFlags.UPDATE_ALL_IMMEDIATE))return ItemStackProxy.EMPTY;
        return result;
    }
    @Override public Object getPickupSound(Object block,Object[] args){return Optional.empty();}
}
