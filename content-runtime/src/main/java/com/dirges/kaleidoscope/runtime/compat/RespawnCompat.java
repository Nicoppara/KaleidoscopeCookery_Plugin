package com.dirges.kaleidoscope.runtime.compat;

import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Multi-version (MC 1.21.1-26.3) player respawn location facade delegating to NMS compat code
 * without leaking server-version types into the main sourceSet.
 */
public final class RespawnCompat {
    public record RespawnPoint(World world, int x, int y, int z) { }

    public interface RespawnSnapshot {
        Location hintBlock();

        void resolve(Plugin plugin, Consumer<Location> onFound);
    }

    private RespawnCompat() { }

    /**
     * Captures a Folia-safe snapshot of the player's configured respawn block (bed/anchor)
     * that can asynchronously load surrounding chunks and validate the exact stand-up position.
     * Returns {@code null} when the player has no configured respawn point.
     */
    public static RespawnSnapshot snapshot(Player player) {
        if (player == null) {
            return null;
        }
        return RespawnPointAdapter.snapshot(player);
    }

    /**
     * Reads the player's raw respawn coordinate (falling back to the overworld/dimension spawn point).
     */
    public static RespawnPoint respawnTarget(Player player) {
        if (player == null) {
            return null;
        }
        return RespawnPointAdapter.respawnTarget(player);
    }

    /**
     * Checks whether the given block coordinate has clear feet/head collision and solid/liquid support below.
     */
    public static boolean isPositionSafe(World world, int x, int y, int z) {
        if (world == null) {
            return false;
        }
        return RespawnPointAdapter.isPositionSafe(world, x, y, z);
    }

}
