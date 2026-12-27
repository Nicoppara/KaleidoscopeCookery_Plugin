package net.kaleidoscope.lib.core;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.logging.Logger;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.nativebridge.NativeBridge;

public interface ModuleHost {
    String minecraftVersion();
    Logger logger();
    NativeBridge nativeBridge();
    default java.util.Set<String> craftEngineCapabilities() { return java.util.Set.of(); }
    default ClassLoader moduleParent() { return net.kaleidoscope.lib.api.KaleidoscopeModule.class.getClassLoader(); }
    CompletionStage<Void> global(Runnable action);
    ManagedContext context(ModuleDescriptor descriptor, Path directory, Map<String, ManagedContext> candidates);
    interface ManagedContext extends AutoCloseable {
        ModuleContext api();
        default void resources(ClassLoader loader) { }
        void activate();
        default void beginActivation() { }
        default void endActivation() { }
        /** Called only after publication is committed. Failures here do not roll back native state. */
        default void startTasks() { }
        default void deactivate() { }
        @Override void close();
    }
}
