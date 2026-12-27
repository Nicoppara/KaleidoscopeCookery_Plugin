package net.kaleidoscope.lib.ce;

import net.kaleidoscope.lib.api.craftengine.NetworkItemProjection;
import net.momirealms.craftengine.core.item.network.NetworkItemBuildContext;
import net.momirealms.craftengine.core.item.network.NetworkItemData;
import net.momirealms.craftengine.core.util.Key;

// CE omits rollback data for one-way projections such as advancement icons.
record NetworkSnapshot(NetworkItemBuildContext context, NetworkItemData data)
        implements NetworkItemProjection.Snapshot {
    @Override
    public Object source() {
        return context.source();
    }

    @Override
    public void saveComponent(String value) {
        if (data != null) data.saveComponent(Key.of(value));
    }

    @Override
    public void saveComponentPatch(String value) {
        if (data != null) data.saveComponentPatch(Key.of(value));
    }
}
