package com.dirges.kaleidoscope.grilling.grill;

import com.dirges.kaleidoscope.grilling.orchard.PepperLeavesBehavior;
import com.dirges.kaleidoscope.grilling.orchard.PepperSaplingBehavior;
import com.dirges.kaleidoscope.grilling.rack.AdvancedRackBehavior;
import com.dirges.kaleidoscope.grilling.skewers.SkewerPlateBehavior;
import com.dirges.kaleidoscope.grilling.cookery.ApplianceShapes;
import com.dirges.kaleidoscope.grilling.rack.RackSlotPolicy;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.ShapesProxy;
import org.bukkit.event.*;
import java.lang.invoke.*;
import java.lang.reflect.Field;
import java.util.*;
import com.dirges.kaleidoscope.grilling.rack.AdvancedRackController;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.Bukkit;

/** Server shapes preserve the source; vanilla carrier prediction requires client acceptance. */
public final class GrillingShapes implements Listener,AutoCloseable {
    private static final MethodHandle ABOVE;
    private static final Field DYNAMIC;
    private static final Class<?> LEVEL;
    private static final Object EMPTY=box(0,0,0,0,0,0);
    static {
        try {
            LEVEL=Class.forName("net.minecraft.world.level.Level");
            var context=Class.forName("net.minecraft.world.phys.shapes.CollisionContext");
            ABOVE=MethodHandles.publicLookup().unreflect(context.getMethod("isAbove",Class.forName("net.minecraft.world.phys.shapes.VoxelShape"),Class.forName("net.minecraft.core.BlockPos"),boolean.class))
                    .asType(MethodType.methodType(boolean.class,Object.class,Object.class,Object.class,boolean.class));
            DYNAMIC=Class.forName("net.minecraft.world.level.block.state.BlockBehaviour").getDeclaredField("dynamicShape");DYNAMIC.setAccessible(true);
        } catch(ReflectiveOperationException error) {throw new ExceptionInInitializerError(error);}
    }
    private record Shape(Object outline,Object collision,boolean leaves,Map<Direction,Object> facing) implements com.dirges.kaleidoscope.runtime.block.CompatibleBlockShape {
        private Object outline(Object state,Object level,Object pos) {
            if(facing!=null) {
                // Cache initialization uses an empty BlockGetter without a world.
                if(!LEVEL.isInstance(level)||pos==null)return outline;
                var world=LevelProxy.INSTANCE.getWorld(level);
                var at=LocationUtils.fromBlockPos(pos);
                if(world==null||!Bukkit.isOwnedByCurrentRegion(world,at.x()>>4,at.z()>>4))return outline;
                var storage=BukkitAdaptor.adapt(world).storageWorld();
                var entity=storage==null?null:storage.getBlockEntityAtIfLoaded(at,false);
                var rack=entity==null?null:entity.controller.get(AdvancedRackController.class,0);
                return rack==null?outline:facing.getOrDefault(rack.facing(),outline);
            }
            return outline;
        }
        @Override public Object getShape(Object block,Object state,Object level,Object pos,Object context) {return outline(state,level,pos);}
        @Override public Object getCollisionShape(Object block,Object state,Object level,Object pos,Object context) {
            if(!leaves)return collision==null?outline(state,level,pos):collision;
            try {return (boolean)ABOVE.invokeExact(context,collision,pos,true)?collision:EMPTY;}
            catch(Throwable error) {throw new IllegalStateException("Pepper leaf collision context failed",error);}
        }
        @Override public Object getSupportShape(Object block,Object state,Object level,Object pos) {return collision==null?outline(state,level,pos):collision;}
    }
    private record Binding(DelegatingBlock owner,List<Object> states,BlockShape previous,Shape installed,boolean collision,boolean dynamic) { }
    private final Map<DelegatingBlock,Binding> bindings=new IdentityHashMap<>();
    @EventHandler(priority=EventPriority.MONITOR) public synchronized void reload(CraftEngineReloadEvent event) {
        close();
        var grill=ApplianceShapes.grill(Direction.NORTH);var racks=new EnumMap<Direction,Object>(Direction.class);
        for(var facing:List.of(Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST)) {
            var rack=RackSlotPolicy.shape(facing);racks.put(facing,box(rack.x(),rack.y(),rack.z(),rack.maxX(),rack.maxY(),rack.maxZ()));
        }
        var plate=ApplianceShapes.PLATE;
        var grillShape=new Shape(box(grill.x(),grill.y(),grill.z(),grill.maxX(),grill.maxY(),grill.maxZ()),null,false,null);var rackShape=new Shape(racks.get(Direction.SOUTH),null,false,Map.copyOf(racks));
        var plateShape=new Shape(box(plate.x(),plate.y(),plate.z(),plate.maxX(),plate.maxY(),plate.maxZ()),null,false,null);
        var leafShape=new Shape(box(0,0,0,16,16,16),box(0,15,0,16,16,16),true,null);var saplingShape=new Shape(box(2,0,2,14,12,14),EMPTY,false,null);
        for(var definition:CraftEngineBlocks.loadedBlocks().values()) for(var state:definition.variantProvider().states()) {
            boolean leaves=state.behavior().getFirst(PepperLeavesBehavior.class)!=null,sapling=state.behavior().getFirst(PepperSaplingBehavior.class)!=null;
            Shape shape=leaves?leafShape:sapling?saplingShape:state.behavior().getFirst(GrillBehavior.class)!=null?grillShape:state.behavior().getFirst(AdvancedRackBehavior.class)!=null?rackShape:
                    state.behavior().getFirst(SkewerPlateBehavior.class)!=null?plateShape:null;
            if(shape==null)continue;
            Object nativeState=state.customBlockState().minecraftState();var owner=(DelegatingBlock)BlockStateUtils.getBlockOwner(nativeState);
            var bound=bindings.get(owner);
            if(bound!=null) {
                if(bound.installed!=shape)throw new IllegalStateException("Different grilling geometries share one native block owner");
                bound.states.add(nativeState);BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.initCache(nativeState);continue;
            }
            try {
                bindings.put(owner,new Binding(owner,new ArrayList<>(List.of(nativeState)),owner.shapeDelegate().value(),shape,BlockBehaviourProxy.INSTANCE.hasCollision(owner),DYNAMIC.getBoolean(owner)));
                owner.shapeDelegate().bindValue(shape);BlockBehaviourProxy.INSTANCE.setHasCollision(owner,!sapling);DYNAMIC.setBoolean(owner,leaves||shape==rackShape);
                BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.initCache(nativeState);
            } catch(IllegalAccessException error) {throw new IllegalStateException("Pepper shape cache binding failed",error);}
        }
    }
    private static Object box(double x,double y,double z,double maxX,double maxY,double maxZ) {return ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(x/16,y/16,z/16,maxX/16,maxY/16,maxZ/16));}
    @Override public synchronized void close() {
        for(var binding:bindings.values()) if(binding.owner.shapeDelegate().value()==binding.installed) {
            try {
                binding.owner.shapeDelegate().bindValue(binding.previous);BlockBehaviourProxy.INSTANCE.setHasCollision(binding.owner,binding.collision);DYNAMIC.setBoolean(binding.owner,binding.dynamic);
                for(Object state:binding.states)BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.initCache(state);
            } catch(IllegalAccessException error) {throw new IllegalStateException("Pepper shape cache restore failed",error);}
        }
        bindings.clear();
    }
}
