package com.dirges.kaleidoscope.grilling.orchard;

import java.lang.invoke.*;
import net.momirealms.craftengine.proxy.minecraft.util.RandomSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockStateProxy;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;

/** Cached native entry points preserve the native random stream and damage result. */
public final class PepperNative {
    private static final MethodHandle INT=method(RandomSourceProxy.CLASS,"nextInt",MethodType.methodType(int.class,Object.class,int.class),int.class);
    private static final MethodHandle FLOAT=method(RandomSourceProxy.CLASS,"nextFloat",MethodType.methodType(float.class,Object.class));
    private PepperNative() { }
    public static int nextInt(Object random,int bound) {try{return (int)INT.invokeExact(random,bound);}catch(Throwable error){throw failure("nextInt",error);}}
    public static float nextFloat(Object random) {try{return (float)FLOAT.invokeExact(random);}catch(Throwable error){throw failure("nextFloat",error);}}
    public static void schedule(Object level,Object pos,Object block,int delay) {com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().scheduleBlockTick(level,pos,block,delay);}
    public static void slow(Object entity,Object state) {com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().slowInBlock(entity,state);}
    public static boolean sting(Object entity,Object level) {
        return com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().berryDamage(entity);
    }
    private static Class<?> type(String name) {try{return Class.forName(name);}catch(ClassNotFoundException error){throw new ExceptionInInitializerError(error);}}
    private static MethodHandle method(Class<?> owner,String name,MethodType signature,Class<?>... args) {try{return MethodHandles.publicLookup().unreflect(owner.getMethod(name,args)).asType(signature);}catch(ReflectiveOperationException error){throw new ExceptionInInitializerError(error);}}
    private static IllegalStateException failure(String operation,Throwable error) {return new IllegalStateException("Native pepper operation failed: "+operation,error);}
}
