package com.dirges.kaleidoscope.runtime.effect;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** JDK-only server-loader state; remove our exact objects, never value-equal native/external particles. */
public final class EffectParticleProjection {
    public final WeakReference<Object> actor;
    public final Map<UUID,List<Object>> contributions=new ConcurrentHashMap<>();
    private List<Object> previous=List.of(),installed;
    private boolean baseAmbient,updating;
    public boolean failed;
    public boolean ambient;
    public EffectParticleProjection(Object actor){this.actor=new WeakReference<>(Objects.requireNonNull(actor));}
    public boolean begin(){if(updating)return false;updating=true;return true;}
    public void end(){updating=false;}
    public List<Object> merge(List<?> current,boolean currentAmbient,Map<UUID,Boolean> enabled,boolean nativeRefresh){
        var base=new ArrayList<Object>(current.size());int removed=0;
        if(nativeRefresh){base.addAll(current);baseAmbient=currentAmbient;}
        else{
            var counts=new IdentityHashMap<Object,Integer>();for(Object value:previous)counts.merge(value,1,Integer::sum);
            for(Object value:current){int count=counts.getOrDefault(value,0);if(count==0)base.add(value);else{removed++;if(count==1)counts.remove(value);else counts.put(value,count-1);}}
            if(installed!=current&&removed==0||currentAmbient)baseAmbient=currentAmbient;
        }
        var own=new ArrayList<Object>();for(var entry:contributions.entrySet())if(Boolean.TRUE.equals(enabled.get(entry.getKey())))own.addAll(entry.getValue());
        previous=List.copyOf(own);base.addAll(own);ambient=own.isEmpty()?baseAmbient:false;installed=List.copyOf(base);return installed;
    }
}
