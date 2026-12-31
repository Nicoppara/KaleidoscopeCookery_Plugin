package com.dirges.kaleidoscope.tavern.interior;

import com.dirges.kaleidoscope.tavern.cellar.BarCabinetBehavior;
import com.dirges.kaleidoscope.tavern.cellar.BottleRackBehavior;
import com.dirges.kaleidoscope.tavern.cellar.GlasswareHolderBehavior;
import com.dirges.kaleidoscope.tavern.cellar.PressingTubBehavior;
import com.dirges.kaleidoscope.tavern.lighting.StringLightsBehavior;
import com.dirges.kaleidoscope.tavern.mixology.DrinkBehavior;
import com.dirges.kaleidoscope.tavern.mixology.TapBehavior;
import com.dirges.kaleidoscope.runtime.block.ShapeStateCache;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.util.Direction;
import com.dirges.kaleidoscope.tavern.cellar.BottleStorageLayout;
import com.dirges.kaleidoscope.tavern.lighting.StringLightRules;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.ShapesProxy;
import org.bukkit.event.*;
import java.util.*;

public final class StorageBlockShapes implements Listener,AutoCloseable {
    private record Shape(Object box,Map<Direction,Object> directional,Object collisionOverride) implements com.dirges.kaleidoscope.runtime.block.CompatibleBlockShape {
        Shape(Object box,Map<Direction,Object> directional){this(box,directional,null);}
        private Object shape(Object state) {
            if(directional==null)return box;
            var custom=state instanceof DelegatingBlockState value?value.blockState():null;
            if (custom != null && custom.getProperty("tilt") != null && !custom.get(custom.<Boolean>getProperty("tilt"))) return box;
            return custom==null?box:directional.getOrDefault(custom.<Direction>get(custom.getProperty("facing")),box);
        }
        @Override public Object getShape(Object block,Object state,Object level,Object pos,Object context){return shape(state);}
        @Override public Object getCollisionShape(Object block,Object state,Object level,Object pos,Object context){return collisionOverride==null?shape(state):collisionOverride;}
        @Override public Object getSupportShape(Object block,Object state,Object level,Object pos){return collisionOverride==null?shape(state):collisionOverride;}
    }
    private record Binding(DelegatingBlock owner,List<Object> states,BlockShape previous,Shape installed,boolean collision) { }
    private final Map<DelegatingBlock,Binding> bindings=new IdentityHashMap<>();
    private volatile int lightStates;
    public int lightStates(){return lightStates;}
    static BlockShape lightShape(){
        var directions=new EnumMap<Direction,Object>(Direction.class);
        for(var facing:List.of(Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST)){var box=StringLightRules.outline(facing);directions.put(facing,ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(box[0]/16,box[1]/16,box[2]/16,box[3]/16,box[4]/16,box[5]/16)));}
        return new Shape(directions.get(Direction.NORTH),Map.copyOf(directions),ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(0,0,0,0,0,0)));
    }
    @EventHandler(priority=EventPriority.MONITOR) public synchronized void reload(CraftEngineReloadEvent event) {
        close();
        var side=ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(1/16d,11/16d,0,15/16d,1,1));
        var holder=new Shape(ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(0,11/16d,1/16d,1,1,15/16d)),Map.of(Direction.EAST,side,Direction.WEST,side));
        var racks=new EnumMap<BottleStorageLayout,Shape>(BottleStorageLayout.class);
        var lights=(Shape)lightShape();int lightCount=0;
        var drinkAnchor = new Shape(ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(0, 0, 0, 0, 0, 0)), null);
        // The lower half is always solid. The raised half rotates with the tipped tub.
        var low = ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(0, 0, 0, 1, .5, 1));
        var tilted = new EnumMap<Direction, Object>(Direction.class);
        for (var facing : List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST)) {
            var v = facing.vector();
            var upper = ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(
                    v.x() > 0 ? .5 : 0, .5, v.z() > 0 ? .5 : 0,
                    v.x() < 0 ? .5 : 1, 1, v.z() < 0 ? .5 : 1));
            tilted.put(facing, ShapesProxy.INSTANCE.or(low, upper));
        }
        var pressingTub = new Shape(low, Map.copyOf(tilted));
        // Match the actual player-head carrier exactly on both sides.
        var tapDirections=new EnumMap<Direction,Object>(Direction.class);
        for(var facing:List.of(Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST)){
            Object skull=BlockStateUtils.blockDataToBlockState(org.bukkit.Bukkit.createBlockData("minecraft:player_wall_head[facing="+facing.name().toLowerCase(Locale.ROOT)+"]"));
            tapDirections.put(facing,BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.getCollisionShape(skull,null,null,
                    net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.CollisionContextProxy.INSTANCE.empty()));
        }
        var tap=new Shape(tapDirections.get(Direction.NORTH),Map.copyOf(tapDirections));
        for(var kind:List.of(BottleStorageLayout.HOLDER,BottleStorageLayout.CIRCULAR)) {
            var directions=new EnumMap<Direction,Object>(Direction.class);
            for(var facing:List.of(Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST)) {
                var box=kind.shape(facing);directions.put(facing,ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(box.x()/16,box.y()/16,box.z()/16,box.maxX()/16,box.maxY()/16,box.maxZ()/16)));
            }
            racks.put(kind, new Shape(directions.get(Direction.NORTH), Map.copyOf(directions),
                    kind == BottleStorageLayout.HOLDER ? drinkAnchor.box() : null));
        }
        try{for(var definition:CraftEngineBlocks.loadedBlocks().values()) {
            var id=definition.id().asString();
            var behavior=definition.defaultState().behavior();
            boolean isShaker=id.equals("kaleidoscope_tavern:shaker")&&behavior.getFirst(com.dirges.kaleidoscope.runtime.block.behavior.WorkstationBehavior.class)!=null;
            boolean isPressingTub=behavior.getFirst(PressingTubBehavior.class)!=null;
            boolean isTap=behavior.getFirst(TapBehavior.class)!=null;
            var drink = behavior.getFirst(DrinkBehavior.class);
            // Leave native barrier shapes untouched. Only proxy furniture needs a non-solid anchor.
            boolean isDrink = drink != null && drink.usesCollisionFurniture();
            if(!isShaker&&!isPressingTub&&!isTap&&!isDrink&&behavior.getFirst(StringLightsBehavior.class)==null&&behavior.getFirst(BarCabinetBehavior.class)==null&&
                    behavior.getFirst(GlasswareHolderBehavior.class)==null&&behavior.getFirst(BottleRackBehavior.class)==null)continue;
            for(var state:definition.variantProvider().states()) {
                var cabinet=state.behavior().getFirst(BarCabinetBehavior.class);double inset=cabinet==null?0:cabinet.shapeInset/16;
                var rack=state.behavior().getFirst(BottleRackBehavior.class);
                boolean light=state.behavior().getFirst(StringLightsBehavior.class)!=null;
                var shape=isDrink||isShaker?drinkAnchor:light?lights:isTap?tap:isPressingTub?pressingTub:rack!=null?racks.get(rack.layout):cabinet==null?holder:new Shape(ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(inset,inset,inset,1-inset,1-inset,1-inset)),null);
                Object nativeState=state.customBlockState().minecraftState();var owner=(DelegatingBlock)BlockStateUtils.getBlockOwner(nativeState);
                var binding=bindings.get(owner);
                if(binding==null){binding=new Binding(owner,new ArrayList<>(),owner.shapeDelegate().value(),shape,BlockBehaviourProxy.INSTANCE.hasCollision(owner));bindings.put(owner,binding);owner.shapeDelegate().bindValue(shape);BlockBehaviourProxy.INSTANCE.setHasCollision(owner,!light&&!isDrink&&!isShaker&&shape.collisionOverride()==null);}
                binding.states.add(nativeState);ShapeStateCache.rebuildGeometry(nativeState);
                if(isPressingTub||isTap||isDrink||isShaker){
                    // Native initCache derives water attenuation again; restore the
                    // explicitly configured transparent carrier after changing shape.
                    var proxy=BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE;
                    proxy.setLightDampening(nativeState,state.settings().blockLight());
                }
                if(light)lightCount++;
            }
        }
        lightStates=lightCount;
        }catch(RuntimeException|Error error){try{close();}catch(RuntimeException cleanup){error.addSuppressed(cleanup);}throw error;}
    }
    @Override public synchronized void close() {
        lightStates=0;
        for(var binding:bindings.values())if(binding.owner.shapeDelegate().value()==binding.installed){binding.owner.shapeDelegate().bindValue(binding.previous);BlockBehaviourProxy.INSTANCE.setHasCollision(binding.owner,binding.collision);for(Object state:binding.states)ShapeStateCache.rebuildGeometry(state);}
        bindings.clear();
    }
}
