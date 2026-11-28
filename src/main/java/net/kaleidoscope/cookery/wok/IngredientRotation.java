package net.kaleidoscope.cookery.wok;

import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

final class IngredientRotation {
    private static final int PERIOD = 20;
    private final CookeryPlugin plugin;
    private final Set<BooleanSupplier> active = new HashSet<>();
    private BukkitTask task;

    IngredientRotation(CookeryPlugin plugin) {
        this.plugin = plugin;
    }

    void start(BooleanSupplier layer) {
        active.add(layer);
        if (task == null) {
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::pulse, PERIOD, PERIOD);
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
