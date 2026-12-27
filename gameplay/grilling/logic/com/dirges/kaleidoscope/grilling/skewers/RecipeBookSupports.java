package com.dirges.kaleidoscope.grilling.skewers;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Only loaded books are indexed; physics uses the book cell and source-facing direction. */
public final class RecipeBookSupports implements AutoCloseable {
    private static final class WorldIndex {
        final ConcurrentMap<Long,Set<Watch>> positions=new ConcurrentHashMap<>(),chunks=new ConcurrentHashMap<>();
    }
    public static final class Watch implements AutoCloseable {
        private final RecipeBookSupports owner;
        final Object world;final long position,chunk;final int direction;final Runnable action;
        private final AtomicBoolean alive=new AtomicBoolean(true);
        private final AtomicLong revision=new AtomicLong();
        private Watch(RecipeBookSupports owner,Object world,long position,long chunk,int direction,Runnable action){this.owner=owner;this.world=world;this.position=position;this.chunk=chunk;this.direction=direction;this.action=action;}
        public boolean live(){return alive.get()&&!owner.closed;}
        public long revision(){return revision.get();}
        private void signal(){if(live()){revision.incrementAndGet();action.run();}}
        @Override public void close(){owner.remove(this);}
    }
    private final ConcurrentMap<Object,WorldIndex> worlds=new ConcurrentHashMap<>();
    private volatile boolean closed;
    public Set<Object> worlds(){return Collections.unmodifiableSet(worlds.keySet());}
    public static long chunk(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
    public Watch add(Object world,long position,long chunk,int direction,Runnable action){
        Objects.requireNonNull(world);Objects.requireNonNull(action);if(direction<0||direction>5)throw new IllegalArgumentException("Invalid support direction");
        var watch=new Watch(this,world,position,chunk,direction,action);
        worlds.compute(world,(ignored,current)->{if(closed){watch.alive.set(false);return current;}if(current==null)current=new WorldIndex();current.positions.computeIfAbsent(position,key->ConcurrentHashMap.newKeySet()).add(watch);current.chunks.computeIfAbsent(chunk,key->ConcurrentHashMap.newKeySet()).add(watch);return current;});return watch;
    }
    private void remove(Watch watch){if(!watch.alive.compareAndSet(true,false))return;worlds.computeIfPresent(watch.world,(ignored,current)->{remove(current.positions,watch.position,watch);remove(current.chunks,watch.chunk,watch);return current.positions.isEmpty()?null:current;});}
    private static void remove(ConcurrentMap<Long,Set<Watch>> map,long key,Watch watch){map.computeIfPresent(key,(ignored,entries)->{entries.remove(watch);return entries.isEmpty()?null:entries;});}
    public void shape(Object world, long position, int direction) {
        var index = worlds.get(world);
        if (index != null && direction >= 0) signal(index.positions.get(position), direction);
    }

    public void chunkLoaded(Object world, int x, int z) {
        var index = worlds.get(world);
        if (index != null) signal(index.chunks.get(chunk(x, z)), -1);
    }

    private static void signal(Set<Watch> watches, int direction) {
        if (watches == null) return;
        for (Watch watch : watches) {
            if (direction == -1 || watch.direction == direction) watch.signal();
        }
    }

    public void refresh() {
        for (var index : worlds.values()) {
            for (var watches : index.positions.values()) signal(watches, -1);
        }
    }

    @Override public void close() {
        // live() also checks closed, so individual handles need no shutdown traversal.
        closed = true;
        worlds.clear();
    }
}
