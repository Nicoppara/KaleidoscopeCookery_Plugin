package com.dirges.kaleidoscope.runtime.block;

/** Implements both published CE shape signatures; server arguments are in vanilla order. */
public interface CompatibleBlockShape extends net.momirealms.craftengine.core.block.BlockShape {
    Object getShape(Object block,Object state,Object world,Object pos,Object context);
    Object getCollisionShape(Object block,Object state,Object world,Object pos,Object context);
    Object getSupportShape(Object block,Object state,Object world,Object pos);
    default Object getShape(Object block,Object[] args){return getShape(block,args[0],args[1],args[2],args[3]);}
    default Object getCollisionShape(Object block,Object[] args){return getCollisionShape(block,args[0],args[1],args[2],args[3]);}
    default Object getSupportShape(Object block,Object[] args){return getSupportShape(block,args[0],args[1],args[2]);}
}
