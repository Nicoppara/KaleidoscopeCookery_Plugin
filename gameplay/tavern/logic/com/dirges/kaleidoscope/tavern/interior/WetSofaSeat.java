package com.dirges.kaleidoscope.tavern.interior;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;

/** Native passenger exit and seat lifecycle are implemented by the matching Lib adapter. */
public final class WetSofaSeat {
    private WetSofaSeat() { }
    static Entity mount(Player player,double x,int y,double z,float yaw,double seatedFeetY) {
        return NativeGameplay.bridge().mountWetSeat(player,x,y,z,yaw,seatedFeetY);
    }
    public static void beforeRemove(Entity entity) { NativeGameplay.bridge().beforeRemoveSeat(entity); }
}
