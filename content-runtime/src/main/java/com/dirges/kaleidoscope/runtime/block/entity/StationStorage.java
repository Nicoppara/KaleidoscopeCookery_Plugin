package com.dirges.kaleidoscope.runtime.block.entity;

import net.momirealms.craftengine.libraries.nbt.CompoundTag;

public final class StationStorage {
    public static final StationStorage FREEZER = new StationStorage(
            "kaleidoscope_world_liquor:freezer");
    private final String key;

    private StationStorage(String key) {
        this.key = key;
    }

    public static StationStorage workstation(String namespace) {
        return new StationStorage(namespace + ":workstation");
    }

    public CompoundTag read(CompoundTag root) {
        return root.getCompound(key);
    }

    public void write(CompoundTag root, CompoundTag data) {
        root.put(key, data);
    }
}
