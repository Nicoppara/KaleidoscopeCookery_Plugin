package net.kaleidoscope.lib.ce;
import net.kaleidoscope.lib.api.craftengine.NetworkItemProjection;
import org.bukkit.plugin.Plugin;
final class NetworkItems {
    static AutoCloseable register(Plugin host,String id,int priority,NetworkItemProjection projection){throw new UnsupportedOperationException("Full gameplay requires CE 26.9 or newer");}
    static boolean renderHasOffset(Object value){return false;}
}
