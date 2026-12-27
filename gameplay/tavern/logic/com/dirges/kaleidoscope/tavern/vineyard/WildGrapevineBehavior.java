package com.dirges.kaleidoscope.tavern.vineyard;

import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.*;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.SupportTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import java.util.List;

public final class WildGrapevineBehavior extends BukkitBlockBehavior implements RandomTickBlock, BonemealableBlock, EntityBlock {
    private final boolean headBlock;
    private final com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin plugin;
    private final Key head, body;
    private final Object leaves;
    private final double chance;
    public WildGrapevineBehavior(BlockDefinition definition, ConfigSection section, com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin plugin) {
        super(definition);
        this.plugin=plugin;headBlock=definition.id().value().equals("wild_grapevine");
        head = section.getNonNullIdentifier("head"); body = section.getNonNullIdentifier("body");
        chance = section.getDouble("chance", .15);
        if (!Double.isFinite(chance) || chance < 0 || chance > 1) throw new IllegalArgumentException("Invalid wild grape growth chance");
        synchronized (BlockTags.class) { leaves = BlockTags.getOrCreate(Key.of("minecraft:leaves")); }
    }
    public boolean head() { return headBlock; }
    @Override public void initControllerId(int id) { }
    @Override public net.momirealms.craftengine.core.block.entity.BlockEntityController createBlockEntityController(net.momirealms.craftengine.core.block.entity.BlockEntity entity){return new com.dirges.kaleidoscope.tavern.vineyard.GrapeData(entity,plugin);}
    private boolean vine(ImmutableBlockState state) { return state != null && (state.owner().value().id().equals(head) || state.owner().value().id().equals(body)); }
    @Override public boolean canRandomlyTick(ImmutableBlockState state) { return headBlock; }
    @Override public boolean canSurvive(Object block, Object[] args) {
        Object above = LocationUtils.above(args[2]);
        if (GrapeAccess.outside(args[1], above)) return false;
        if (!GrapeAccess.readable(args[1], above)) return true;
        Object support = GrapeAccess.raw(args[1], above);
        return vine(BlockStateUtils.getOptionalCustomBlockState(support).orElse(null))
                || BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.is$1(support, leaves)
                || BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isFaceSturdy(support, args[1], above, DirectionProxy.DOWN, SupportTypeProxy.FULL);
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        Object level = context.getLevel().minecraftWorld(), pos = LocationUtils.toBlockPos(context.getClickedPos());
        Object below = LocationUtils.below(pos);
        if (GrapeAccess.readable(level, below) && vine(GrapeAccess.state(level, below))) return GrapeAccess.defaultState(body);
        var next = GrapeAccess.defaultState(head);
        return next;
    }
    @Override public void placeMultiState(Object block,Object[] args){
        if(!headBlock)return;
        var data=GrapeAccess.data(args[0],args[1]);
        if(data!=null)data.age(GrapeAccess.randomInt(LevelProxy.INSTANCE.getRandom(args[0]),25));
    }
    @Override public Object updateShape(Object block, Object[] args) {
        Object level = args[updateShape$level], pos = args[updateShape$blockPos];
        boolean survives = canSurvive(block, new Object[]{args[0], level, pos});
        var direction = DirectionUtils.fromNMSDirection(args[updateShape$direction]);
        if (direction == net.momirealms.craftengine.core.util.Direction.UP && !survives) LevelAccessorProxy.INSTANCE.scheduleTick$0(level, pos, block, 1);
        Object below = LocationUtils.below(pos);
        if (!GrapeAccess.readable(level, below)) return args[0];
        var state = BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);
        if (state == null) return args[0];
        if (headBlock && (direction == net.momirealms.craftengine.core.util.Direction.DOWN
                || direction == net.momirealms.craftengine.core.util.Direction.UP && survives) && vine(GrapeAccess.state(level, below)))
            return GrapeAccess.defaultState(body).customBlockState().minecraftState();
        if (!headBlock && direction == net.momirealms.craftengine.core.util.Direction.DOWN && !vine(GrapeAccess.state(level, below))) {
            var next = GrapeAccess.defaultState(head);
            Object converted = next.customBlockState().minecraftState();
            if (!survives) LevelAccessorProxy.INSTANCE.scheduleTick$0(level, pos, BlockStateUtils.getBlockOwner(converted), 1);
            return converted;
        }
        return args[0];
    }
    @Override public void tick(Object block, Object[] args) {
        if (!canSurvive(block, args)) LevelWriterProxy.INSTANCE.destroyBlock(args[1], args[2], true);
    }
    private Object headPos(Object level, Object pos) {
        for (Object cursor = pos; GrapeAccess.readable(level, cursor); cursor = LocationUtils.below(cursor)) {
            var state = GrapeAccess.state(level, cursor);
            if (!vine(state)) return null;
            if (state.owner().value().id().equals(head)) return cursor;
        }
        return null;
    }
    @Override public void randomTick(Object block,Object[] args){
        var data=GrapeAccess.data(args[1],args[2]);var state=BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);
        if(headBlock&&state!=null&&data!=null&&data.age()<25&&!data.waxed()&&GrapeAccess.randomDouble(args[3])<chance)grow(args[1],args[2],state);
    }
    private void grow(Object level,Object pos,ImmutableBlockState state){
        var data=GrapeAccess.data(level,pos);if(data==null)return;Object below=LocationUtils.below(pos);
        if(GrapeAccess.readable(level,below)&&BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isAir(GrapeAccess.raw(level,below))){
            int nextAge=Math.min(25,data.age()+1);
            if(GrapeAccess.spread(level,pos,below,GrapeAccess.defaultState(head))){var target=GrapeAccess.data(level,below);if(target!=null)target.age(nextAge);}
        }
    }
    @Override public boolean isValidBonemealTarget(Object block,Object[] args){
        Object head=headPos(args[0],args[1]);if(head==null)return false;var data=GrapeAccess.data(args[0],head);if(data==null||data.waxed())return false;
        Object below=LocationUtils.below(head);return !headBlock||GrapeAccess.readable(args[0],below)&&BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isAir(GrapeAccess.raw(args[0],below));
    }
    @Override public boolean isBonemealSuccess(Object block, Object[] args) { return true; }
    @Override public void performBonemeal(Object block, Object[] args) {
        Object head = headPos(args[0], args[2]); if (head == null) return;
        var state = GrapeAccess.state(args[0], head);
        var data=GrapeAccess.data(args[0],head);if(data!=null&&!data.waxed())grow(args[0],head,state);
    }
    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (!headBlock || !GrapeAccess.shears(context)) return InteractionResult.PASS;
        if (GrapeAccess.player(context) == null) return InteractionResult.FAIL;
        Object level=context.getLevel().minecraftWorld(),pos=LocationUtils.toBlockPos(context.getClickedPos());var data=GrapeAccess.data(level,pos);
        if(data!=null&&!data.waxed()&&GrapeAccess.shear(context,state,state,List.of(),"minecraft:entity.sheep.shear"))data.waxed(true);
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
}
