package net.kaleidoscope.cookery.render;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

public final class IngredientTicker {
    public static final int PERIOD_TICKS = 20;
    private final Plugin plugin;
    private final Set<BooleanSupplier> active = new HashSet<>();
    private BukkitTask task;

    public IngredientTicker(Plugin plugin) {
        this.plugin = plugin;
    }

    public void start(BooleanSupplier layer) {
        active.add(layer);
        if (task == null) {
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::pulse, PERIOD_TICKS, PERIOD_TICKS);
        }
    }

    public void stop(BooleanSupplier layer) {
        if (active.remove(layer) && active.isEmpty()) {
            clear();
        }
    }

    private void pulse() {
        for (BooleanSupplier layer : List.copyOf(active)) {
            if (!layer.getAsBoolean()) {
                stop(layer);
            }
        }
    }

    public void clear() {
        active.clear();
        if (task != null) {
            task.cancel();
            task = null;
        }
    }
}
