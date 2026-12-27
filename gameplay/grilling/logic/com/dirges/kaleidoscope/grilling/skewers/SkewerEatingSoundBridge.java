package com.dirges.kaleidoscope.grilling.skewers;

import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;

/** Server-loader data only; callbacks are removed at use end and plugin shutdown. */
public final class SkewerEatingSoundBridge {
    public static final ConcurrentMap<UUID,BiFunction<Object,Object,Object>> handlers=new ConcurrentHashMap<>();
    public static final ThreadLocal<Object> consumer=new ThreadLocal<>();
    public static final ThreadLocal<Object> emitter=new ThreadLocal<>();
    public static final AtomicBoolean installed=new AtomicBoolean();
    public static volatile Object empty,eat,burp;
    public static volatile java.lang.reflect.Method uuid;
    private SkewerEatingSoundBridge(){ }
    public static boolean same(Object first,Object second){return first==second||first!=null&&first.equals(second);}
    public static boolean foodSound(Object sound){return same(sound,empty)||same(sound,eat)||same(sound,burp);}
    public static boolean play(UUID actor,Object sound,float volume,float pitch){if(!actor.equals(emitter.get())||!foodSound(sound))return false;var handler=handlers.get(actor);if(handler==null)return false;try{return Boolean.TRUE.equals(handler.apply(sound,new float[]{volume,pitch}));}catch(RuntimeException failed){return false;}}
    public static Object completion(Object sound){return consumer.get()!=null&&same(sound,empty)?eat:sound;}
    public static Object begin(Object actor){return begin(consumer,actor,false);}
    public static Object beginEmit(Object actor){return begin(emitter,actor,true);}
    private static Object begin(ThreadLocal<Object> context,Object actor,boolean idOnly){Object old=context.get();context.remove();if(!handlers.isEmpty())try{Object id=uuid.invoke(actor);if(handlers.containsKey(id))context.set(idOnly?id:actor);}catch(ReflectiveOperationException ignored){/* Keep the original food path if the native actor cannot be identified. */}return old;}
}
