package com.dirges.kaleidoscope.tavern.drinking;

import java.lang.reflect.*;
import java.util.*;
import java.util.function.Consumer;

/** Owned by one connection's event loop; preserve upstream membership while borrowing the entry for yellow glow. */
public final class GoldTeams {
    private static final class Native {
        static final Class<?> PACKET=type("net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket");
        static final Constructor<?> COPY=constructor(PACKET,String.class,int.class,Optional.class,Collection.class);
        static final Method NAME=method(PACKET,"getName"),PLAYERS=method(PACKET,"getPlayers"),PARAMS=method(PACKET,"getParameters");
        static final Field MODE=field(PACKET,"method");
    }
    private final String name="ictlq_"+UUID.randomUUID().toString().substring(0,8);
    private final Map<String,String> upstream=new HashMap<>();
    private final Set<String> owned=new HashSet<>();
    private boolean created;
    private Object parameters;
    public static boolean packet(Object packet) {return Native.PACKET.isInstance(packet);}
    public void seed(String entry,String team) {upstream.putIfAbsent(entry,team==null?"":team);}
    public Object filter(Object packet) {
        if(!Native.PACKET.isInstance(packet)) return packet;
        String team=(String)call(Native.NAME,packet);int mode=(int)read(Native.MODE,packet);
        @SuppressWarnings("unchecked") Collection<String> players=(Collection<String>)call(Native.PLAYERS,packet);
        List<String> filtered=observe(mode,team,players,upstream,owned);
        return filtered==null?packet:make(Native.COPY,team,mode,call(Native.PARAMS,packet),filtered);
    }
    public static List<String> observe(int mode,String team,Collection<String> players,Map<String,String> upstream,Set<String> owned) {
        if(mode==0||mode==3) for(String entry:players) upstream.put(entry,team);
        else if(mode==4) for(String entry:players) {if(team.equals(upstream.get(entry))) upstream.put(entry,"");}
        else if(mode==1) upstream.replaceAll((entry,value)->value.equals(team)?"":value);
        if((mode==0||mode==3||mode==4) && players.stream().anyMatch(owned::contains)) return players.stream().filter(entry->!owned.contains(entry)).toList();
        return null;
    }
    public void apply(String entry,boolean active,Consumer<Object> send) {
        if(active) {
            if(!owned.add(entry)) return;
            if(!created) create(send);else send.accept(make(Native.COPY,name,3,Optional.empty(),List.of(entry)));
        } else if(owned.remove(entry)) {
            // Removing a whole private team is safe even if another packet provider changed membership.
            if(created) send.accept(make(Native.COPY,name,1,Optional.empty(),List.of()));created=false;
            if(!owned.isEmpty()) create(send);
            restore(List.of(entry),send);
        }
    }
    private void create(Consumer<Object> send) {
        if(parameters==null) {
            parameters=com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().packetOperation("gold_parameters",name);
        }
        send.accept(make(Native.COPY,name,0,parameters,List.copyOf(owned)));created=true;
    }
    private void restore(Collection<String> entries,Consumer<Object> send) {
        Map<String,List<String>> groups=new HashMap<>();
        for(String entry:entries) {String team=upstream.get(entry);if(team!=null && !team.isEmpty()) groups.computeIfAbsent(team,key->new ArrayList<>()).add(entry);}
        groups.forEach((team,members)->send.accept(make(Native.COPY,team,3,Optional.empty(),members)));
    }
    public boolean clear(Consumer<Object> send) {
        boolean any=created||!owned.isEmpty();
        if(created) send.accept(make(Native.COPY,name,1,Optional.empty(),List.of()));
        restore(owned,send);owned.clear();created=false;return any;
    }
    public void resume(Consumer<Object> send) {clear(send);}
    private static Class<?> type(String name) {try{return Class.forName(name);}catch(ClassNotFoundException error){throw new IllegalStateException(error);}}
    private static Constructor<?> constructor(Class<?> owner,Class<?>... args) {try{var ctor=owner.getDeclaredConstructor(args);ctor.setAccessible(true);return ctor;}catch(ReflectiveOperationException error){throw new IllegalStateException(error);}}
    private static Method method(Class<?> owner,String name,Class<?>... args) {try{return owner.getMethod(name,args);}catch(ReflectiveOperationException error){throw new IllegalStateException(error);}}
    private static Field field(Class<?> owner,String name) {try{var field=owner.getDeclaredField(name);field.setAccessible(true);return field;}catch(ReflectiveOperationException error){throw new IllegalStateException(error);}}
    private static Object read(Field field,Object target) {try{return field.get(target);}catch(ReflectiveOperationException error){throw new IllegalStateException(error);}}
    private static Object make(Constructor<?> ctor,Object... args) {try{return ctor.newInstance(args);}catch(ReflectiveOperationException error){throw new IllegalStateException(error);}}
    private static Object call(Method method,Object target,Object... args) {try{return method.invoke(target,args);}catch(ReflectiveOperationException error){throw new IllegalStateException(error);}}
}
