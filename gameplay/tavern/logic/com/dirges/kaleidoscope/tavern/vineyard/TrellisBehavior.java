package com.dirges.kaleidoscope.tavern.vineyard;

import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.api.event.CustomBlockPlaceEvent;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.block.CraftBlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import org.bukkit.*;
import org.bukkit.inventory.ItemStack;
import java.util.*;

public final class TrellisBehavior extends WaterloggedBlockBehavior implements BonemealableBlock, RandomTickBlock, EntityBlock {
    private static final int[][] GROW_ORDER = {{0,1,0},{1,0,0},{-1,0,0},{0,0,1},{0,0,-1}};
    private final Property<String> type;
    private final com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin plugin;
    private final GrapeRules climates;
    private final List<Planting> planting;
    private record Planting(GrapeData.Strain strain, List<Key> blocks, List<Object> tags) { }
    private record Growth(Object pos, ImmutableBlockState state, boolean same) { }
    public TrellisBehavior(BlockDefinition definition, ConfigSection section, com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin plugin) {
        super(definition, BlockBehaviorFactory.getProperty(section.path(), definition, "waterlogged", Boolean.class));
        this.plugin=plugin;
        climates=new GrapeRules(section);
        type = BlockBehaviorFactory.getProperty(section.path(), definition, "type", String.class);
        planting = section.getList("planting", v -> {
            var rule = v.getAsSection();
            var tags = rule.getList("ground_tags", value -> value.getAsIdentifier());
            // CE's tag cache is a plain map while behavior factories can run concurrently.
            List<Object> nativeTags;
            synchronized (BlockTags.class) { nativeTags = tags.stream().map(BlockTags::getOrCreate).toList(); }
            return new Planting(GrapeData.Strain.parse(rule.getString("strain","NORMAL")), rule.getList("ground_blocks", value -> value.getAsIdentifier()), nativeTags);
        });
    }
    @Override public void initControllerId(int id) { }
    @Override public net.momirealms.craftengine.core.block.entity.BlockEntityController createBlockEntityController(net.momirealms.craftengine.core.block.entity.BlockEntity entity) { return new GrapeData(entity,plugin); }
    @Override public boolean canRandomlyTick(ImmutableBlockState state) { return true; }
    public static boolean planted(Object level,Object pos) { var data=GrapeAccess.data(level,pos);return data!=null&&data.strain()!=GrapeData.Strain.NONE; }
    public static int age(Object level,Object pos) { var data=GrapeAccess.data(level,pos);return data==null?0:data.age(); }
    private boolean neighbor(Object level, Object pos) {
        var state = GrapeAccess.state(level, pos); return state != null && state.behavior().getFirst(TrellisBehavior.class) != null;
    }
    private boolean[] axes(Object level, Object pos) {
        boolean[] axes = new boolean[3];
        for (int i = 0; i < 3; i++) {
            int x = i == 0 ? 1 : 0, y = i == 1 ? 1 : 0, z = i == 2 ? 1 : 0;
            Object plus = GrapeAccess.offset(pos, x,y,z), minus = GrapeAccess.offset(pos,-x,-y,-z);
            if (!GrapeAccess.outside(level, plus) && !GrapeAccess.readable(level, plus)
                    || !GrapeAccess.outside(level, minus) && !GrapeAccess.readable(level, minus)) return null;
            axes[i] = !GrapeAccess.outside(level, plus) && neighbor(level, plus) || !GrapeAccess.outside(level, minus) && neighbor(level, minus);
        }
        return axes;
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        state = super.updateStateForPlacement(context, state);
        boolean[] axes = axes(context.getLevel().minecraftWorld(), LocationUtils.toBlockPos(context.getClickedPos()));
        if (axes == null) return null;
        int clicked = switch (context.getClickedFace().axis()) { case X -> 1; case Y -> 2; case Z -> 4; };
        return state.with(type, TrellisType.placement(axes[0], axes[1], axes[2], clicked).id());
    }
    @Override public Object updateShape(Object block, Object[] args) {
        Object wet = super.updateShape(block, args);
        var state = BlockStateUtils.getOptionalCustomBlockState(wet).orElse(null);
        if (state == null) return wet;
        boolean[] axes = axes(args[updateShape$level], args[updateShape$blockPos]);
        return axes == null ? wet : state.with(type, TrellisType.parse(state.get(type)).update(axes[0], axes[1], axes[2]).id()).customBlockState().minecraftState();
    }
    private Growth growth(Object level, Object pos, ImmutableBlockState state) {
        var data=GrapeAccess.data(level,pos);
        if(data==null||data.strain()==GrapeData.Strain.NONE)return null;
        if(data.age()<3)return new Growth(pos,state,true);
        for(int[] step:GROW_ORDER){
            Object target=GrapeAccess.offset(pos,step[0],step[1],step[2]);
            if(GrapeAccess.outside(level,target))continue;
            if(!GrapeAccess.readable(level,target))return null;
            var neighbor=GrapeAccess.state(level,target);
            if(neighbor==null||neighbor.behavior().getFirst(TrellisBehavior.class)==null)continue;
            var targetData=GrapeAccess.data(level,target);
            if(targetData!=null&&targetData.strain()==GrapeData.Strain.NONE&&!targetData.waxed())return new Growth(target,neighbor,false);
        }
        Object below=LocationUtils.below(pos);
        if(!GrapeAccess.readable(level,below)||!BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isAir(GrapeAccess.raw(level,below)))return null;
        return new Growth(below,GrapeAccess.defaultState(Key.of("kaleidoscope_tavern:grape_crop")),false);
    }
    private void grow(Object level,Object pos,ImmutableBlockState state){
        var data=GrapeAccess.data(level,pos);Growth next=growth(level,pos,state);if(data==null||next==null)return;
        if(next.same){GrapeAccess.changeData(level,pos,data,()->data.age(TrellisType.parse(state.get(type)).nextAge(data.age())));return;}
        var strain=data.strain();
        if(next.state.behavior().getFirst(TrellisBehavior.class)!=null){
            var target=GrapeAccess.data(level,next.pos);if(target==null)return;
            var world=LevelProxy.INSTANCE.getWorld(level);var sourcePos=LocationUtils.fromBlockPos(pos);var targetPos=LocationUtils.fromBlockPos(next.pos);
            var block=world.getBlockAt(targetPos.x(),targetPos.y(),targetPos.z());
            var event=new org.bukkit.event.block.BlockSpreadEvent(block,world.getBlockAt(sourcePos.x(),sourcePos.y(),sourcePos.z()),block.getState());
            if(event.callEvent()&&GrapeAccess.readable(level,next.pos)&&GrapeAccess.state(level,next.pos)==next.state&&GrapeAccess.data(level,next.pos)==target
                    &&GrapeAccess.data(level,pos)==data&&data.strain()==strain&&target.strain()==GrapeData.Strain.NONE&&!target.waxed()
                    &&event.getNewState().getBlockData().equals(block.getBlockData()))
                target.update(strain,targetPos.y()>sourcePos.y()?0:3,false);
        }else if(GrapeAccess.spread(level,pos,next.pos,next.state)){
            var target=GrapeAccess.data(level,next.pos);if(target!=null)target.update(strain,0,false);
        }
    }
    @Override public void randomTick(Object block,Object[] args){
        var state=BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);var data=GrapeAccess.data(args[1],args[2]);
        if(state!=null&&data!=null&&data.strain()!=GrapeData.Strain.NONE&&GrapeAccess.randomDouble(args[3])<climates.chance(data.strain(),GrapeAccess.temperature(args[1],args[2])))grow(args[1],args[2],state);
    }
    @Override public boolean isValidBonemealTarget(Object block,Object[] args){var state=BlockStateUtils.getOptionalCustomBlockState(args[2]).orElse(null);return state!=null&&growth(args[0],args[1],state)!=null;}
    @Override public boolean isBonemealSuccess(Object block,Object[] args){return true;}
    @Override public void performBonemeal(Object block,Object[] args){var state=BlockStateUtils.getOptionalCustomBlockState(args[3]).orElse(null);if(state!=null)grow(args[0],args[2],state);}
    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        var player = GrapeAccess.player(context); if (player == null) return InteractionResult.FAIL;
        Object level = context.getLevel().minecraftWorld(), pos = LocationUtils.toBlockPos(context.getClickedPos());
        ItemStack held = player.getInventory().getItem(GrapeAccess.slot(context));
        var data=GrapeAccess.data(level,pos);if(data==null)return InteractionResult.FAIL;
        if(data.strain()!=GrapeData.Strain.NONE){
            if(GrapeAccess.shears(context)){
                if(GrapeAccess.shear(context,state,state,List.of(GrapeAccess.item("kaleidoscope_tavern:grapevine",1)),"minecraft:block.beehive.shear"))data.update(GrapeData.Strain.NONE,0,false);
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            if(held.getType()==Material.BONE_MEAL&&growth(level,pos,state)!=null){context.getPlayer().swingHand(context.getHand());return InteractionResult.SUCCESS;}
            return InteractionResult.PASS;
        }
        boolean wax=data.waxed();
        if(wax&&org.bukkit.Tag.ITEMS_AXES.isTagged(held.getType())||!wax&&held.getType()==Material.HONEYCOMB){
            data.waxed(!wax);player.getWorld().playSound(player.getLocation(),wax?"minecraft:item.axe.wax_off":"minecraft:item.honeycomb.wax_on",1,1);
            LevelAccessorProxy.INSTANCE.levelEvent(level,wax?3004:3003,pos,0);return InteractionResult.SUCCESS_AND_CANCEL;
        }
        if (!Items.id(held).equals("kaleidoscope_tavern:grapevine") || !state.get(type).equals("single")) return InteractionResult.PASS;
        Object below = LocationUtils.below(pos); if (!GrapeAccess.readable(level, below)) return InteractionResult.FAIL;
        Object ground = GrapeAccess.raw(level, below);
        for (Planting rule : planting) if (rule.blocks.contains(BlockStateUtils.getBlockOwnerIdFromState(ground))
                || rule.tags.stream().anyMatch(tag -> BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.is$1(ground, tag))) {
            var strain=rule.strain;
            var target = CraftBlockProxy.INSTANCE.at(level, pos); ItemStack original = held.clone();
            if (!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance()
                    .test(player, net.kaleidoscope.lib.api.protection.ProtectionService.Action.PLACE, target.getLocation())) return InteractionResult.FAIL;
            var event = new CustomBlockPlaceEvent(player, target.getLocation(), state, target, context.getHand());
            if (event.callEvent() && Bukkit.isOwnedByCurrentRegion(player) && player.getWorld() == target.getWorld()
                    && GrapeAccess.state(level, pos) == state && original.equals(player.getInventory().getItem(GrapeAccess.slot(context)))
                    && GrapeAccess.data(level,pos)==data&&!data.waxed()&&data.strain()==GrapeData.Strain.NONE) {
                data.update(strain,0,false);
                Items.consume(player, held);
                player.getWorld().playSound(target.getLocation(), "minecraft:block.crop.plant", 1, 1);
            }
            break;
        }
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
}
