package net.kaleidoscope.lib.api.nativebridge;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import net.kaleidoscope.lib.api.DamageTypeDefinition;

/** Host-facing SPI. Native capabilities are advertised separately for each exact server adapter. */
public interface NativeBridge extends AutoCloseable {
    String version();
    Set<String> capabilities();
    PreparedMutation prepare(List<DamageTypeDefinition> additions) throws Exception;
    default PreparedMutation prepareResources(String namespace, java.util.Map<String,String> definitions) {
        throw new UnsupportedOperationException("Native resource registration unavailable on " + version());
    }
    default java.util.Map<String,Object> registerFluidTypes(String namespace, java.util.function.Supplier<java.util.Map<String,Object>> factory) {
        throw new UnsupportedOperationException("Native fluids unavailable on " + version());
    }
    default NativeContentService.VegetationFeature registerVegetationFeature(String namespace,String name,java.util.function.BiFunction<String,Object[],Boolean> placement) {
        throw new UnsupportedOperationException("Native vegetation unavailable on " + version());
    }
    default CompletionStage<Void> installDataPack(String moduleId, byte[] zip) {
        return java.util.concurrent.CompletableFuture.failedFuture(new UnsupportedOperationException("Native datapacks unavailable on " + version()));
    }
    /** Must gate login/configuration traffic as well as already connected players. */
    CompletionStage<Void> pauseClients();
    void resumeClients();
    @Override void close();
    interface PreparedMutation {
        void commit() throws Exception;
        void rollback() throws Exception;
    }
}
