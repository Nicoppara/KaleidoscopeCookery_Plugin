package net.kaleidoscope.lib.gameplayadapter;

import java.util.*;
import java.util.concurrent.*;
import net.kaleidoscope.lib.api.DamageTypeDefinition;
import net.kaleidoscope.lib.api.nativebridge.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.world.damagesource.*;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

final class LegacyRegistryBridge implements NativeBridge {
    private final Plugin plugin;
    private final LegacyRegistrySync sync;
    LegacyRegistryBridge(Plugin plugin){this.plugin=plugin;sync=new LegacyRegistrySync(plugin);}
    public String version(){return "v1_21_R4";}
    public Set<String> capabilities(){return Set.of("damage_types","client_registry_sync","native_resources");}
    public PreparedMutation prepare(List<DamageTypeDefinition> definitions){
        if(definitions.isEmpty())return new PreparedMutation(){public void commit(){}public void rollback(){}};
        var registry=(MappedRegistry<DamageType>)org.bukkit.craftbukkit.v1_21_R4.CraftRegistry.getMinecraftRegistry(Registries.DAMAGE_TYPE);
        var snapshot=new NativeRegistries.Snapshot<>(registry);
        for(var definition:definitions)snapshot.add(net.minecraft.resources.ResourceLocation.parse(definition.key()),new DamageType(definition.messageId(),DamageScaling.valueOf(definition.scaling().name()),definition.exhaustion()),null);
        return new PreparedMutation(){public void commit(){snapshot.commit();}public void rollback(){snapshot.rollback();}};
    }
    public Map<String,Object> registerFluidTypes(String namespace,java.util.function.Supplier<Map<String,Object>> factory){return NativeRegistries.fluids(namespace,factory);}
    public NativeContentService.VegetationFeature registerVegetationFeature(String namespace,String name,java.util.function.BiFunction<String,Object[],Boolean> callback){return new LegacyVegetation(namespace,name,callback);}
    public CompletionStage<Void> pauseClients(){return sync.pause();}
    public void resumeClients(){sync.resume();}
    public void close(){sync.close();}
    public PreparedMutation prepareResources(String namespace,Map<String,String> definitions){return NativeJsonContent.prepare(plugin,namespace,definitions);}
}
