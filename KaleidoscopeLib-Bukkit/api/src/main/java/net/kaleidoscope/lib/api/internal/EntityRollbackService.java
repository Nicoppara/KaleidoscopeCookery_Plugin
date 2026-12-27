package net.kaleidoscope.lib.api.internal;

import org.bukkit.entity.Entity;

/** Shared recovery for uncommitted item entities. Not a general entity deletion API. */
public interface EntityRollbackService {
    boolean discard(Entity entity);
}
