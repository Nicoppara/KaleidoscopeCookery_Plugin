package com.dirges.kaleidoscope.runtime.util;

import java.lang.invoke.*;
import java.lang.reflect.Field;
import java.util.Map;

/** Paper stores capture state on Level; Folia stores it on the current region's world data. */
public final class NativeWorldCapture {
    private static final MethodHandle DATA;
    private static final Class<?> DATA_TYPE;
    static {
        try {
            var level=Class.forName("net.minecraft.world.level.Level");
            boolean folia=net.kaleidoscope.lib.api.runtime.ServerPlatform.folia();
            DATA_TYPE=folia?Class.forName("io.papermc.paper.threadedregions.RegionizedWorldData"):level;
            DATA=folia?MethodHandles.publicLookup().unreflect(level.getMethod("getCurrentWorldData")).asType(MethodType.methodType(Object.class,Object.class)):MethodHandles.identity(Object.class);
        }catch(ReflectiveOperationException error){throw new ExceptionInInitializerError(error);}
    }
    private NativeWorldCapture(){ }
    public static Object data(Object level){try{return DATA.invokeExact(level);}catch(Throwable error){throw new IllegalStateException("Cannot access native capture owner",error);}}
    public static Field field(String name){try{return DATA_TYPE.getField(name);}catch(ReflectiveOperationException error){throw new IllegalStateException("Missing native capture field: "+name,error);}}
}
