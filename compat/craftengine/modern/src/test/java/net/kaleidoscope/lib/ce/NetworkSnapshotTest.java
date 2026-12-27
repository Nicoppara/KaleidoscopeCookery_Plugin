package net.kaleidoscope.lib.ce;

import org.junit.jupiter.api.Test;

class NetworkSnapshotTest {
    @Test
    void advancementIconNeedsNoRollbackData() {
        var snapshot = new NetworkSnapshot(null, null);
        snapshot.saveComponent("minecraft:lore");
        snapshot.saveComponentPatch("minecraft:custom_data");
    }
}
