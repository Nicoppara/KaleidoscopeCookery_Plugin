package net.kaleidoscope.cookery.millstone;

import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class MillstoneTicker implements Listener {
    private final Plugin plugin;
    private final Set<MillstoneController> waitingForGrind = new LinkedHashSet<>();
    private final Set<MillstoneController> running = new LinkedHashSet<>();
    private final Set<MillstoneController> feedQueue = new LinkedHashSet<>();
    private BukkitTask task;

    public MillstoneTicker(Plugin plugin) {
        this.plugin = plugin;
    }

    void wake(MillstoneController millstone) {
        waitingForGrind.add(millstone);
        running.add(millstone);
        start();
    }

    void deferFeed(MillstoneController millstone) {
        feedQueue.add(millstone);
        start();
    }

    private void start() {
        if (task == null && plugin.isEnabled()) {
            task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::pulse, 1, 1);
        }
    }

    void remove(MillstoneController millstone) {
        waitingForGrind.remove(millstone);
        running.remove(millstone);
        feedQueue.remove(millstone);
        sleepIfIdle();
    }

    public void clear() {
        waitingForGrind.clear();
        running.clear();
        feedQueue.clear();
        sleepIfIdle();
    }

    private void pulse() {
        var iterator = running.iterator();
        while (iterator.hasNext()) {
            MillstoneController millstone = iterator.next();
            if (!millstone.tick()) {
                iterator.remove();
                if (!millstone.hasBatch()) {
                    waitingForGrind.remove(millstone);
                    feedQueue.add(millstone);
                }
            }
        }
        if (!feedQueue.isEmpty()) {
            var ready = List.copyOf(feedQueue);
            feedQueue.clear();
            ready.forEach(MillstoneController::tryFeed);
        }
        sleepIfIdle();
    }

    private void sleepIfIdle() {
        if (running.isEmpty() && feedQueue.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    private void changed(Block block) {
        for (MillstoneController millstone : waitingForGrind) {
            if (millstone.trackIncludes(block)) {
                millstone.invalidateTrack();
                wake(millstone);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        changed(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        changed(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFade(BlockFadeEvent event) {
        changed(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onForm(BlockFormEvent event) {
        changed(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFeedClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof MillstoneFeed feed) {
            feed.onClose(event.getPlayer());
        }
    }
}
