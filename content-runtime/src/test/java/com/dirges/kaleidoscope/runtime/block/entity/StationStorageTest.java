package com.dirges.kaleidoscope.runtime.block.entity;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import net.momirealms.craftengine.libraries.nbt.CompoundTag;

class StationStorageTest {
    @Test void readsAndWritesOnlyTheOwningKey() {
        check(StationStorage.workstation("kaleidoscope_tavern"), "kaleidoscope_tavern:workstation");
        check(StationStorage.workstation("kaleidoscope_grilling"), "kaleidoscope_grilling:workstation");
        check(StationStorage.FREEZER, "kaleidoscope_world_liquor:freezer");
    }

    private void check(StationStorage storage, String key) {
        var root = new CompoundTag();
        root.put("other:data", new CompoundTag());
        assertNull(storage.read(root));

        var data = new CompoundTag();
        data.putInt("count", 7);
        storage.write(root, data);
        assertEquals(7, root.getCompound(key).getInt("count"));
        assertEquals(7, storage.read(root).getInt("count"));
        assertTrue(root.containsKey("other:data"));
    }
}
