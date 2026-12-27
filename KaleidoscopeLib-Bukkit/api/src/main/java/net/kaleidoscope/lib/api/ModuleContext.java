package net.kaleidoscope.lib.api;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;
import net.kaleidoscope.lib.api.craftengine.CraftEngineBridge;
import net.kaleidoscope.lib.api.scheduler.ModuleScheduler;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.TabCompleter;
import org.bukkit.event.Listener;

public interface ModuleContext {
    default net.kaleidoscope.lib.api.inventory.InventoryService inventories() { throw new UnsupportedOperationException("Inventory services unavailable"); }
    default net.kaleidoscope.lib.api.client.ClientViewService clientViews() { throw new UnsupportedOperationException("Client views unavailable"); }
    default net.kaleidoscope.lib.api.entity.EntityService entities() { throw new UnsupportedOperationException("Entity services unavailable"); }
    default net.kaleidoscope.lib.api.datapack.DataPackService dataPacks() { throw new UnsupportedOperationException("Datapacks unavailable"); }
    default net.kaleidoscope.lib.api.nativebridge.NativeContentService nativeContent() { throw new UnsupportedOperationException("Native content unavailable"); }
    String id();
    default String moduleVersion() { return owner().getDescription().getVersion(); }
    Path dataDirectory();
    Logger logger();
    boolean active();
    /** True only on the thread currently running this candidate's activation callback. */
    default boolean initializing() { return false; }
    ModuleScheduler scheduler();
    CraftEngineBridge craftEngine();
    default net.kaleidoscope.lib.api.message.MessageService messages() { throw new UnsupportedOperationException("Messages unavailable"); }
    default net.kaleidoscope.lib.api.gui.GuiService gui() { throw new UnsupportedOperationException("GUI unavailable"); }
    /** Actual Bukkit owner for integrations that require a registered plugin. */
    default org.bukkit.plugin.Plugin owner() { throw new UnsupportedOperationException("Bukkit owner unavailable"); }
    /** Reads from this module's JAR, never from the host JAR. Caller must close the stream. */
    default java.io.InputStream resource(String path) { throw new UnsupportedOperationException("Module resources unavailable"); }
    default net.kaleidoscope.lib.api.protection.ProtectionService protection() { throw new UnsupportedOperationException("Protection unavailable"); }
    default net.kaleidoscope.lib.api.recipe.RecipeMenuService recipeMenus() { throw new UnsupportedOperationException("Recipe GUI unavailable"); }
    default net.kaleidoscope.lib.api.effect.CustomEffectService customEffects() { throw new UnsupportedOperationException("Custom effects unavailable"); }
    default void registerCustomEffects(java.util.Set<String> ids, net.kaleidoscope.lib.api.effect.CustomEffectService.Provider provider) {
        throw new UnsupportedOperationException("Custom effects unavailable");
    }
    void registerListener(Listener listener);
    default void registerPermission(String name, org.bukkit.permissions.PermissionDefault defaultValue) { throw new UnsupportedOperationException("Module permissions unavailable"); }
    default net.kaleidoscope.lib.api.advancement.AdvancementService advancements() { throw new UnsupportedOperationException("Advancements unavailable"); }
    void registerCommand(String name, List<String> aliases, String permission, CommandExecutor executor, TabCompleter completer);
    <T> void publishService(Class<T> type, T service);
    <T> Optional<T> service(Class<T> type);
    /** Use for module-owned connections, tasks and other resources; closed in reverse order. */
    <T extends AutoCloseable> T own(T resource);
}
