package net.kaleidoscope.lib.bukkit;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.*;
import net.kaleidoscope.lib.api.craftengine.CraftEngineBridge;
import net.kaleidoscope.lib.api.nativebridge.NativeBridge;
import net.kaleidoscope.lib.bukkit.craftengine.CraftEngineBridges;
import net.kaleidoscope.lib.core.*;
import org.bstats.bukkit.Metrics;
import org.bukkit.command.*;
import org.bukkit.plugin.java.JavaPlugin;

public final class KaleidoscopeLibPlugin extends JavaPlugin implements ModuleHost, TabExecutor {
    private final ContentRuntime contentRuntime = new ContentRuntime();
    private final NativeAdapters adapters = new NativeAdapters();
    private final CraftEngineBridges ceAdapters = new CraftEngineBridges();
    private final PlayerPacketAdapters playerAdapters = new PlayerPacketAdapters();
    private final GameplayNativeAdapters gameplayAdapters = new GameplayNativeAdapters();
    private SharedPlayerSessions playerSessions;
    private net.kaleidoscope.lib.bukkit.inventory.SharedEntityRollback entityRollback;
    private final Map<String, BukkitModuleContext> contexts = new ConcurrentHashMap<>();
    private NativeBridge nativeBridge;
    private NativeBridge gameplayRegistries;
    private CraftEngineBridge craftEngine;
    private static final int BSTATS_SERVICE_ID = 32444;
    private Metrics metrics;
    private ModuleManager modules;
    private SharedProtectionService protection;
    private SharedRecipeMenus recipeMenus;
    private final SharedCustomEffects customEffects = new SharedCustomEffects();
    private SharedAdvancements advancements;
    private Thread bootstrapThread;
    private SharedProtectionService.RegionRules regionRules;
    @Override public void onLoad() {
        if (getServer().getPluginManager().getPlugin("WorldGuard") == null) return;
        try {
            regionRules = new WorldGuardRules();
        } catch (RuntimeException | LinkageError error) {
            getLogger().log(Level.SEVERE, "Cannot register WorldGuard pickup, seat and food flags", error);
            // A conflict registering a furniture flag must not suppress normal consumption.
            regionRules = (player, action, location) -> action == net.kaleidoscope.lib.api.protection.ProtectionService.Action.CONSUME ? null : false;
        }
    }
    @Override public void onEnable() {
        saveDefaultConfig();
        getLifecycleManager().registerEventHandler(io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents.COMMANDS,
                event -> new EffectCommands(this,customEffects).register(event.registrar()));
        craftEngine = ceAdapters.load(this);
        getServer().getServicesManager().register(CraftEngineBridge.class,craftEngine,this,org.bukkit.plugin.ServicePriority.Normal);
        var gameplayBridge=gameplayAdapters.load(this);
        if(gameplayBridge!=null)getServer().getServicesManager().register(net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge.class,gameplayBridge,this,org.bukkit.plugin.ServicePriority.Normal);
        gameplayRegistries = gameplayBridge != null && !gameplayBridge.usesFeaturePlacer() ? gameplayBridge.registries(this) : null;
        nativeBridge = gameplayRegistries == null ? adapters.load(this) : minecraftVersion().equals("26.2") ? new NativeContentBridge(adapters.load(this),gameplayRegistries) : gameplayRegistries;
        playerSessions = new SharedPlayerSessions(this,playerAdapters.load(this),isFolia());
        playerSessions.start();
        entityRollback=new net.kaleidoscope.lib.bukkit.inventory.SharedEntityRollback(this);
        getServer().getServicesManager().register(net.kaleidoscope.lib.api.internal.EntityRollbackService.class,entityRollback,this,org.bukkit.plugin.ServicePriority.Normal);
        protection = new SharedProtectionService(this, regionRules);
        if (regionRules != null) getServer().getPluginManager().registerEvents(new FoodProtection(protection, craftEngine), this);
        getServer().getServicesManager().register(net.kaleidoscope.lib.api.protection.ProtectionService.class,protection,this,org.bukkit.plugin.ServicePriority.Normal);
        advancements = new SharedAdvancements(this);
        recipeMenus = new SharedRecipeMenus(this);
        getServer().getServicesManager().register(net.kaleidoscope.lib.api.effect.CustomEffectService.class, customEffects, this, org.bukkit.plugin.ServicePriority.Normal);
        getServer().getPluginManager().registerEvents(recipeMenus, this);
        try { modules = new ModuleManager(getDataFolder().toPath().resolve("modules"), this); }
        catch (java.io.IOException e) { throw new IllegalStateException("Cannot create modules directory", e); }
        Objects.requireNonNull(getCommand("kaleidoscope")).setExecutor(this);
        Objects.requireNonNull(getCommand("kaleidoscope")).setTabCompleter(this);
        getLogger().info("Native: " + nativeBridge.version() + " " + nativeBridge.capabilities() + "; CraftEngine: " + craftEngine.version());
        if (getConfig().getBoolean("load-modules-on-start", true)) {
            bootstrapThread=Thread.currentThread();
            try { report(modules.loadStartup(), null); } finally { bootstrapThread=null; }
        }
        try {
            metrics = new Metrics(this, BSTATS_SERVICE_ID);
        } catch (RuntimeException | LinkageError error) {
            getLogger().log(Level.WARNING, "Cannot start bStats", error);
        }
    }
    @Override public void onDisable() {
        if (metrics != null) {
            closeResource("bStats", metrics::shutdown);
            metrics = null;
        }
        if (getServer().isStopping()) {
            net.kaleidoscope.lib.api.runtime.SharedInstrumentation.beginServerShutdown();
            getLogger().info("Server stopping: unregistering native hooks without class retransformation.");
        }
        closeResource("modules", modules);
        closeResource("entity rollback", entityRollback);
        closeResource("player sessions", playerSessions);
        closeResource("recipe menus", recipeMenus);
        closeResource("advancements", advancements);
        // Services must disappear before closing the class loaders that supplied them.
        getServer().getServicesManager().unregisterAll(this);
        closeResource("gameplay registries", gameplayRegistries);
        closeResource("native adapters", adapters);
        closeResource("player adapters", playerAdapters);
        closeResource("gameplay adapters", gameplayAdapters);
        closeResource("content runtime", contentRuntime);
        closeResource("CraftEngine adapters", ceAdapters);
        contexts.clear();
    }
    private void closeResource(String name, AutoCloseable resource) {
        if (resource == null) return;
        try { resource.close(); }
        catch (Exception | LinkageError failure) { getLogger().log(Level.SEVERE, "Cannot close " + name, failure); }
    }
    net.kaleidoscope.lib.bukkit.inventory.SharedEntityRollback entityRollback(){return entityRollback;}
    SharedPlayerSessions playerSessions(){return playerSessions;}
    private static boolean isFolia(){
        return net.kaleidoscope.lib.api.runtime.ServerPlatform.folia();
    }
    @Override public String minecraftVersion() { return getServer().getMinecraftVersion(); }
    @Override public Logger logger() { return getLogger(); }
    @Override public NativeBridge nativeBridge() { return nativeBridge; }
    public CraftEngineBridge craftEngine() { return craftEngine; }
    @Override public ClassLoader moduleParent() { return contentRuntime.parent(this); }
    net.kaleidoscope.lib.api.protection.ProtectionService protection() { return protection; }
    SharedRecipeMenus recipeMenus() { return recipeMenus; }
    SharedCustomEffects customEffects() { return customEffects; }
    SharedAdvancements advancements() { return advancements; }
    @Override public Set<String> craftEngineCapabilities() {
        return craftEngine.capabilities().stream().map(Enum::name).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }
    Map<String, BukkitModuleContext> contexts() { return contexts; }
    @Override public CompletionStage<Void> global(Runnable action) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        if (!isEnabled()) return CompletableFuture.failedFuture(new IllegalStateException("KaleidoscopeLib is disabled"));
        if(bootstrapThread==Thread.currentThread()) {
            try{action.run();future.complete(null);}catch(Throwable failure){future.completeExceptionally(failure);}
            return future;
        }
        try { getServer().getGlobalRegionScheduler().execute(this, () -> {
            try { action.run(); future.complete(null); } catch (Throwable error) { future.completeExceptionally(error); }
        }); } catch (RuntimeException e) { future.completeExceptionally(e); }
        return future;
    }
    @Override public ManagedContext context(ModuleDescriptor descriptor, Path path, Map<String, ManagedContext> candidates) {
        return new BukkitModuleContext(this, descriptor, path, candidates);
    }
    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("ksrecipes")) {
            if (!(sender instanceof org.bukkit.entity.Player player)) sender.sendMessage("请在游戏内打开配方菜单。");
            else if (args.length == 0) recipeMenus.home(player, false);
            else if (args.length == 1 && args[0].equalsIgnoreCase("edit")) recipeMenus.home(player, true);
            else sender.sendMessage("/ksrecipes [edit]");
            return true;
        }
        if (!sender.hasPermission("kaleidoscope.admin")) { sender.sendMessage("你没有管理森罗模块的权限。"); return true; }
        if (args.length == 1 && args[0].equalsIgnoreCase("modules")) {
            if (modules.modules().isEmpty()) sender.sendMessage("当前没有已加载模块。");
            modules.modules().forEach(m -> sender.sendMessage(m.id() + " " + m.version() + " [" + m.jar() + "]"));
        } else if (args.length == 1 && args[0].equalsIgnoreCase("status")) {
            sender.sendMessage("模块=" + modules.modules().size() + "，加载中=" + modules.busy() + "，Minecraft=" + minecraftVersion());
            sender.sendMessage("NMS=" + nativeBridge.version() + " " + nativeBridge.capabilities());
            sender.sendMessage("CraftEngine=" + craftEngine.version() + " " + craftEngine.capabilities());
        } else if ((args.length == 1 || args.length == 2) && args[0].equalsIgnoreCase("reload")) {
            String target = args.length == 1 ? "all" : args[1];
            global(() -> {
                if (target.equalsIgnoreCase("all")) reloadConfig();
                var report = modules.reloadConfig(target);
                if (!report.updated().isEmpty()) reply(sender, "已重载模块配置 " + String.join(", ", report.updated()));
                for (String failure : report.failed()) reply(sender, "配置重载失败 " + failure + "，请检查控制台");
            }).exceptionally(error -> {
                reply(sender, "配置重载失败 " + (error.getCause() == null ? error : error.getCause()).getMessage());
                return null;
            });
        } else if (args.length == 2 && args[0].equalsIgnoreCase("load")) {
            sender.sendMessage("正在校验并加载模块 " + args[1]); report(modules.loadJar(args[1]), sender);
        } else sender.sendMessage("/kaleidoscope modules | status | reload [模块ID|all] | load <文件.jar>（不支持热卸载或替换）");
        return true;
    }
    private void report(CompletableFuture<ModuleManager.LoadReport> operation, CommandSender sender) {
        operation.whenComplete((result, error) -> {
            if (error != null) { getLogger().log(Level.SEVERE, "Module loading failed", error); reply(sender, "模块加载失败：" + error.getMessage()); }
            else {
                String message = "已加载模块：" + (result.loaded().isEmpty() ? "无新增" : String.join(", ", result.loaded()));
                getLogger().info(message); reply(sender, message);
                if (!result.restartRequired().isEmpty()) reply(sender, "这些变更需重启；当前模块继续运行：" + result.restartRequired());
                for (var player : getServer().getOnlinePlayers()) player.getScheduler().run(this, ignored -> player.updateCommands(), null);
            }
        });
    }
    private void reply(CommandSender sender, String message) {
        if (sender == null) return;
        if (sender instanceof org.bukkit.entity.Player player) {
            if (isEnabled()) player.getScheduler().run(this, ignored -> player.sendMessage(message), null);
        } else if (isEnabled()) global(() -> sender.sendMessage(message));
    }
    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("ksrecipes")) {
            return args.length == 1 && "edit".startsWith(args[0].toLowerCase(Locale.ROOT))
                    && sender instanceof org.bukkit.entity.Player player && recipeMenus.canEdit(player)
                    ? List.of("edit") : List.of();
        }
        if (!sender.hasPermission("kaleidoscope.admin")) return List.of();
        if (args.length == 2 && args[0].equalsIgnoreCase("reload")) {
            var options = new ArrayList<String>();
            options.add("all");
            modules.modules().forEach(m -> options.add(m.id()));
            return options.stream().filter(id -> id.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 1) return List.of("modules", "status", "load", "reload").stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        return List.of();
    }
}
