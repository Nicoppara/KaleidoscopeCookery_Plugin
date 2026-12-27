package com.dirges.kaleidoscope.grilling.oil;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.inventory.EquipmentSlot;

/** One short-lived use-on/use echo marker per connected placer; never owns or accesses world objects. */
final class OilPlacementGuard {
    private static final int MAX_TICK_DELTA=2; // A stock client uses a four-tick interval between new right clicks.
    // Conditional removal must identify the exact click, even for identical packets in one tick.
    private static final class Placement {
        final UUID world;
        final int x, y, z;
        final EquipmentSlot hand;
        final long tick;

        Placement(UUID world, int x, int y, int z, EquipmentSlot hand, long tick) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.hand = hand;
            this.tick = tick;
        }
    }
    private final ConcurrentHashMap<UUID,Placement> placed=new ConcurrentHashMap<>();

    void remember(UUID player,UUID world,int x,int y,int z,EquipmentSlot hand,long tick){
        placed.put(player,new Placement(world,x,y,z,hand,tick));
    }
    boolean consume(UUID player,UUID world,int x,int y,int z,EquipmentSlot hand,long tick){
        var entry=placed.get(player);
        if(entry==null||!entry.world.equals(world))return false;
        long age=tick-entry.tick;
        if(age<0||age>MAX_TICK_DELTA){placed.remove(player,entry);return false;}
        return x==entry.x&&y==entry.y&&z==entry.z&&hand==entry.hand&&placed.remove(player,entry);
    }
    void forget(UUID player){placed.remove(player);}
    void clear(){placed.clear();}
}
