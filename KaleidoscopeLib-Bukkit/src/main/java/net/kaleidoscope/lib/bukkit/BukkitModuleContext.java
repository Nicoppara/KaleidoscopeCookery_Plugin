package net.kaleidoscope.lib.bukkit;

import java.nio.file.*;
import java.util.*;
import java.util.logging.*;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.craftengine.CraftEngineBridge;
import net.kaleidoscope.lib.api.scheduler.ModuleScheduler;
import net.kaleidoscope.lib.core.*;
import org.bukkit.command.*;
import org.bukkit.event.*;
import org.bukkit.plugin.RegisteredListener;

final class BukkitModuleContext implements ModuleContext, ModuleHost.ManagedContext {
    private final KaleidoscopeLibPlugin host;
    private final ModuleDescriptor descriptor;
    private final Path directory;
    private Map<String, ModuleHost.ManagedContext> candidates;
    private final List<AutoCloseable> resources = new ArrayList<>();
    private final Map<Class<?>, Object> services = new java.util.concurrent.ConcurrentHashMap<>();
    private final BukkitModuleScheduler scheduler;
    private final Logger logger;
    private final ModuleMessages messages;
    private ModuleGui gui;
    private ModuleEntities entities;
    private net.kaleidoscope.lib.bukkit.inventory.ModuleInventories inventories;
    private ModuleClientViews clientViews;
    private volatile boolean active, closed;
    private volatile Thread activationThread;
    BukkitModuleContext(KaleidoscopeLibPlugin host, ModuleDescriptor descriptor, Path directory, Map<String, ModuleHost.ManagedContext> candidates) {
        this.host = host; this.descriptor = descriptor; this.directory = directory; this.candidates = candidates;
        logger = Logger.getLogger("KaleidoscopeLib.Module." + descriptor.id());
        try { Files.createDirectories(directory); } catch (java.io.IOException e) { throw new IllegalStateException("Cannot create module data directory", e); }
        scheduler = new BukkitModuleScheduler(host, this::active); resources.add(scheduler);
        messages = new ModuleMessages(directory, scheduler, this::active);
    }
    @Override public ModuleContext api() { return this; }
    @Override public synchronized net.kaleidoscope.lib.api.inventory.InventoryService inventories() {
        check();if(inventories==null)inventories=own(new net.kaleidoscope.lib.bukkit.inventory.ModuleInventories(this,host.entityRollback()));return inventories;
    }
    @Override public synchronized net.kaleidoscope.lib.api.client.ClientViewService clientViews() {
        check();if(clientViews==null)clientViews=own(new ModuleClientViews(this,host.playerSessions()));return clientViews;
    }
    @Override public synchronized net.kaleidoscope.lib.api.entity.EntityService entities() {
        check();if(entities==null)entities=own(new ModuleEntities(this,host.playerSessions()));return entities;
    }
    @Override public net.kaleidoscope.lib.api.nativebridge.NativeContentService nativeContent() {
        return new net.kaleidoscope.lib.api.nativebridge.NativeContentService() {
          public void registerResources(Map<String,String> definitions) {
            check();if(active())throw new IllegalStateException("Native resources can only be registered during preparation");
            var mutation=host.nativeBridge().prepareResources(descriptor.nativeNamespace(),Map.copyOf(definitions));
            try { mutation.commit(); }
            catch(Exception failure){try{mutation.rollback();}catch(Exception rollback){failure.addSuppressed(rollback);}throw new IllegalStateException("Cannot register module native resources: "+id(),failure);}
            own(mutation::rollback);
          }
          public Map<String,Object> registerFluidTypes(java.util.function.Supplier<Map<String,Object>> factory) {
            check();
            if(active())throw new IllegalStateException("Native content can only be registered during preparation");
            return host.nativeBridge().registerFluidTypes(descriptor.nativeNamespace(),factory);
          }
          public VegetationFeature registerVegetationFeature(String name,java.util.function.BiFunction<String,Object[],Boolean> placement) {
            check();
            if(active())throw new IllegalStateException("Native content can only be registered during preparation");
            return own(host.nativeBridge().registerVegetationFeature(descriptor.nativeNamespace(),name,
                    (profile,args)->active()&&Boolean.TRUE.equals(placement.apply(profile,args))));
          }
        };
    }
    @Override public net.kaleidoscope.lib.api.datapack.DataPackService dataPacks() {
        return resource -> {
            check();
            if (active()) throw new IllegalStateException("Datapacks may only be installed during module preparation");
            try (var input = resource(resource)) {
                if (input == null) throw new IllegalArgumentException("Missing bundled datapack: " + resource);
                return host.nativeBridge().installDataPack(id(), input.readAllBytes());
            } catch (java.io.IOException failure) { return java.util.concurrent.CompletableFuture.failedFuture(failure); }
        };
    }
    @Override public String id() { return descriptor.id(); }
    @Override public String moduleVersion() { return descriptor.version(); }
    @Override public Path dataDirectory() { return directory; }
    @Override public Logger logger() { return logger; }
    @Override public boolean active() { return active && !closed; }
    @Override public boolean initializing() { return !closed && activationThread == Thread.currentThread(); }
    @Override public void beginActivation() { check(); activationThread=Thread.currentThread(); }
    @Override public void endActivation() { activationThread=null; }
    @Override public ModuleScheduler scheduler() { return scheduler; }
    @Override public net.kaleidoscope.lib.api.advancement.AdvancementService advancements() { return host.advancements().bind(this); }
    @Override public synchronized void registerPermission(String name, org.bukkit.permissions.PermissionDefault defaultValue) {
        check(); Objects.requireNonNull(defaultValue);
        if (name == null || !name.matches("[a-z0-9_.*-]+")) throw new IllegalArgumentException("Invalid permission: " + name);
        var manager = host.getServer().getPluginManager();
        var old = manager.getPermission(name);
        if (old != null) {
            if (old.getDefault() != defaultValue) throw new IllegalArgumentException("Permission already registered with a different default: " + name);
            return;
        }
        var permission = new org.bukkit.permissions.Permission(name, defaultValue);
        manager.addPermission(permission);
        own(() -> { if (manager.getPermission(name) == permission) manager.removePermission(permission); });
    }
    @Override public org.bukkit.plugin.Plugin owner() { return host; }
    @Override public net.kaleidoscope.lib.api.message.MessageService messages() { return messages; }
    @Override public synchronized net.kaleidoscope.lib.api.gui.GuiService gui() {
        check(); if (gui == null) gui = own(new ModuleGui(id(), directory, host, this::active)); return gui;
    }
    @Override public java.io.InputStream resource(String name) {
        if (name == null || name.startsWith("/") || name.contains("..")) throw new IllegalArgumentException("Invalid resource name");
        return resourceLoader == null ? null : resourceLoader.getResourceAsStream(name);
    }
    private ClassLoader resourceLoader;
    @Override public void resources(ClassLoader loader) {
        resourceLoader = loader;
        try (var input = resource("messages.yml")) {
            if (input == null) return;
            var defaults = new org.bukkit.configuration.file.YamlConfiguration();
            defaults.load(new java.io.InputStreamReader(input, java.nio.charset.StandardCharsets.UTF_8));
            Map<String, Object> leaves = new LinkedHashMap<>();
            for (String key : defaults.getKeys(true)) if (!defaults.isConfigurationSection(key)) leaves.put(key, defaults.get(key));
            messages.defaults(leaves);
        } catch (java.io.IOException | org.bukkit.configuration.InvalidConfigurationException e) {
            throw new IllegalArgumentException("Invalid module messages.yml: " + id(), e);
        }
    }
    private final net.kaleidoscope.lib.api.protection.ProtectionService protection =
        new net.kaleidoscope.lib.api.protection.ProtectionService(){
            @Override public boolean automationAllowed(org.bukkit.Location location) {
                return active() && host.protection().automationAllowed(location);
            }
            @Override public boolean automationAllowed(Action action, org.bukkit.Location location) {
                return active() && host.protection().automationAllowed(action, location);
            }
            public boolean allowed(org.bukkit.entity.Player player,Action action,org.bukkit.Location location){return active()&&host.protection().allowed(player,action,location);}
            public boolean allowed(org.bukkit.entity.Player player,Action action,org.bukkit.entity.Entity entity){return active()&&host.protection().allowed(player,action,entity);}
        };

