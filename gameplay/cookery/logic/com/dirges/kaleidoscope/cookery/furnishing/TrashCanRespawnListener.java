package com.dirges.kaleidoscope.cookery.furnishing;

import com.dirges.kaleidoscope.cookery.stations.TrashCanController;
import com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin;

/** Kitchen supplies only the cleanup action; Lib owns Paper/Folia respawn observation. */
public final class TrashCanRespawnListener {
    private TrashCanRespawnListener() { }
    public static void register(KaleidoscopeCookeryPlugin plugin) {
        plugin.context().entities().onRespawn(TrashCanController::handleRespawn);
    }
}
