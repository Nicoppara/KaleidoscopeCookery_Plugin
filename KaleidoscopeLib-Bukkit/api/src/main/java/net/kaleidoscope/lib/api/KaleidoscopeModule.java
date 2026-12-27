package net.kaleidoscope.lib.api;

/** One public no-argument provider per JAR; constructors and declarations must be side-effect free. */
public interface KaleidoscopeModule {
    default void declare(ModuleRegistrar registrar) throws Exception { }
    /** Resources created through context stay gated until the complete load transaction commits. */
    default void onEnable(ModuleContext context) throws Exception { }
    /** Completes native resource preparation before gameplay registration and publication. */
    default java.util.concurrent.CompletionStage<Void> onPrepare() throws Exception {
        return java.util.concurrent.CompletableFuture.completedFuture(null);
    }
    /** Last activation phase, before any candidate events or tasks can run. */
    default void onActivate() throws Exception { }
    /** True when activation appends server-lifetime registries that cannot be safely unregistered. */
    default boolean activationRequiresRestartOnFailure() { return false; }
    /** Refresh settings only, without re-registering listeners or native definitions. */
    default void onReloadConfig() { throw new UnsupportedOperationException("该模块未提供配置重载接口"); }
    /** Shutdown or failed activation only. There is no runtime unload operation. */
    default void onDisable() throws Exception { }
}
