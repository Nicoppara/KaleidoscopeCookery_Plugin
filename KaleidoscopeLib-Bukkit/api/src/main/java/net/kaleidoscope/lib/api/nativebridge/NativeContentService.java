package net.kaleidoscope.lib.api.nativebridge;

import java.util.Map;
import java.util.function.Supplier;

/** Version-specific native content, prepared before module gameplay becomes visible. */
public interface NativeContentService {
    /** Register namespace/tags/type/name.json definitions through the selected NMS bridge. No datapack is installed. */
    void registerResources(Map<String,String> definitions);
    /** Factories return native Fluid values; keys are local to the module's declared namespace. */
    Map<String,Object> registerFluidTypes(Supplier<Map<String,Object>> factory);
    VegetationFeature registerVegetationFeature(String name, java.util.function.BiFunction<String,Object[],Boolean> placement);
    interface VegetationFeature extends AutoCloseable {
        Object feature(String profile);
        Object biomeFilter(String biomeTag);
        /** Build the placement with the configured feature type required by this server revision. */
        Object placedFeature(String profile, Object configuredHolder, int rarity, int depth, String heightmap, String biomeTag);
        @Override void close();
    }
}
