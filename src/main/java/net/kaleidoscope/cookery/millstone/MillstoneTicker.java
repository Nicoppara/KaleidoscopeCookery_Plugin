package net.kaleidoscope.cookery.millstone;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.momirealms.craftengine.bukkit.api.event.FurnitureBreakEvent;
import net.momirealms.craftengine.bukkit.api.event.FurniturePlaceEvent;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.world.ChunkPos;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongConsumer;

public final class MillstoneTicker implements Listener {
    private final Plugin plugin;
    private final Map<World, Long2ObjectOpenHashMap<Set<MillstoneController>>> tracks = new HashMap<>();
    private final Set<MillstoneController> running = new LinkedHashSet<>();
    private final ArrayDeque<MillstoneController> outputQueue = new ArrayDeque<>();
    private final Set<MillstoneController> feedQueue = new LinkedHashSet<>();
    private final Map<MillstoneController, Integer> pistonSettles = new HashMap<>();
    private BukkitTask task;

    public MillstoneTicker(Plugin plugin) {
        this.plugin = plugin;
    }

    void track(MillstoneController millstone) {
        var center = millstone.furniture().position();
        var world = (World) center.world().platformWorld();
        var chunks = tracks.computeIfAbsent(world, ignored -> new Long2ObjectOpenHashMap<>());
        trackChunks(center.x, center.z, millstone.trackRadius(), key -> chunks.computeIfAbsent(key, ignored -> new LinkedHashSet<>()).add(millstone));
    }

    void untrack(MillstoneController millstone) {
        pistonSettles.remove(millstone);
        var center = millstone.furniture().position();
        var world = (World) center.world().platformWorld();
        var chunks = tracks.get(world);
        if (chunks == null) return;
        trackChunks(center.x, center.z, millstone.trackRadius(), key -> {
            var mills = chunks.get(key);
            if (mills != null && mills.remove(millstone) && mills.isEmpty()) chunks.remove(key);
        });
        if (chunks.isEmpty()) tracks.remove(world);
    }

    private static void trackChunks(double x, double z, double radius, LongConsumer visit) {
        for (int cx = chunk(x - radius); cx <= chunk(x + radius); cx++) {
            for (int cz = chunk(z - radius); cz <= chunk(z + radius); cz++) visit.accept(ChunkPos.asLong(cx, cz));
        }
    }

    private static int chunk(double coordinate) {
        return ((int) Math.floor(coordinate)) >> 4;
    }

    boolean isRunning(MillstoneController millstone) {
        return running.contains(millstone);
    }

    void wake(MillstoneController millstone) {
        running.add(millstone);
        start();
    }

    void deferOutput(MillstoneController millstone) {
        outputQueue.addLast(millstone);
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
        running.remove(millstone);
        feedQueue.remove(millstone);
        sleepIfIdle();
    }

    public void clear() {
        tracks.clear();
        pistonSettles.clear();
        running.clear();
        outputQueue.clear();
        feedQueue.clear();
        sleepIfIdle();
    }

    private void pulse() {
        if (!pistonSettles.isEmpty()) {
            int tick = Bukkit.getCurrentTick();
            var settled = pistonSettles.entrySet().iterator();
            while (settled.hasNext()) {
                var entry = settled.next();
                if (tick - entry.getValue() >= 0) {
                    entry.getKey().invalidateTrack();
                    settled.remove();
                }
            }
        }
        var iterator = running.iterator();
        while (iterator.hasNext()) {
            MillstoneController millstone = iterator.next();
            if (!millstone.tick()) {
                iterator.remove();
                if (!millstone.hasBatch() && !millstone.hasPendingOutput()) feedQueue.add(millstone);
            }
        }
        // 掉落事件可能增删运转中的石磨，等运转集合遍历完再生成实体
        while (!outputQueue.isEmpty()) outputQueue.removeFirst().finishOutput();
        if (!feedQueue.isEmpty()) {
            var ready = List.copyOf(feedQueue);
            feedQueue.clear();
            ready.forEach(MillstoneController::tryFeed);
        }
        sleepIfIdle();
    }

