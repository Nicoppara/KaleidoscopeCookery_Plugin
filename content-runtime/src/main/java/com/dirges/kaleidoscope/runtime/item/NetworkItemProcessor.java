package com.dirges.kaleidoscope.runtime.item;

import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kaleidoscope.lib.api.craftengine.NetworkItemProjection;
import net.momirealms.craftengine.core.item.*;
import net.momirealms.craftengine.core.item.network.*;
import net.momirealms.craftengine.core.util.Key;

/** Stable gameplay facade for CE's versioned network item pipeline. */
public interface NetworkItemProcessor extends net.momirealms.craftengine.core.item.processor.ItemProcessor {
    default boolean shouldSkip(ItemPacketSource source){return false;}
    boolean applyNetworkItem(NetworkItemBuildContext context,NetworkItemData data);
    default AutoCloseable register(ModulePlugin owner,Key id,int priority){
        return owner.context().craftEngine().networkItems(id.asString(),priority,(context,snapshot)->applyNetworkItem((NetworkItemBuildContext)context,new NetworkItemData(snapshot)));
    }
    final class NetworkItemData {
        private final NetworkItemProjection.Snapshot snapshot;
        NetworkItemData(NetworkItemProjection.Snapshot snapshot){this.snapshot=snapshot;}
        public ItemPacketSource source(){return (ItemPacketSource)snapshot.source();}
        public void saveComponent(Key key){snapshot.saveComponent(key.asString());}
        public void saveComponentPatch(Key key){snapshot.saveComponentPatch(key.asString());}
    }
}
