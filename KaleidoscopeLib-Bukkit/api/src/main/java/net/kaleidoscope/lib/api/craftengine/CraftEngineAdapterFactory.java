package net.kaleidoscope.lib.api.craftengine;

import org.bukkit.plugin.Plugin;

/** Internal adapter SPI. Each release adapter is compiled separately against its actual CE API. */
public interface CraftEngineAdapterFactory {
    CraftEngineBridge create(Plugin host, Plugin craftEngine);
}
