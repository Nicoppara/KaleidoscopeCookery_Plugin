package com.dirges.kaleidoscope.runtime.util;
import java.util.Optional;
import net.momirealms.craftengine.core.item.Item;
import net.kaleidoscope.lib.api.craftengine.CraftEngineBridge;
import org.bukkit.Bukkit;
public final class ClientItemModels {
    private ClientItemModels() { }
    public static Optional<String> resolve(Item source){
        var bridge=Bukkit.getServicesManager().load(CraftEngineBridge.class);
        if(bridge==null)throw new IllegalStateException("CraftEngine model bridge unavailable");return bridge.clientItemModel(source);
    }
}
