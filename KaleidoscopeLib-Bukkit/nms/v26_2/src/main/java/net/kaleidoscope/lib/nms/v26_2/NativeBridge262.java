package net.kaleidoscope.lib.nms.v26_2;

import java.util.*;
import java.util.concurrent.CompletionStage;
import net.kaleidoscope.lib.api.DamageTypeDefinition;
import net.kaleidoscope.lib.api.nativebridge.NativeBridge;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;

public final class NativeBridge262 implements NativeBridge {
    private final DamageRegistry damage = new DamageRegistry();
    private final ClientRegistrySync sync;
    public NativeBridge262(JavaPlugin plugin) {
        sync = new ClientRegistrySync(plugin);
        plugin.getServer().getPluginManager().registerEvents(sync, plugin);
    }
    public String version() { return "26.2"; }
    public Set<String> capabilities() { return Set.of("damage_types", "client_registry_sync"); }
    public PreparedMutation prepare(List<DamageTypeDefinition> additions) {
        if (additions.isEmpty()) return new PreparedMutation() { public void commit() { } public void rollback() { } };
        return damage.prepare(additions);
    }
    public CompletionStage<Void> pauseClients() { return sync.pauseClients(); }
    public void resumeClients() { sync.resumeClients(); }
    public void close() { sync.close(); HandlerList.unregisterAll(sync); }
}
