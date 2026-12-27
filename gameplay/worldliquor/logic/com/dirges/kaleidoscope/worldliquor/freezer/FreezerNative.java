package com.dirges.kaleidoscope.worldliquor.freezer;

import com.dirges.kaleidoscope.worldliquor.cellar.WorldLiquorBlockBridge;
import com.dirges.kaleidoscope.runtime.block.CompatibleBlockShape;
import com.dirges.kaleidoscope.runtime.block.ShapeStateCache;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.ShapesProxy;
import org.bukkit.event.*;
import java.util.*;

public final class FreezerNative implements Listener,AutoCloseable {
    private record Shape(Object shape) implements CompatibleBlockShape {
        @Override public Object getShape(Object block,Object state,Object level,Object pos,Object context) { return shape; }
        @Override public Object getCollisionShape(Object block,Object state,Object level,Object pos,Object context) { return shape; }
        @Override public Object getSupportShape(Object block,Object state,Object level,Object pos) { return shape; }
    }
    private record Binding(DelegatingBlock block,Object state,BlockShape previous,Shape installed,boolean collision) { }
    private final List<Binding> bindings=new ArrayList<>();
    @EventHandler(priority=EventPriority.MONITOR)
    public synchronized void rebind(CraftEngineReloadEvent event) {
        close();
        for (var definition:CraftEngineBlocks.loadedBlocks().values()) if (definition.defaultState().behavior().getFirst(FreezerBehavior.class)!=null)
            for (var state:definition.variantProvider().states()) {
                Direction facing=state.get(state.<Direction>getProperty("facing"));
                double[] bounds=com.dirges.kaleidoscope.worldliquor.freezer.FreezerDisplayLayout.bounds(facing);
                Object box=ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(bounds[0]/16,bounds[1]/16,bounds[2]/16,bounds[3]/16,bounds[4]/16,bounds[5]/16));
                Object nativeState=state.customBlockState().minecraftState(); var owner=(DelegatingBlock)BlockStateUtils.getBlockOwner(nativeState);
                Shape installed=new Shape(box); bindings.add(new Binding(owner,nativeState,owner.shapeDelegate().value(),installed,BlockBehaviourProxy.INSTANCE.hasCollision(owner)));
                owner.shapeDelegate().bindValue(installed); BlockBehaviourProxy.INSTANCE.setHasCollision(owner,true); ShapeStateCache.rebuildGeometry(nativeState);
            }
    }
    @Override public synchronized void close() {
        for (Binding binding:bindings.reversed()) if (binding.block.shapeDelegate().value()==binding.installed) {
            binding.block.shapeDelegate().bindValue(binding.previous); BlockBehaviourProxy.INSTANCE.setHasCollision(binding.block,binding.collision);
            ShapeStateCache.rebuildGeometry(binding.state);
        }
        bindings.clear();
    }
    public static boolean blocked(Object level,Object pos) {
        return WorldLiquorBlockBridge.INSTANCE.isRedstoneConductor(level, pos);
    }
}
