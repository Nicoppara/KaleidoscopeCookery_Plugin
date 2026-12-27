package com.dirges.kaleidoscope.end.consumption;

import org.bukkit.entity.Player;

final class DreamFlight {
    private DreamFlight() {}

    static void resetCounter(Player player) {
        player.resetFlyingTicks();
    }
}
