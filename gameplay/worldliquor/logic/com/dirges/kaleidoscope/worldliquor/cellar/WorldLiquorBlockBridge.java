package com.dirges.kaleidoscope.worldliquor.cellar;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/** Main-side bridge isolating MC 26.3 / NMS block & chair-seat calls into the compat sourceSet. */
public interface WorldLiquorBlockBridge {
    WorldLiquorBlockBridge INSTANCE = new com.dirges.kaleidoscope.worldliquor.platform.WorldLiquorBlockCompat();

    Entity mountWorldLiquorChairSeat(Player actor, double x, int blockY, double z);

    void beforeRemoveWorldLiquorChairSeat(Entity entity);

    boolean isRedstoneConductor(Object level, Object pos);

    Object pickupFixedChairWater(Object[] args);

}
