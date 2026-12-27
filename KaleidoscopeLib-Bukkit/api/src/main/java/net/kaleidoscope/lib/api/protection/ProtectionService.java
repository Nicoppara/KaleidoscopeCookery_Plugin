package net.kaleidoscope.lib.api.protection;

import org.bukkit.Location;
import org.bukkit.entity.Player;

/** Call on the target location's owning region. Each block in an area operation needs its own check. */
public interface ProtectionService {
    enum Action { PLACE, BREAK, INTERACT, OPEN_CONTAINER, INTERACT_ENTITY, DAMAGE_ENTITY, SIT, EAT_DISH, CONSUME,
        PICKUP, PICKUP_BLOCK,
        // Additional veto after ordinary access (container, tool or break) has been verified.
        PICKUP_CHECK, USE_AND_PLACE,
        // These actions always require build access, including when a special use flag grants access.
        EXPLOSION, IGNITE, FREEZE, CHARGE_BREAK;

        public boolean changesTerrain() {
            return this == EXPLOSION || this == IGNITE || this == FREEZE || this == CHARGE_BREAK;
        }

        public static Action forHand(boolean empty) {
            return empty ? PICKUP : INTERACT;
        }
    }
    boolean allowed(Player player, Action action, Location location);
    default boolean automationAllowed(Location location) { return false; }
    default boolean automationAllowed(Action action, Location location) { return false; }
    default boolean allowed(Player player, Action action, org.bukkit.entity.Entity entity) { return false; }
}
