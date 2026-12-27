package com.dirges.kaleidoscope.runtime.effect;

import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Chinese Food replaces the base per-item cap with a budget per left-click. */
final class InstantSmelting implements Listener {
    static final String EFFECT = "kaleidoscopecookery:instant_smelting";
    private final CookeryEffects effects;
    private final ModulePlugin plugin;
    private final Map<UUID, Integer> budgets = new ConcurrentHashMap<>();
    private volatile Map<Material, List<Rule>> rules = Map.of();

    private record Rule(RecipeChoice input, ItemStack output) {}

    InstantSmelting(ModulePlugin plugin, CookeryEffects effects) {
        this.plugin = plugin;
        this.effects = effects;
    }

    void start() {
        ModulePlugin.listen(plugin, this);
        rebuild();
    }

    @EventHandler(priority=EventPriority.MONITOR)
    public void reloaded(ServerResourcesReloadedEvent event) { rebuild(); }

    @EventHandler(priority=EventPriority.MONITOR)
    public void reloaded(CraftEngineReloadEvent event) { rebuild(); }

    private void rebuild() {
        var next = new EnumMap<Material, List<Rule>>(Material.class);
        Bukkit.recipeIterator().forEachRemaining(recipe -> {
            if (!(recipe instanceof FurnaceRecipe furnace)) return;
            var choice = furnace.getInputChoice();
            var output = furnace.getResult();
            if (output.isEmpty()) return;
            var rule = new Rule(choice, output);
            List<Material> inputs;
            if (choice instanceof RecipeChoice.MaterialChoice materials) inputs = materials.getChoices();
            else if (choice instanceof RecipeChoice.ExactChoice exact)
                inputs = exact.getChoices().stream().map(ItemStack::getType).distinct().toList();
            else inputs = List.of(Material.values());
            for (var type : inputs) next.computeIfAbsent(type, ignored -> new ArrayList<>()).add(rule);
        });
        next.replaceAll((type, list) -> List.copyOf(list));
        rules = Map.copyOf(next);
    }

    void close() {
        org.bukkit.event.HandlerList.unregisterAll(this);
        budgets.clear();
        rules = Map.of();
    }

    void clear(UUID id) { budgets.remove(id); }

    static int limit(int amplifier) {
        return Math.clamp(16L * (amplifier + 1L), 0, Integer.MAX_VALUE);
    }

    static boolean ore(Material block) {
        return block.name().endsWith("_ORE") || block == Material.ANCIENT_DEBRIS;
    }

    static int debit(int remaining, int consumed, boolean wholeStacks) {
        if (consumed <= 0) return remaining;
        return Math.max(0, remaining - (wholeStacks ? 1 : consumed));
    }

    @EventHandler(priority=EventPriority.MONITOR)
    public void attack(PlayerInteractEvent event) {
        if (event.getAction() != Action.LEFT_CLICK_BLOCK) return;
        var player = event.getPlayer();
        if (!effects.has(player.getUniqueId(), EFFECT)) return;
        if (ModulePlugin.enabled("KaleidoscopeChineseFood"))
            budgets.put(player.getUniqueId(), limit(effects.amplifier(player, EFFECT)));
    }

    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void smelt(BlockDropItemEvent event) {
        var player = event.getPlayer();
        int amp = effects.amplifier(player, EFFECT);
        if (amp < 0 || event.getItems().isEmpty() || !plugin.context().craftEngine().ready()) return;
        boolean whole = ModulePlugin.enabled("KaleidoscopeChineseFood");
        if ((!whole || plugin.getConfig().getBoolean("instant-smelting.only-ores", false))
                && !ore(event.getBlockState().getType())) return;
        var id = player.getUniqueId();
        int remaining = whole ? budgets.getOrDefault(id, limit(amp)) : amp + 1;
        if (remaining <= 0) return;
        var snapshot = rules;
        int consumed = 0;
        for (var drop : event.getItems()) {
            var original = drop.getItemStack();
            var matches = snapshot.get(original.getType());
            if (matches == null) continue;
            // A custom food may share its vanilla carrier with a furnace input. Only an
            // explicit recipe for that exact stack is allowed to replace its components.
            boolean custom = original.hasItemMeta() && CraftEngineItems.getCustomItemId(original) != null;
            for (var rule : matches) {
                if (custom && !(rule.input instanceof RecipeChoice.ExactChoice)) continue;
                if (!rule.input.test(original)) continue;
                int count = whole ? original.getAmount() : Math.min(remaining - consumed, original.getAmount());
                int resultCount = Math.multiplyExact(count, rule.output.getAmount());
                var result = rule.output.asQuantity(Math.min(rule.output.getMaxStackSize(), resultCount));
                int extra = resultCount - result.getAmount();
                boolean split = count < original.getAmount();
                var tail = split ? original.asQuantity(original.getAmount() - count) : null;
                if (split || extra > 0) {
                    var before = original.clone();
                    // Schedule only on the original entity. If a later listener cancels the event it never spawns.
                    ModuleTasks.entity(drop).run(plugin, task -> {
                        if (!drop.isValid() || !before.equals(drop.getItemStack())) return;
                        drop.setItemStack(result);
                        if (tail != null) drop.getWorld().dropItem(drop.getLocation(), tail);
                        for (int n = extra; n > 0; n -= result.getMaxStackSize())
                            drop.getWorld().dropItem(drop.getLocation(), result.asQuantity(Math.min(n, result.getMaxStackSize())));
                    }, null);
                } else drop.setItemStack(result);
                consumed += count;
                break;
            }
            if (!whole && consumed >= remaining) break;
        }
        if (whole && consumed > 0) budgets.put(id, debit(remaining, consumed, true));
    }
}
