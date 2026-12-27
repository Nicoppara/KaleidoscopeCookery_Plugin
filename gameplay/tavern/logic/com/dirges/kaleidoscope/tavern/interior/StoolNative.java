package com.dirges.kaleidoscope.tavern.interior;

import com.dirges.kaleidoscope.runtime.block.ShapeStateCache;
import net.momirealms.craftengine.core.block.property.type.DoubleBlockHalf;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.ShapesProxy;
import org.bukkit.event.*;
import java.util.*;

public final class StoolNative implements Listener,AutoCloseable {
    private record Shape(Object box,Map<Direction,Object> rotating,Map<Direction,Map<String,Object>> sofas,Map<Direction,List<Object>> steps,Object table,Object incense) implements com.dirges.kaleidoscope.runtime.block.CompatibleBlockShape {
        private Object shape(Object state) {
            var custom=state instanceof DelegatingBlockState value?value.blockState():null;
            var behavior=custom==null?null:custom.behavior().getFirst(StoolBehavior.class);
            if(custom!=null&&custom.behavior().getFirst(TableBehavior.class)!=null)return table;
            if(custom!=null&&custom.behavior().getFirst(IncenseBehavior.class)!=null)return incense;
            var stepladder=custom==null?null:custom.behavior().getFirst(StepladderBehavior.class);
            if(stepladder!=null)return steps.get(custom.<Direction>get(custom.getProperty("facing"))).get(custom.get(stepladder.half)==DoubleBlockHalf.UPPER?1:0);
            if(custom!=null&&custom.behavior().getFirst(SofaBehavior.class)!=null)return sofas.get(custom.<Direction>get(custom.getProperty("facing"))).get(custom.<String>get(custom.getProperty("connection")));
            return behavior!=null&&behavior.body!=null?rotating.get(custom.<Direction>get(custom.getProperty("facing"))):box;
        }
        @Override public Object getShape(Object block,Object state,Object level,Object pos,Object context){return shape(state);}
        @Override public Object getCollisionShape(Object block,Object state,Object level,Object pos,Object context){return shape(state);}
        @Override public Object getSupportShape(Object block,Object state,Object level,Object pos){return shape(state);}
    }
    private record LampShape(Map<Direction,List<Object>> outlines,Object empty) implements com.dirges.kaleidoscope.runtime.block.CompatibleBlockShape {
        @Override public Object getShape(Object block,Object raw,Object level,Object pos,Object context){
            var state=raw instanceof DelegatingBlockState value?value.blockState():null;
            var behavior=state==null?null:state.behavior().getFirst(PendantLampBehavior.class);
            if (behavior == null || behavior.half == null) return empty;
            var direction = behavior.direction(state);
            var variants = outlines.get(direction);
            if (variants == null || variants.size() < 2) return empty;
            var half = state.get(behavior.half);
            return variants.get(half == DoubleBlockHalf.UPPER ? 1 : 0);
        }
        @Override public Object getCollisionShape(Object block,Object state,Object level,Object pos,Object context){return empty;}
        @Override public Object getSupportShape(Object block,Object state,Object level,Object pos){return empty;}
    }
    private record BoardShape(Object lower,Object upper) implements com.dirges.kaleidoscope.runtime.block.CompatibleBlockShape {
        private Object shape(Object raw){var state=raw instanceof DelegatingBlockState value?value.blockState():null;return state!=null&&state.get(state.<DoubleBlockHalf>getProperty("half"))==DoubleBlockHalf.UPPER?upper:lower;}
        @Override public Object getShape(Object block,Object raw,Object level,Object pos,Object context){return shape(raw);}
        @Override public Object getCollisionShape(Object block,Object raw,Object level,Object pos,Object context){return shape(raw);}
        @Override public Object getSupportShape(Object block,Object raw,Object level,Object pos){return shape(raw);}
    }
    private record Binding(DelegatingBlock owner,List<Object> states,BlockShape previous,BlockShape installed,boolean collision) { }
    private final Map<DelegatingBlock,Binding> bindings=new IdentityHashMap<>();
    @EventHandler(priority=EventPriority.MONITOR) public synchronized void reload(CraftEngineReloadEvent event) {
        close();
        var bottom=box(2,0,2,14,1,14);var pole=box(7,1,7,9,12,9);var cushion=box(3,12,3,13,15,13);
        var rotating=new EnumMap<Direction,Object>(Direction.class);
        var sofas=new EnumMap<Direction,Map<String,Object>>(Direction.class);
        var steps=new EnumMap<Direction,List<Object>>(Direction.class);
        var lamps=new EnumMap<Direction,List<Object>>(Direction.class);
        for(var facing:List.of(Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST)) {
            Object merged=null;
            for(var part:StoolCollision.boxes(facing)){Object next=box(part.x(),part.y(),part.z(),part.maxX(),part.maxY(),part.maxZ());merged=merged==null?next:ShapesProxy.INSTANCE.or(merged,next);}
            rotating.put(facing,merged);
            var connections=new HashMap<String,Object>();
            for(String connection:SofaRules.CONNECTIONS){
                Object joined=null;
                for(var part:SofaRules.boxes(facing,connection)){Object next=box(part.x(),part.y(),part.z(),part.maxX(),part.maxY(),part.maxZ());joined=joined==null?next:ShapesProxy.INSTANCE.or(joined,next);}
                connections.put(connection,joined);
            }
            sofas.put(facing,Map.copyOf(connections));
            var halves=new ArrayList<Object>();
            for(boolean upper:new boolean[]{false,true}){
                Object joined=null;
                for(var part:LadderCollision.boxes(facing,upper)){Object next=box(part.x(),part.y(),part.z(),part.maxX(),part.maxY(),part.maxZ());joined=joined==null?next:ShapesProxy.INSTANCE.or(joined,next);}
                halves.add(joined);
            }
            steps.put(facing,List.copyOf(halves));
            var outlines=new ArrayList<Object>();
            for(boolean upper:new boolean[]{false,true}){var part=PendantLampShape.outline(facing,upper);outlines.add(box(part.x(),part.y(),part.z(),part.maxX(),part.maxY(),part.maxZ()));}
            lamps.put(facing,List.copyOf(outlines));
        }
        var shape=new Shape(ShapesProxy.INSTANCE.or(ShapesProxy.INSTANCE.or(bottom,pole),cushion),Map.copyOf(rotating),Map.copyOf(sofas),Map.copyOf(steps),box(0,13,0,16,16,16),box(5,0,5,11,7,11));
        var lampShape=new LampShape(Map.copyOf(lamps),box(0,0,0,0,0,0));
        var boardShape=new BoardShape(box(2,0,2,14,22,14),box(2,-16,2,14,6,14));
        for(var definition:CraftEngineBlocks.loadedBlocks().values())if(definition.defaultState().behavior().getFirst(StoolBehavior.class)!=null||definition.defaultState().behavior().getFirst(SofaBehavior.class)!=null||definition.defaultState().behavior().getFirst(StepladderBehavior.class)!=null||definition.defaultState().behavior().getFirst(TableBehavior.class)!=null||definition.defaultState().behavior().getFirst(PendantLampBehavior.class)!=null||definition.defaultState().behavior().getFirst(IncenseBehavior.class)!=null||definition.defaultState().behavior().getFirst(BoardAnchorBehavior.class)!=null)
            for(var state:definition.variantProvider().states()) {
                Object nativeState=state.customBlockState().minecraftState();var owner=(DelegatingBlock)BlockStateUtils.getBlockOwner(nativeState);var binding=bindings.get(owner);
                boolean lamp=state.behavior().getFirst(PendantLampBehavior.class)!=null;BlockShape selected=lamp?lampShape:state.behavior().getFirst(BoardAnchorBehavior.class)!=null?boardShape:shape;
                if(binding==null){binding=new Binding(owner,new ArrayList<>(),owner.shapeDelegate().value(),selected,BlockBehaviourProxy.INSTANCE.hasCollision(owner));bindings.put(owner,binding);owner.shapeDelegate().bindValue(selected);BlockBehaviourProxy.INSTANCE.setHasCollision(owner,!lamp);}
                binding.states.add(nativeState);ShapeStateCache.rebuildGeometry(nativeState);
            }
    }
    private static Object box(double x,double y,double z,double maxX,double maxY,double maxZ){return ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(x/16,y/16,z/16,maxX/16,maxY/16,maxZ/16));}
    @Override public synchronized void close() {
        for(var binding:bindings.values())if(binding.owner.shapeDelegate().value()==binding.installed){binding.owner.shapeDelegate().bindValue(binding.previous);BlockBehaviourProxy.INSTANCE.setHasCollision(binding.owner,binding.collision);for(Object state:binding.states)ShapeStateCache.rebuildGeometry(state);}
        bindings.clear();
    }
}
