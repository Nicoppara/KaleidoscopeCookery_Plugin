package com.dirges.kaleidoscope.chinesefood;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.ShapesProxy;
import org.bukkit.event.*;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import com.dirges.kaleidoscope.runtime.block.CompatibleBlockShape;

final class JarShape implements Listener, AutoCloseable, CompatibleBlockShape {
    private final Object shape=ShapesProxy.INSTANCE.or(box(3,0,3,13,10,13),box(5,10,5,11,13,11));
    private DelegatingBlock owner;
    private BlockShape previous;
    private Object state;
    private boolean collision;
    @EventHandler(priority=EventPriority.MONITOR)
    public synchronized void reload(CraftEngineReloadEvent event){
        close();
        for(var definition:CraftEngineBlocks.loadedBlocks().values()){
            if(!definition.id().asString().equals("kaleidoscope_chinesefood:pickle_jar"))continue;
            for(var variant:definition.variantProvider().states()){
                state=variant.customBlockState().minecraftState();
                owner=(DelegatingBlock)BlockStateUtils.getBlockOwner(state);
                previous=owner.shapeDelegate().value();
                collision=BlockBehaviourProxy.INSTANCE.hasCollision(owner);
                owner.shapeDelegate().bindValue(this);
                BlockBehaviourProxy.INSTANCE.setHasCollision(owner,true);
                BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.initCache(state);
                return;
            }
        }
    }
    @Override public synchronized void close(){
        if(owner!=null && owner.shapeDelegate().value()==this){
            owner.shapeDelegate().bindValue(previous);
            BlockBehaviourProxy.INSTANCE.setHasCollision(owner,collision);
            BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.initCache(state);
        }
        owner=null;
    }
    @Override public Object getShape(Object b,Object s,Object w,Object p,Object c){return shape;}
    @Override public Object getCollisionShape(Object b,Object s,Object w,Object p,Object c){return shape;}
    @Override public Object getSupportShape(Object b,Object s,Object w,Object p){return shape;}
    private static Object box(double x,double y,double z,double maxX,double maxY,double maxZ) {return ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(x/16,y/16,z/16,maxX/16,maxY/16,maxZ/16));}
}
