package net.kaleidoscope.lib.bukkit;

import java.util.*;
import java.util.concurrent.CompletionStage;
import java.util.function.*;
import net.kaleidoscope.lib.api.DamageTypeDefinition;
import net.kaleidoscope.lib.api.nativebridge.*;

/** Reuses the existing 26.2 client synchronization while adding typed gameplay registries. */
final class NativeContentBridge implements NativeBridge {
    private final NativeBridge lifecycle,content;
    NativeContentBridge(NativeBridge lifecycle,NativeBridge content){this.lifecycle=lifecycle;this.content=content;}
    public String version(){return lifecycle.version();}
    public Set<String> capabilities(){var result=new HashSet<>(lifecycle.capabilities());result.addAll(content.capabilities());return Set.copyOf(result);}
    public PreparedMutation prepare(List<DamageTypeDefinition> additions)throws Exception{return lifecycle.prepare(additions);}
    public PreparedMutation prepareResources(String namespace,Map<String,String> definitions){return content.prepareResources(namespace,definitions);}
    public CompletionStage<Void> pauseClients(){return lifecycle.pauseClients();}
    public void resumeClients(){lifecycle.resumeClients();}
    public Map<String,Object> registerFluidTypes(String namespace,Supplier<Map<String,Object>> factory){return content.registerFluidTypes(namespace,factory);}
    public NativeContentService.VegetationFeature registerVegetationFeature(String namespace,String name,BiFunction<String,Object[],Boolean> placement){return content.registerVegetationFeature(namespace,name,placement);}
    public CompletionStage<Void> installDataPack(String module,byte[] zip){return content.installDataPack(module,zip);}
    public void close(){try{content.close();}finally{lifecycle.close();}}
}
