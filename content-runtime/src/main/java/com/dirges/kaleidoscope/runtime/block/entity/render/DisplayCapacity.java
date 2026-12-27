package com.dirges.kaleidoscope.runtime.block.entity.render;

import java.util.*;
import java.util.function.Function;
import java.util.function.IntSupplier;

/** Prepare an expanded identity table before publishing it to any viewer. */
final class DisplayCapacity {
    record State(int[] ids,UUID[] uuids,Object[] remove,Object removeAll,long[] generations,long[] appearances) { }
    private DisplayCapacity(){ }
    static State grow(State previous,int required,IntSupplier nextId,Function<int[],Object> removal) {
        if(required<0)throw new IllegalArgumentException("Negative display capacity");
        int size=previous==null?0:previous.ids.length;
        if(previous!=null&&required<=size)return previous;
        int[] ids=previous==null?new int[required]:Arrays.copyOf(previous.ids,required);
        UUID[] uuids=previous==null?new UUID[required]:Arrays.copyOf(previous.uuids,required);
        Object[] remove=previous==null?new Object[required]:Arrays.copyOf(previous.remove,required);
        long[] generations=previous==null?new long[required]:Arrays.copyOf(previous.generations,required);
        long[] appearances=previous==null?new long[required]:Arrays.copyOf(previous.appearances,required);
        for(int i=size;i<required;i++) {
            ids[i]=nextId.getAsInt();uuids[i]=UUID.randomUUID();remove[i]=removal.apply(new int[]{ids[i]});
        }
        return new State(ids,uuids,remove,removal.apply(ids),generations,appearances);
    }
}
