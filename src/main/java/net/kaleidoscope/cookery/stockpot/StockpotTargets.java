package net.kaleidoscope.cookery.stockpot;

import io.papermc.paper.event.packet.PlayerChunkLoadEvent;
import io.papermc.paper.event.packet.PlayerChunkUnloadEvent;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class StockpotTargets implements Listener {
    private final Plugin plugin;
    private final Map<Integer, Target> targets = new HashMap<>();
    private final Map<World, Long2ObjectOpenHashMap<Set<Interaction>>> bodies = new HashMap<>();

    public StockpotTargets(Plugin plugin) {
        this.plugin = plugin;
    }

    Interaction add(Location location, StockpotController pot, boolean lid, float width, float height) {
        Interaction hit = location.getWorld().spawn(location, Interaction.class, entity -> {
            entity.setInteractionWidth(width);
            entity.setInteractionHeight(height);
            entity.setResponsive(true);
            entity.setPersistent(false);
            // 锅身只给持桶者启用实体选区，其他玩家照常瞄准方块
            entity.setVisibleByDefault(lid);
        });
        long key = Chunk.getChunkKey(location);
        targets.put(hit.getEntityId(), new Target(pot, lid, key));
        if (!lid) {
            var chunks = bodies.computeIfAbsent(hit.getWorld(), world -> new Long2ObjectOpenHashMap<>());
            chunks.computeIfAbsent(key, k -> new HashSet<>()).add(hit);
            for (Player player : location.getChunk().getPlayersSeeingChunk()) {
                if (bucket(player.getInventory().getItemInMainHand())) {
                    player.showEntity(plugin, hit);
                }
            }
        }
        return hit;
    }

    void remove(Interaction hit) {
        Target target = targets.remove(hit.getEntityId());
        if (!target.lid) {
            var chunks = bodies.get(hit.getWorld());
            var hits = chunks.get(target.chunk);
            hits.remove(hit);
            if (hits.isEmpty()) {
                chunks.remove(target.chunk);
                if (chunks.isEmpty()) {
                    bodies.remove(hit.getWorld());
                }
            }
        }
        hit.remove();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Interaction hit)) {
            return;
        }
        Target target = targets.get(hit.getEntityId());
        if (target == null) {
            return;
        }
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND || event.getPlayer().getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        if (event.getPlayer().isSneaking()) {
            target.pot.openMenu(event.getPlayer());
            return;
        }
        var player = BukkitAdaptor.adapt(event.getPlayer());
        if (player != null) {
            target.pot.useTarget(player, target.lid, null);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeldSlot(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        var inventory = player.getInventory();
        if (bodies.containsKey(player.getWorld())) {
            updateHeldBucket(player, bucket(inventory.getItem(event.getPreviousSlot())), bucket(inventory.getItem(event.getNewSlot())));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onHeldContent(PlayerInventorySlotChangeEvent event) {
        Player player = event.getPlayer();
        if (event.getSlot() == player.getInventory().getHeldItemSlot()) {
            updateHeldBucket(player, bucket(event.getOldItemStack()), bucket(event.getNewItemStack()));
        }
    }

    private void updateHeldBucket(Player player, boolean wasBucket, boolean hasBucket) {
        if (wasBucket == hasBucket) {
            return;
        }
        var chunks = bodies.get(player.getWorld());
        if (chunks == null) return;
        Object loader = NativePlayer.INSTANCE.chunkLoader(CraftEntityProxy.INSTANCE.getEntity(player));
        if (loader == null) return;
        // 只在主线程读取 Paper 已发送区块集合，选择两侧较小的一侧查询
        var sent = ChunkLoader.INSTANCE.sentChunks(loader);
        if (sent.size() < chunks.size()) {
            var keys = sent.iterator();
            while (keys.hasNext()) setVisible(player, chunks.get(keys.nextLong()), hasBucket);
        } else {
            for (var entry : Long2ObjectMaps.fastIterable(chunks)) {
                if (sent.contains(entry.getLongKey())) setVisible(player, entry.getValue(), hasBucket);
            }
        }
    }

    @EventHandler
    public void onChunkSent(PlayerChunkLoadEvent event) {
        var hits = bodiesAt(event.getChunk());
        if (hits != null && bucket(event.getPlayer().getInventory().getItemInMainHand())) {
            setVisible(event.getPlayer(), hits, true);
        }
    }

    @EventHandler
    public void onChunkForgotten(PlayerChunkUnloadEvent event) {
        setVisible(event.getPlayer(), bodiesAt(event.getChunk()), false);
    }

    private Set<Interaction> bodiesAt(Chunk chunk) {
        var chunks = bodies.get(chunk.getWorld());
        return chunks == null ? null : chunks.get(chunk.getChunkKey());
    }

    private void setVisible(Player player, Set<Interaction> hits, boolean visible) {
        if (hits == null) {
            return;
        }
        for (Interaction hit : hits) {
            if (visible && !player.canSee(hit)) {
                player.showEntity(plugin, hit);
            } else if (!visible && player.canSee(hit)) {
                player.hideEntity(plugin, hit);
            }
        }
    }

    private static boolean bucket(ItemStack item) {
        if (item == null) {
            return false;
        }
        Material type = item.getType();
        return type == Material.BUCKET || type == Material.WATER_BUCKET || type == Material.LAVA_BUCKET;
    }

    public void clear() {
        for (Target target : targets.values().toArray(Target[]::new)) {
            target.pot.removeTargets();
        }
    }

    @ReflectionProxy(name = "ca.spottedleaf.moonrise.patches.chunk_system.player.ChunkSystemServerPlayer")
    public interface NativePlayer {
        NativePlayer INSTANCE = ASMProxyFactory.create(NativePlayer.class);

        @MethodInvoker(name = "moonrise$getChunkLoader")
        Object chunkLoader(Object player);
    }

    @ReflectionProxy(name = "ca.spottedleaf.moonrise.patches.chunk_system.player.RegionizedPlayerChunkLoader$PlayerChunkLoaderData")
    public interface ChunkLoader {
        ChunkLoader INSTANCE = ASMProxyFactory.create(ChunkLoader.class);

        @MethodInvoker(name = "getSentChunksRaw")
        LongOpenHashSet sentChunks(Object loader);
    }

    private record Target(StockpotController pot, boolean lid, long chunk) {}
}
