package net.kaleidoscope.lib.api.entity;

import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;

/** Module-owned lifecycle operations. Callbacks never run on a network thread. */
public interface EntityService {
    /** Observes completed respawns on the player's owning thread; does not cause respawning. */
    AutoCloseable onRespawn(Consumer<Player> callback);
    /** Call on the player's owning thread. Multiple leases compose; the final close unlocks it. */
    AutoCloseable blockSpectatorTeleport(Player player);
    /** Teleports on the owning thread; false if cancelled, retired, or the module closes. Exceptions propagate. */
    CompletionStage<Boolean> teleport(Entity entity, Location destination, TeleportCause cause);
    default CompletionStage<Boolean> teleport(Entity entity, Location destination) {
        return teleport(entity, destination, TeleportCause.PLUGIN);
    }
    /** Runs after successful teleport on the entity's destination thread. */
    CompletionStage<Boolean> teleportThen(Entity entity, Location destination, Runnable arrived);
    /** Captures source velocity and restores it on the destination owner before the callback. */
    default CompletionStage<Boolean> teleportThenPreservingVelocity(Entity entity,Location destination,Runnable arrived){throw new UnsupportedOperationException("Velocity-preserving teleport unavailable");}
}
