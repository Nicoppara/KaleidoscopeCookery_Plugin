package com.dirges.kaleidoscope.runtime.plugin;

import com.dirges.kaleidoscope.runtime.item.PortableItemData;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import net.kaleidoscope.lib.api.KaleidoscopeModule;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.cookery.CookeryService;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.regex.Pattern;

/** Shared lifecycle for kitchen extensions with native registries and a CE pack. */
public abstract class ContentModule<T extends AddonPlugin> implements KaleidoscopeModule {
    private static final Pattern SUPPORTED_CE = Pattern.compile("26\\.(9|10|11|12)(?:\\.\\d+)*(?:[-+].*)?");
    private final String name;
    private ModuleContext context;
    private T gameplay;

    protected ContentModule(String name) {
        this.name = name;
    }

    protected abstract T create(ModuleContext context);
    protected void beforeRegistration(ModuleContext context, T gameplay) {}
    protected void preparePack(Path root) throws IOException {}

    @Override public final void onEnable(ModuleContext context) {
        this.context = context;
        context.service(CookeryService.class).orElseThrow(() -> new IllegalStateException("Kitchen module is required"));
        if (!SUPPORTED_CE.matcher(context.craftEngine().version()).matches()) {
            throw new IllegalStateException(name + " gameplay requires CraftEngine 26.9–26.12");
        }
        NativeGameplay.bridge();
        String standalone = "Kaleidoscope" + name + "Plugin";
        if (context.owner().getServer().getPluginManager().getPlugin(standalone) != null) {
            throw new IllegalStateException("Remove the standalone " + standalone + " JAR before loading this module");
        }
        gameplay = create(context);
        ManualContentPack.require(gameplay.contentRoot());
    }

    @Override public final CompletionStage<Void> onPrepare() {
        beforeRegistration(context, gameplay);
        NativeDefinitions.register(context);
        return CompletableFuture.completedFuture(null);
    }

    @Override public final void onActivate() {
        gameplay.onLoad();
        gameplay.onEnable();
        NativeDefinitions.advancements(context);
        Path root = gameplay.contentRoot();
        try {
            PortableItemData.prepare(root, gameplay.namespace());
            preparePack(root);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot prepare " + name + " pack at " + root, failure);
        }
        ContentReload.request(context);
    }

    @Override public final boolean activationRequiresRestartOnFailure() { return true; }

    @Override public final void onReloadConfig() { gameplay.reloadSettings(); }

    @Override public final void onDisable() {
        if (gameplay != null) gameplay.onDisable();
    }
}
