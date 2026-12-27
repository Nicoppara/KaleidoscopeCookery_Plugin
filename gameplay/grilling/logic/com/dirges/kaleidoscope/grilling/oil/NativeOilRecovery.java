package com.dirges.kaleidoscope.grilling.oil;

import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import java.util.*;

/** One load callback and sparse neighbour-load subscriptions; native scheduled ticks own ongoing flow. */
public final class NativeOilRecovery extends BlockEntityController {
    private final NativeOilBlockBehavior behavior;
    private final NativeOilParticles particles;
    private UUID particleWorld;
    private UUID viewWorld;
    private com.dirges.kaleidoscope.runtime.block.ChunkReadiness.Owner waiting;
    public NativeOilRecovery(BlockEntity entity,NativeOilBlockBehavior behavior,NativeOilParticles particles){super(entity);this.behavior=behavior;this.particles=particles;}
    @Override public void onLoad(){
        clear();
        resume();if(blockEntity.world==null||!blockEntity.isValid())return;display(blockEntity.blockState);
        waiting=com.dirges.kaleidoscope.runtime.block.ChunkReadiness.owner(behavior.plugin(),blockEntity.world,
            action->net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(behavior.plugin(),(org.bukkit.World)blockEntity.world.world().platformWorld(),blockEntity.pos.x()>>4,blockEntity.pos.z()>>4,action));
        for(var target:neighbours(blockEntity.pos))waiting.subscribeEachLoad(net.momirealms.craftengine.core.world.ChunkPos.asLong(target.x()>>4,target.z()>>4),this::resume);
    }
    private void resume(){if(blockEntity.world!=null&&blockEntity.isValid())behavior.resume(blockEntity.world.world().minecraftWorld(),blockEntity.pos);}
    private void clear(){if(waiting!=null){waiting.cancelAll();waiting=null;}clearParticles();clearView();}
    private void clearParticles(){if(particles!=null&&particleWorld!=null){particles.update(particleWorld,blockEntity.pos,this,false);particleWorld=null;}}
    private void clearView() {
        if (viewWorld != null) {
            behavior.plugin().oilViews().update(viewWorld, blockEntity.pos, this, (byte) 0);
            viewWorld = null;
        }
    }

    private void display(ImmutableBlockState state){
        int kind = switch (state.owner().value().id().asString()) {
            case "kaleidoscope_grilling:canola_oil" -> 0;
            case "kaleidoscope_grilling:secret_chili_oil" -> 1;
            case "kaleidoscope_grilling:premium_chili_oil" -> 2;
            default -> -1;
        };
        if (kind < 0 || blockEntity.world == null || !blockEntity.isValid()) {
            clearView();
            clearParticles();
            return;
        }
        UUID dimension = ((org.bukkit.World) blockEntity.world.world().platformWorld()).getUID();
        if (!dimension.equals(viewWorld)) clearView();
        viewWorld = dimension;
        int level = state.<Integer>get(state.getProperty("level"));
        behavior.plugin().oilViews().update(viewWorld, blockEntity.pos, this, (byte)(kind * 16 + level + 1));
        if(particles==null)return;
        if(!state.owner().value().id().asString().equals("kaleidoscope_grilling:premium_chili_oil")||blockEntity.world==null||!blockEntity.isValid()){clearParticles();return;}
        UUID world=((org.bukkit.World)blockEntity.world.world().platformWorld()).getUID();
        if(!world.equals(particleWorld)){clearParticles();particleWorld=world;particles.update(world,blockEntity.pos,this,true);}
    }
    @Override public void preBlockStateChange(ImmutableBlockState state){display(state);}
    @Override public void onUnload(){clear();}
    @Override public void onRemove(){clear();}
    public static List<BlockPos> neighbours(BlockPos pos){
        // Native flow searches four cells for slopes after entering the adjacent cell.
        var result=new ArrayList<BlockPos>();int ownerX=pos.x()>>4,ownerZ=pos.z()>>4;
        for(int x=(pos.x()-5)>>4;x<=((pos.x()+5)>>4);x++)for(int z=(pos.z()-5)>>4;z<=((pos.z()+5)>>4);z++)if(x!=ownerX||z!=ownerZ)result.add(new BlockPos(x<<4,pos.y(),z<<4));
        return List.copyOf(result);
    }
}
