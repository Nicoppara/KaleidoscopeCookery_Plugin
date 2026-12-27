package net.kaleidoscope.lib.nms.v26_3;

import java.util.*;
import java.util.concurrent.CompletionStage;
import net.kaleidoscope.lib.api.DamageTypeDefinition;
import net.kaleidoscope.lib.api.nativebridge.NativeBridge;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;

public final class NativeBridge263 implements NativeBridge {
    private final DamageRegistry damage = new DamageRegistry();
    private final ClientRegistrySync sync;
    private final JavaPlugin plugin;
    public NativeBridge263(JavaPlugin plugin) {
        this.plugin = plugin;
        sync = new ClientRegistrySync(plugin);
        plugin.getServer().getPluginManager().registerEvents(sync, plugin);
    }
    public String version() { return "26.3"; }
    public java.util.Map<String,Object> registerFluidTypes(String namespace,java.util.function.Supplier<java.util.Map<String,Object>> factory) {
        return FluidRegistry.register(namespace,factory);
    }
    public net.kaleidoscope.lib.api.nativebridge.NativeContentService.VegetationFeature registerVegetationFeature(String namespace,String name,java.util.function.BiFunction<String,Object[],Boolean> placement) {
        return new VegetationRegistry(namespace,name,placement);
    }
    public Set<String> capabilities() { return Set.of("damage_types", "client_registry_sync", "native_resources"); }
    public PreparedMutation prepareResources(String namespace,Map<String,String> definitions){return NativeJsonContent.prepare(plugin,namespace,definitions);}
    public PreparedMutation prepare(List<DamageTypeDefinition> additions) {
        if (additions.isEmpty()) return new PreparedMutation() { public void commit() { } public void rollback() { } };
        return damage.prepare(additions);
    }
    public CompletionStage<Void> pauseClients() { return sync.pauseClients(); }
    public void resumeClients() { sync.resumeClients(); }
    public void close() { sync.close(); HandlerList.unregisterAll(sync); }
}
