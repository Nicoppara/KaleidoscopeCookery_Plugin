package com.dirges.kaleidoscope.tavern.drinking;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.BiFunction;
import java.util.concurrent.atomic.AtomicBoolean;

/** Defined in the server loader; inactive entities incur only a UUID map lookup. */
public final class WaterWalkingBridge {
    public static final ConcurrentMap<UUID,BiFunction<Object,Object,Object>> handlers=new ConcurrentHashMap<>();
    public static final AtomicBoolean installed=new AtomicBoolean();
    private WaterWalkingBridge(){ }
    public static Object adjust(UUID id,Object actor,Object movement) {
        if(id==null)return movement;
        var callback=handlers.get(id);return callback==null?movement:callback.apply(actor,movement);
    }
}
