package com.dirges.kaleidoscope.worldliquor.consumption;

import org.bukkit.World;

/** Raw player respawn coordinates resolved across MC 1.21.1-26.3. */
public record RespawnCoordinates(World world, int x, int y, int z) {
    CocktailRespawn.Pos base() {
        return new CocktailRespawn.Pos(x, y, z);
    }
}
