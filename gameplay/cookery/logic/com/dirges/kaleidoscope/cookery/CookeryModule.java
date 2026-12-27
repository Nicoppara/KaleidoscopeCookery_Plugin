package com.dirges.kaleidoscope.cookery;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import net.kaleidoscope.lib.api.*;
import net.kaleidoscope.lib.api.cookery.CookeryService;

/** Kitchen gameplay and shared kitchen content service, loaded by the single Lib host. */
public final class CookeryModule implements KaleidoscopeModule {
    private CookeryCatalog catalog;
    private com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin gameplay;
    private ModuleContext context;
    @Override public void onEnable(ModuleContext context) {
        this.context = context;
        context.registerPermission("kaleidoscopecookery.recipe.browse", org.bukkit.permissions.PermissionDefault.OP);
        context.registerPermission("kaleidoscopecookery.recipe.edit", org.bukkit.permissions.PermissionDefault.OP);
        context.registerPermission("kaleidoscopecookery.antigrief.bypass", org.bukkit.permissions.PermissionDefault.FALSE);
        var ce = context.craftEngine();
        if (!ce.version().matches("26\\.(9|10|11|12)(?:\\.\\d+)*(?:[-+].*)?"))
            throw new IllegalArgumentException("Kitchen gameplay requires CraftEngine 26.9–26.12; basic Lib supports older releases separately");
        if (context.owner().getServer().getPluginManager().getPlugin("KaleidoscopeCookeryPlugin") != null)
            throw new IllegalStateException("Remove the standalone KaleidoscopeCookeryPlugin JAR before loading the kitchen module");
        gameplay = new com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin(context);
        catalog = new CookeryCatalog(context.craftEngine(), context::active);
        context.publishService(CookeryService.class, catalog);
        AtomicBoolean reported = new AtomicBoolean();
        Runnable refresh = () -> {
            try { catalog.refresh(); reported.set(false); }
            catch (RuntimeException error) {
                catalog.invalidate();
                if (reported.compareAndSet(false, true)) context.logger().log(Level.WARNING, "Cannot refresh kitchen content", error);
            }
        };
        context.craftEngine().onReload(() -> { catalog.invalidate(); context.scheduler().global(refresh); });
        // Also observes initial CE readiness; the reload event may precede final content publication.
        context.scheduler().globalRepeating(1, 20, refresh);
        context.registerCommand("ksc", List.of(), null, (sender, command, label, args) -> {
            if (args.length == 1 && args[0].equalsIgnoreCase("recipes")) {
                if (sender instanceof org.bukkit.entity.Player player) context.recipeMenus().open(player, "cookery:recipes", false);
                else sender.sendMessage("请在游戏内打开配方菜单。");
                return true;
            }
            if (args.length != 1 || !args[0].equalsIgnoreCase("status")) {
                sender.sendMessage("/ksc recipes | status");
                return true;
            }
            if (!sender.hasPermission("kaleidoscope.admin")) {
                sender.sendMessage("你没有查看厨房状态的权限。");
                return true;
            }
            var content = catalog.content();
            sender.sendMessage("厨房基础服务：就绪=" + content.ready() + "，物品=" + content.itemIds().size()
                    + "，CE=" + content.craftEngineVersion() + "。厨房玩法模块。");
            return true;
        }, (sender, command, label, args) -> args.length == 1
                ? List.of("recipes", "status").stream().filter(s -> s.startsWith(args[0].toLowerCase(java.util.Locale.ROOT)))
                    .filter(s -> !s.equals("status") || sender.hasPermission("kaleidoscope.admin")).toList() : List.of());
    }
    @Override public java.util.concurrent.CompletionStage<Void> onPrepare() {
        com.dirges.kaleidoscope.runtime.plugin.NativeDefinitions.register(context);
        return java.util.concurrent.CompletableFuture.completedFuture(null);
    }

    @Override public void onActivate() {
        gameplay.onEnable();
        com.dirges.kaleidoscope.runtime.plugin.ContentReload.request(context);
    }
    @Override public boolean activationRequiresRestartOnFailure() { return true; }
    @Override public void onReloadConfig() { gameplay.reloadSettings(); }

    @Override public void onDisable() {
        try { if (gameplay != null) gameplay.onDisable(); }
        finally { if (catalog != null) catalog.invalidate(); }
    }
}
