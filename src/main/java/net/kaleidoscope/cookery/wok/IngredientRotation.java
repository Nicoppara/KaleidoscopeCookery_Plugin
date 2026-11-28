package net.kaleidoscope.cookery.wok;

import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

final class IngredientRotation {
    private final CookeryPlugin plugin;
    private final Set<BooleanSupplier> active = new HashSet<>();
    private BukkitTask task;

    IngredientRotation(CookeryPlugin plugin) {
        this.plugin = plugin;
    }

    void start(BooleanSupplier layer) {
        active.add(layer);
        if (task == null) {
            long period = CookeryPlugin.INGREDIENT_MOTION_TICKS;
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::pulse, period, period);
        }
    }

    void stop(BooleanSupplier layer) {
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

    void clear() {
        active.clear();
        if (task != null) {
            task.cancel();
            task = null;
        }
    }
}
