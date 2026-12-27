package com.dirges.kaleidoscope.tavern.block;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.ShapesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import org.bukkit.event.*;
import java.util.*;
import java.util.function.Function;

/** Builds source shapes on CE load; native collision/selection reads only a cached state map. */
public final class StateBlockShape implements com.dirges.kaleidoscope.runtime.block.CompatibleBlockShape,Listener,AutoCloseable {
    private record Binding(BlockShape original,List<Object> states){}
    private final Map<DelegatingBlock,Binding> bindings=new IdentityHashMap<>();
    private volatile Map<Object,Object> shapes=Map.of();
    private final Key id;private final Function<ImmutableBlockState,double[][]> boxes;private final boolean collision;
    private final Object empty=shape(new double[]{0,0,0,0,0,0});
    public StateBlockShape(String id,Function<ImmutableBlockState,double[][]> boxes,boolean collision){this.id=Key.of(id);this.boxes=boxes;this.collision=collision;}
    private static Object shape(double[] b){return ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(b[0]/16,b[1]/16,b[2]/16,b[3]/16,b[4]/16,b[5]/16));}
    private static void rebuildCache(Object state){
        var proxy=BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE;
        Object fluid=proxy.getFluidState(state);
        boolean randomTicks=proxy.isRandomlyTicking(state);
        // initCache pulls both from the generic owner. Keep CE's per-state behavior flags.
        proxy.initCache(state);
        proxy.setFluidState(state,fluid);
        proxy.setIsRandomlyTicking(state,randomTicks);
    }
    @EventHandler public void reload(CraftEngineReloadEvent event){bind();}
    public void bind(){
        close();var definition=CraftEngineBlocks.byId(id);if(definition==null)return;
        Map<Object,Object> next=new IdentityHashMap<>();
        for(var state:definition.getPossibleStates(new CompoundTag())){
            Object raw=state.customBlockState().minecraftState();var owner=(DelegatingBlock)BlockStateUtils.getBlockOwner(raw);
            bindings.computeIfAbsent(owner,ignored->new Binding(owner.shapeDelegate().value(),new ArrayList<>())).states.add(raw);
            next.put(raw,Arrays.stream(boxes.apply(state)).map(StateBlockShape::shape).reduce(ShapesProxy.INSTANCE::or).orElse(empty));
        }
        shapes=Collections.unmodifiableMap(next);bindings.forEach((block,binding)->{block.shapeDelegate().bindValue(this);binding.states.forEach(StateBlockShape::rebuildCache);});
    }
    @Override public Object getShape(Object block,Object state,Object world,Object pos,Object context){return shapes.getOrDefault(state,empty);}
    @Override public Object getCollisionShape(Object block,Object state,Object world,Object pos,Object context){return collision?getShape(block,state,world,pos,context):empty;}
    @Override public Object getSupportShape(Object block,Object state,Object world,Object pos){return getCollisionShape(block,state,world,pos,null);}
    @Override public void close(){bindings.forEach((block,binding)->{if(block.shapeDelegate().value()!=this)return;block.shapeDelegate().bindValue(binding.original);binding.states.forEach(StateBlockShape::rebuildCache);});bindings.clear();shapes=Map.of();}
}
