package com.dirges.kaleidoscope.runtime.effect;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** Lives in the server loader; only JDK values and opaque native objects cross addon loaders. */
public final class EffectParticleBridge {
    private static final ConcurrentMap<UUID,EffectParticleProjection> states=new ConcurrentHashMap<>();
    private static final Map<UUID,Boolean> owners=new ConcurrentHashMap<>();
    private static AutoCloseable control;
    private static Method data,get,set;
    private static Object particles,ambience;
    private EffectParticleBridge(){ }
    public static synchronized void configure(Method dataGetter,Method reader,Method writer,Object particleKey,Object ambientKey){if(data==null){data=dataGetter;get=reader;set=writer;particles=particleKey;ambience=ambientKey;}}
    public static synchronized void register(UUID owner,Supplier<AutoCloseable> install){if(owners.containsKey(owner))throw new IllegalStateException("Duplicate particle owner");if(control==null)control=Objects.requireNonNull(install.get());owners.put(owner,true);}
    public static void disable(UUID owner){owners.computeIfPresent(owner,(id,value)->false);}
    public static synchronized void unregister(UUID owner){
        Boolean previous=owners.remove(owner);if(previous==null)return;
        if(owners.isEmpty()&&control!=null)try{control.close();control=null;}catch(Exception error){owners.put(owner,previous);throw new IllegalStateException("Cannot restore native effect particle updates",error);}
        // Retirement may bypass a final metadata write; retained UUID entries must still release this owner.
        states.forEach((id,state)->{state.contributions.remove(owner);if(state.actor.get()==null||state.contributions.isEmpty())states.remove(id,state);});
    }
    public static void update(UUID owner,Object actor,UUID id,List<?> values){
        if(!Boolean.TRUE.equals(owners.get(owner)))return;
        var state=states.compute(id,(key,old)->old!=null&&old.actor.get()==actor?old:new EffectParticleProjection(actor));
        state.contributions.put(owner,List.copyOf(values));refresh(actor,id,false);
    }
    public static void remove(UUID owner,Object actor,UUID id){var state=states.get(id);if(state==null||state.actor.get()!=actor)return;state.contributions.remove(owner);refresh(actor,id,false);if(state.contributions.isEmpty())states.remove(id,state);}
    public static void discard(UUID owner,Object actor,UUID id){var state=states.get(id);if(state==null||state.actor.get()!=actor)return;state.contributions.remove(owner);if(state.contributions.isEmpty())states.remove(id,state);}
    @SuppressWarnings("unchecked") public static void refresh(Object actor,UUID id,boolean nativeRefresh){
        var state=states.get(id);if(state==null||state.actor.get()!=actor||!state.begin())return;
        try{Object metadata=data.invoke(actor);var current=(List<?>)get.invoke(metadata,particles);boolean ambient=(boolean)get.invoke(metadata,ambience);var merged=state.merge(current,ambient,owners,nativeRefresh);set.invoke(metadata,particles,merged);set.invoke(metadata,ambience,state.ambient);}
        catch(ReflectiveOperationException|RuntimeException|LinkageError error){if(!state.failed){state.failed=true;java.util.logging.Logger.getLogger("KaleidoscopeAddons").log(java.util.logging.Level.SEVERE,"Cannot merge native status particles; original effect ticks continue",error);}}finally{state.end();}
    }
}
