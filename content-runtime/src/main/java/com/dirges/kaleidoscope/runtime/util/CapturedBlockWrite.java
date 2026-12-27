package com.dirges.kaleidoscope.runtime.util;

import java.lang.invoke.*;
import java.util.Map;
import java.util.Objects;

/** Preserve native capture records rather than submitting a second AIR proposal when undoing a tree. */
public final class CapturedBlockWrite {
    private static final Class<?> LEVEL;
    private static final MethodHandle CAPTURING,STATES,GET_STATE,GET_FLAGS,SET_STATE,SET_FLAGS;
    static {
        try {
            var lookup=MethodHandles.publicLookup();LEVEL=Class.forName("net.minecraft.world.level.Level");
            Class<?> record=Class.forName("org.bukkit.craftbukkit.block.CraftBlockState"),state=Class.forName("net.minecraft.world.level.block.state.BlockState");
            CAPTURING=lookup.unreflectGetter(NativeWorldCapture.field("captureTreeGeneration")).asType(MethodType.methodType(boolean.class,Object.class));
            STATES=lookup.unreflectGetter(NativeWorldCapture.field("capturedBlockStates")).asType(MethodType.methodType(Object.class,Object.class));
            GET_STATE=lookup.unreflect(record.getMethod("getHandle")).asType(MethodType.methodType(Object.class,Object.class));
            GET_FLAGS=lookup.unreflect(record.getMethod("getFlags")).asType(MethodType.methodType(int.class,Object.class));
            SET_STATE=lookup.unreflect(record.getMethod("setBlock",state)).asType(MethodType.methodType(void.class,Object.class,Object.class));
            SET_FLAGS=lookup.unreflect(record.getMethod("setFlags",int.class)).asType(MethodType.methodType(void.class,Object.class,int.class));
        } catch(ReflectiveOperationException error) {throw new ExceptionInInitializerError(error);}
    }
    private final Map<Object,Object> states;
    private final Object pos,target,before,beforeState;
    private final int beforeFlags;
    private Object written;
    private int writtenFlags;
    public CapturedBlockWrite(Map<Object,Object> states,Object pos,Object target) {
        this.states=Objects.requireNonNull(states);this.pos=Objects.requireNonNull(pos);this.target=Objects.requireNonNull(target);
        before=states.get(pos);beforeState=before==null?null:state(before);beforeFlags=before==null?0:flags(before);
    }
    @SuppressWarnings("unchecked") public static Map<Object,Object> activeStates(Object level) {
        if(!LEVEL.isInstance(level))return null;
        try {Object data=NativeWorldCapture.data(level);return (boolean)CAPTURING.invokeExact(data)?(Map<Object,Object>)(Object)STATES.invokeExact(data):null;}
        catch(Throwable error){throw failure(error);}
    }
    public void capture() {written=states.get(pos);if(written!=null)writtenFlags=flags(written);}
    public boolean matches() {return written!=null&&states.get(pos)==written&&state(written)==target&&flags(written)==writtenFlags;}
    public void restore() {
        if(!matches())return;
        if(before==null){states.remove(pos,written);return;}
        if(before==written) {
            try {SET_STATE.invokeExact(before,beforeState);SET_FLAGS.invokeExact(before,beforeFlags);}
            catch(Throwable error){throw failure(error);}
        } else states.replace(pos,written,before);
    }
    private static Object state(Object record){try{return (Object)GET_STATE.invokeExact(record);}catch(Throwable error){throw failure(error);}}
    private static int flags(Object record){try{return (int)GET_FLAGS.invokeExact(record);}catch(Throwable error){throw failure(error);}}
    private static RuntimeException failure(Throwable error){return error instanceof RuntimeException value?value:new IllegalStateException("Native block capture failed",error);}
}
