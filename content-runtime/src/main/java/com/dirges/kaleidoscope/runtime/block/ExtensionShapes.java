package com.dirges.kaleidoscope.runtime.block;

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
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.Bukkit;

/** Server shapes preserve the source; vanilla carrier prediction requires client acceptance. */
public final class ExtensionShapes implements Listener,AutoCloseable {
    private record Profile(java.util.function.Function<ImmutableBlockState,double[][]> boxes, boolean solid, boolean fullOutline) {}
    private final Map<String,Profile> profiles=new HashMap<>();
    public void register(String id,java.util.function.Function<ImmutableBlockState,double[][]> boxes,boolean solid){
        profiles.put(id,new Profile(boxes,solid,false));
    }
    public void registerFullOutline(String id, java.util.function.Function<ImmutableBlockState,double[][]> collision) {
        profiles.put(id, new Profile(collision, true, true));
    }
    private static final Object FULL = box(0,0,0,16,16,16);
    private static final Object EMPTY=box(0,0,0,0,0,0);
    private record Shape(Profile profile, Map<Object,Object> boxes) implements CompatibleBlockShape {
        private Object geometry(Object raw) {
            return boxes.getOrDefault(raw,EMPTY);
        }
        @Override public Object getShape(Object block,Object state,Object level,Object pos,Object context){return profile.fullOutline ? FULL : geometry(state);}
        @Override public Object getCollisionShape(Object block,Object state,Object level,Object pos,Object context){return profile.solid?geometry(state):EMPTY;}
        @Override public Object getSupportShape(Object block,Object state,Object level,Object pos){return profile.solid?geometry(state):EMPTY;}
    }
    private record Binding(DelegatingBlock owner,List<Object> states,BlockShape previous,Shape installed,boolean collision){}
    private final Map<DelegatingBlock,Binding> bindings=new IdentityHashMap<>();
    @EventHandler(priority=EventPriority.MONITOR) public synchronized void reload(CraftEngineReloadEvent event){
        close();
        for(var entry:CraftEngineBlocks.loadedBlocks().entrySet()){
            var profile=profiles.get(entry.getKey().asString());
            if(profile==null)continue;
            var shape=new Shape(profile,new IdentityHashMap<>());
            for(var state:entry.getValue().variantProvider().states()){
                Object raw=state.customBlockState().minecraftState();
                Object merged=EMPTY;
                for(var b:profile.boxes.apply(state)) {
                    var part=box(b[0],b[1],b[2],b[3],b[4],b[5]);
                    merged=merged==EMPTY?part:ShapesProxy.INSTANCE.or(merged,part);
                }
                shape.boxes.put(raw,merged);
                var owner=(DelegatingBlock)BlockStateUtils.getBlockOwner(raw);
                var bound=bindings.computeIfAbsent(owner,k->new Binding(k,new ArrayList<>(),k.shapeDelegate().value(),shape,BlockBehaviourProxy.INSTANCE.hasCollision(k)));
                bound.states.add(raw);
                owner.shapeDelegate().bindValue(shape);
                BlockBehaviourProxy.INSTANCE.setHasCollision(owner,profile.solid);
                ShapeStateCache.rebuildGeometry(raw);
            }
        }
    }
    private static Object box(double x,double y,double z,double maxX,double maxY,double maxZ) {return ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(x/16,y/16,z/16,maxX/16,maxY/16,maxZ/16));}
    @Override public synchronized void close() {
        for(var binding:bindings.values()) if(binding.owner.shapeDelegate().value()==binding.installed) {
            {
                binding.owner.shapeDelegate().bindValue(binding.previous);BlockBehaviourProxy.INSTANCE.setHasCollision(binding.owner,binding.collision);
                for(Object state:binding.states)ShapeStateCache.rebuildGeometry(state);
            }
        }
        bindings.clear();
    }
}
