package com.dirges.kaleidoscope.tavern.interior;

/** Pending links follow their CE definition across reloads and plugin shutdown. */
public interface FurnitureConnection {
    void clearPending(boolean refresh);
    boolean currentDefinition();

    default boolean discardOnReload() {
        clearPending(true);
        return !currentDefinition();
    }
}
