package net.kaleidoscope.lib.bukkit;

import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import net.kaleidoscope.lib.api.gui.*;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.plugin.Plugin;

/** Module-owned display menus, with immutable layout snapshots and entity-thread callbacks. */
final class ModuleGui implements GuiService, Listener, AutoCloseable {
    private record Layout(String title, int rows, Map<String, List<Integer>> slots) { }
    private final String owner;
    private final Path root;
    private final Plugin plugin;
    private final BooleanSupplier active;
    private final Map<String, MenuSchema> schemas = new LinkedHashMap<>();
    private volatile Map<String, Layout> layouts = Map.of();
    private final Set<Window> windows = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    ModuleGui(String owner, Path directory, Plugin plugin, BooleanSupplier active) {
        this.owner = owner; root = directory.resolve("ui/menus"); this.plugin = plugin; this.active = active;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }
    @Override public synchronized AutoCloseable register(MenuSchema schema) {
        if (closed) throw new IllegalStateException("GUI is closed");
        if (!schema.id().startsWith(owner + ":")) throw new IllegalArgumentException("Menu must belong to " + owner);
        if (schemas.putIfAbsent(schema.id(), schema) != null) throw new IllegalArgumentException("Duplicate menu: " + schema.id());
        try { reload(); } catch (RuntimeException e) { schemas.remove(schema.id()); throw e; }
        return () -> { synchronized (this) { schemas.remove(schema.id(), schema); Map<String, Layout> next = new HashMap<>(layouts); next.remove(schema.id()); layouts = Map.copyOf(next); } };
    }
    @Override public synchronized void reload() {
        Map<String, Layout> next = new LinkedHashMap<>();
        for (MenuSchema schema : schemas.values()) {
            Path path = root.resolve(schema.id().substring(owner.length() + 1) + ".yml").normalize();
            if (!path.startsWith(root.normalize())) throw new IllegalArgumentException("Menu escapes its data directory");
            YamlConfiguration yaml = new YamlConfiguration();
            try {
                if (Files.exists(path)) yaml.load(path.toFile());
                else { yaml.set("title", schema.title()); yaml.set("rows", schema.rows()); schema.slots().forEach((role, slots) -> yaml.set("roles." + role, slots)); }
                int rows = yaml.getInt("rows"); String title = yaml.getString("title", schema.title());
                Map<String, List<Integer>> slots = new LinkedHashMap<>();
                for (String role : schema.slots().keySet()) {
                    if (!yaml.isList("roles." + role)) throw new IllegalArgumentException(schema.id() + ": missing role " + role);
                    slots.put(role, yaml.getIntegerList("roles." + role));
                }
                var roles = yaml.getConfigurationSection("roles");
                if (roles != null && !schema.slots().keySet().containsAll(roles.getKeys(false))) throw new IllegalArgumentException("Unknown menu role in " + schema.id());
                MenuSchema validated = new MenuSchema(schema.id(), title, rows, slots);
                TextTemplates.render(title, Map.of());
                next.put(schema.id(), new Layout(title, rows, validated.slots()));
                if (!Files.exists(path)) { Files.createDirectories(path.getParent()); yaml.save(path.toFile()); }
            } catch (java.io.IOException | InvalidConfigurationException e) { throw new IllegalArgumentException("Cannot load menu " + path, e); }
        }
        layouts = Map.copyOf(next);
    }
    @Override public GuiWindow create(String id, Player viewer, Map<String, ?> values) {
        if (closed || !active.getAsBoolean()) throw new IllegalStateException("Module is not active");
        Layout layout = layouts.get(id);
        if (layout == null) throw new IllegalArgumentException("Unknown menu: " + id);
        return new Window(viewer, layout, values);
    }
    @Override public Component render(String template, Map<String, ?> values) { return TextTemplates.render(template, values); }
    @Override public void close(Player player) {
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof Window window && window.owner() == this) player.closeInventory();
    }
    @Override public synchronized void close() {
        if(closed)return;
        closed = true; layouts = Map.of(); schemas.clear();
        for(var window:List.copyOf(windows)) {
            // Remove module callbacks immediately; keep cancellation listeners until the view closes.
            window.actions.clear();
            Runnable release=()->{
                try{if(window.viewer.getOpenInventory().getTopInventory()==window.inventory)window.viewer.closeInventory();}
                finally{forget(window);}
            };
            if(Bukkit.isOwnedByCurrentRegion(window.viewer))release.run();
            else try{if(window.viewer.getScheduler().run(plugin,task->release.run(),()->forget(window))==null)forget(window);}
            catch(org.bukkit.plugin.IllegalPluginAccessException stopped){forget(window);}
        }
        if(windows.isEmpty())HandlerList.unregisterAll(this);
    }
    private void forget(Window window){windows.remove(window);if(closed&&windows.isEmpty())HandlerList.unregisterAll(this);}
    @EventHandler public void closed(InventoryCloseEvent event){if(event.getInventory().getHolder() instanceof Window window&&window.owner()==this)forget(window);}
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof ModuleGui.Window window) || window.owner() != this) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !window.viewer.getUniqueId().equals(player.getUniqueId())) return;
        int slot = event.getRawSlot(); Consumer<GuiWindow.Click> action = window.actions.get(slot);
        if (action == null || slot < 0 || slot >= window.inventory.getSize()) return;
        var click = new GuiWindow.Click(player, event.getClick());
        player.getScheduler().run(plugin, task -> {
            if (!closed && active.getAsBoolean() && player.getOpenInventory().getTopInventory() == window.inventory) action.accept(click);
        }, null);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ModuleGui.Window window && window.owner() == this) event.setCancelled(true);
    }
    private final class Window implements GuiWindow, InventoryHolder {
        final Player viewer; final Layout layout; final Inventory inventory;
        final Map<Integer, Consumer<Click>> actions = new java.util.concurrent.ConcurrentHashMap<>();
        Window(Player viewer, Layout layout, Map<String, ?> values) {
            this.viewer = viewer; this.layout = layout;
            inventory = Bukkit.createInventory(this, layout.rows() * 9, render(layout.title(), values));
        }
        ModuleGui owner() { return ModuleGui.this; }
        public GuiWindow item(String role, int index, ItemStack icon, Consumer<Click> action) {
            List<Integer> slots = layout.slots().get(role);
            if (slots == null || index < 0 || index >= slots.size()) throw new IllegalArgumentException("Invalid role/index: " + role + "/" + index);
            int slot = slots.get(index); inventory.setItem(slot, icon == null ? null : icon.clone());
            if (action == null) actions.remove(slot); else actions.put(slot, action);
            return this;
        }
        public int capacity(String role) { return layout.slots().getOrDefault(role, List.of()).size(); }
        public void open() { if (!closed && active.getAsBoolean()) { var opened=viewer.openInventory(inventory);if(opened!=null&&opened.getTopInventory()==inventory)windows.add(this); } }
        public void close() { if (viewer.getOpenInventory().getTopInventory() == inventory) viewer.closeInventory(); }
        public Inventory getInventory() { return inventory; }
    }
}