    private void sleepIfIdle() {
        if (running.isEmpty() && outputQueue.isEmpty() && feedQueue.isEmpty() && pistonSettles.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    private Set<MillstoneController> tracks(World world, int chunkX, int chunkZ) {
        var chunks = tracks.get(world);
        return chunks == null ? null : chunks.get(ChunkPos.asLong(chunkX, chunkZ));
    }

    private void changed(Block block) {
        var mills = tracks(block.getWorld(), block.getX() >> 4, block.getZ() >> 4);
        if (mills == null) return;
        for (var millstone : mills) {
            if (millstone.trackIncludes(block)) millstone.invalidateTrack();
        }
    }

    private void changed(BukkitFurniture furniture) {
        World world = (World) furniture.position().world().platformWorld();
        if (!tracks.containsKey(world)) return;
        var entities = EntityProxy.INSTANCE;
        var bounds = AABBProxy.INSTANCE;
        for (var part : furniture.colliders()) {
            Object box = entities.getBoundingBox(part.handle());
            for (int x = chunk(bounds.getMinX(box)); x <= chunk(bounds.getMaxX(box)); x++) {
                for (int z = chunk(bounds.getMinZ(box)); z <= chunk(bounds.getMaxZ(box)); z++) {
                    var mills = tracks(world, x, z);
                    if (mills == null) continue;
                    for (var millstone : mills) {
                        if (millstone.furniture() != furniture && millstone.trackIncludes(box)) millstone.invalidateTrack();
                    }
                }
            }
        }
    }

    private void pistonChanged(BlockPistonEvent event, List<Block> blocks) {
        var direction = event.getDirection();
        int settleTick = Bukkit.getCurrentTick() + 3;
        changedByPiston(event.getBlock(), settleTick);
        changedByPiston(event.getBlock().getRelative(direction), settleTick);
        for (Block block : blocks) {
            changedByPiston(block, settleTick);
            changedByPiston(block.getRelative(direction), settleTick);
            changedByPiston(block.getRelative(direction.getOppositeFace()), settleTick);
        }
        if (!pistonSettles.isEmpty()) start();
    }

    private void changedByPiston(Block block, int settleTick) {
        var mills = tracks(block.getWorld(), block.getX() >> 4, block.getZ() >> 4);
        if (mills == null) return;
        for (var millstone : mills) {
            if (millstone.trackIncludes(block)) {
                // 立即停用旧轨迹，活塞的移动方块收尾后再读取一次
                millstone.invalidateTrack();
                pistonSettles.put(millstone, settleTick);
            }
        }
    }

    private void chunkChanged(org.bukkit.Chunk chunk) {
        var mills = tracks(chunk.getWorld(), chunk.getX(), chunk.getZ());
        if (mills != null) mills.forEach(MillstoneController::invalidateTrack);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) { changed(event.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) { changed(event.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFade(BlockFadeEvent event) { changed(event.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onForm(BlockFormEvent event) { changed(event.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) { changed(event.getToBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) { changed(event.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) { changed(event.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent event) { changed(event.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplosion(BlockExplodeEvent event) { event.blockList().forEach(this::changed); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplosion(EntityExplodeEvent event) { event.blockList().forEach(this::changed); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) { pistonChanged(event, event.getBlocks()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) { pistonChanged(event, event.getBlocks()); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) { chunkChanged(event.getChunk()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChunkUnload(ChunkUnloadEvent event) { chunkChanged(event.getChunk()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFurniturePlace(FurniturePlaceEvent event) { changed(event.furniture()); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void protectOutput(FurnitureBreakEvent event) {
        if (event.furniture().controller instanceof MillstoneController millstone && millstone.hasPendingOutput()) {
            event.setCancelled(true);
            millstone.tellPendingOutput(event.player());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFurnitureBreak(FurnitureBreakEvent event) { changed(event.furniture()); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFeedClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof MillstoneFeed feed) feed.onClose(event.getPlayer());
    }
}