    @Override public net.kaleidoscope.lib.api.protection.ProtectionService protection() { return protection; }
    @Override public net.kaleidoscope.lib.api.recipe.RecipeMenuService recipeMenus() {
        return new net.kaleidoscope.lib.api.recipe.RecipeMenuService() {
            public AutoCloseable register(Category category) { return own(host.recipeMenus().register(id(), category, BukkitModuleContext.this::active)); }
            public boolean canEdit(org.bukkit.entity.Player player, String category) {
                return active() && category.startsWith(id() + ":") && host.recipeMenus().canEdit(player, category);
            }
            public boolean canBrowse(org.bukkit.entity.Player player, String category) {
                return active() && host.recipeMenus().canBrowse(player, category);
            }
            public void open(org.bukkit.entity.Player player, String category, boolean editing) {
                open(player, category, editing, null);
            }
            public void open(org.bukkit.entity.Player player, String category, boolean editing,
                             java.util.function.Consumer<org.bukkit.entity.Player> back) {
                if (!active()) throw new IllegalStateException("Module is not active");
                host.recipeMenus().open(player, category, editing, back);
            }
        };
    }
    @Override public net.kaleidoscope.lib.api.effect.CustomEffectService customEffects() { return host.customEffects(); }
    @Override public synchronized void registerCustomEffects(Set<String> ids, net.kaleidoscope.lib.api.effect.CustomEffectService.Provider provider) {
        check();
        own(host.customEffects().register(ids, provider, this::active));
    }
    @Override public CraftEngineBridge craftEngine() {
        // Every returned callback is owned and gated just like Bukkit events.
        return new CraftEngineBridge() {
            public boolean available() { return host.craftEngine().available(); }
            public String version() { return host.craftEngine().version(); }
            public boolean ready() { return host.craftEngine().ready(); }
            public Set<String> itemIds() { return host.craftEngine().itemIds(); }
            public Set<Capability> capabilities() { return host.craftEngine().capabilities(); }
            public Optional<org.bukkit.inventory.ItemStack> createItem(String id) { return host.craftEngine().createItem(id); }
            public Optional<String> itemId(org.bukkit.inventory.ItemStack item) { return host.craftEngine().itemId(item); }
            public Optional<String> clientItemModel(Object item) { return host.craftEngine().clientItemModel(item); }
            public AutoCloseable networkItems(String id,int priority,net.kaleidoscope.lib.api.craftengine.NetworkItemProjection projection){return own(host.craftEngine().networkItems(id,priority,projection));}
            public Optional<Object> basePotionPredicate(String id) { return host.craftEngine().basePotionPredicate(id); }
            public Optional<?> blockPlaceSound(Object sounds) { return host.craftEngine().blockPlaceSound(sounds); }
            public boolean renderHasOffset(Object renderer){return host.craftEngine().renderHasOffset(renderer);}
            public AutoCloseable onReload(Runnable action) { return own(host.craftEngine().onReload(() -> { if (active()) action.run(); })); }
        };
    }
    @Override public synchronized void registerListener(Listener listener) {
        check();
        Set<RegisteredListener> before = new HashSet<>(HandlerList.getRegisteredListeners(host));
        host.getServer().getPluginManager().registerEvents(listener, host);
        own(() -> HandlerList.unregisterAll(listener));
        for (HandlerList list : HandlerList.getHandlerLists()) for (RegisteredListener registration : list.getRegisteredListeners()) {
            if (registration.getPlugin() != host || registration.getListener() != listener || before.contains(registration)) continue;
            list.unregister(registration);
            list.register(new RegisteredListener(listener, (ignored, event) -> { if (active()) registration.callEvent(event); },
                    registration.getPriority(), host, registration.isIgnoringCancelled()));
        }
    }
    @Override public synchronized void registerCommand(String name, List<String> aliases, String permission, CommandExecutor executor, TabCompleter completer) {
        check();
        if (!name.matches("[a-z][a-z0-9_-]*") || aliases.stream().anyMatch(a -> !a.matches("[a-z][a-z0-9_-]*")))
            throw new IllegalArgumentException("Invalid command name/alias");
        CommandMap commandMap = host.getServer().getCommandMap();
        Command command = new Command(name, "Kaleidoscope module " + id(), "/" + name, aliases) {
            @Override public boolean execute(CommandSender sender, String label, String[] args) {
                if (!active()) { sender.sendMessage("模块尚未启用。"); return true; }
                return testPermission(sender) && executor.onCommand(sender, this, label, args);
            }
            @Override public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
                if (!active() || !testPermissionSilent(sender) || completer == null) return List.of();
                List<String> result = completer.onTabComplete(sender, this, alias, args); return result == null ? List.of() : result;
            }
        };
        command.setPermission(permission);
        registerWithFallback(commandMap, id(), command, logger);
        own(() -> unregisterCommand(commandMap.getKnownCommands(), command, commandMap));
        // Paper exposes command-map entries to clients on the next command-tree synchronization.
    }
    static void registerWithFallback(CommandMap map, String module, Command command, Logger log) {
        // Bukkit may remove conflicting aliases during registration. Keep the requested labels for diagnostics.
        var labels = new LinkedHashSet<String>();
        labels.add(command.getName());
        labels.addAll(command.getAliases());
        var known = map.getKnownCommands();
        String prefix = module;
        for (int suffix = 2; namespaceOccupied(known, prefix, labels); suffix++) {
            prefix = module + "_" + suffix;
        }
        // A false return means the short name is taken. Bukkit still installs the qualified command.
        map.register(prefix, command);
        for (String label : labels) {
            if (known.get(label) != command || !prefix.equals(module)) {
                log.warning("Command /" + label + " has a naming conflict. Use /" + prefix + ":" + command.getName());
            }
        }
    }

    private static boolean namespaceOccupied(Map<String, Command> known, String prefix, Set<String> labels) {
        return labels.stream().anyMatch(label -> known.containsKey(prefix + ":" + label));
    }

    static void unregisterCommand(Map<String, Command> known, Command command, CommandMap commandMap) {
        // Paper's command-map entry iterator does not support remove(). Remove owned keys explicitly.
        var ownedKeys = known.entrySet().stream().filter(entry -> entry.getValue() == command).map(Map.Entry::getKey).toList();
        for (String key : ownedKeys) known.remove(key, command);
        command.unregister(commandMap);
    }
    @Override public synchronized <T> void publishService(Class<T> type, T service) {
        check();
        if (type.getClassLoader() != ModuleContext.class.getClassLoader()) throw new IllegalArgumentException("Service contract must be in the shared API, not a module classloader");
        if (service(type).isPresent()) throw new IllegalArgumentException("Service already exists: " + type.getName());
        services.put(type, type.cast(service));
    }
    @Override public <T> Optional<T> service(Class<T> type) {
        Object local = services.get(type); if (local != null) return Optional.of(type.cast(local));
        for (String id : descriptor.dependencies()) {
            var candidate = candidates.get(id);
            BukkitModuleContext context = candidate instanceof BukkitModuleContext c ? c : host.contexts().get(id);
            if (context != null) { Object value = context.services.get(type); if (value != null) return Optional.of(type.cast(value)); }
        }
        return Optional.empty();
    }
    @Override public synchronized <T extends AutoCloseable> T own(T resource) { check(); resources.add(Objects.requireNonNull(resource)); return resource; }
    private void check() { if (closed) throw new IllegalStateException("Module context is closed"); }
    @Override public void activate() { check(); active = true; host.contexts().put(id(), this); }
    @Override public void startTasks() { scheduler.activate(); }
    @Override public void deactivate() { active = false; }
    @Override public synchronized void close() {
        if (closed) return; closed = true; active = false; host.contexts().remove(id(), this);
        for (int i = resources.size() - 1; i >= 0; i--) try { resources.get(i).close(); }
        catch (Exception | LinkageError e) { logger.log(Level.WARNING, "Module resource cleanup failed", e); }
        resources.clear(); services.clear();
        resourceLoader = null;
        candidates = Map.of();
    }
}
