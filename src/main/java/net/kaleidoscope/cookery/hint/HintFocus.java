package net.kaleidoscope.cookery.hint;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.ChunkPos;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.core.Vec3iProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.BlockHitResultProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

// 一个静止视点只记最近的锅，多个候选也共用一次原版射线
final class HintFocus implements Listener {
    private static final int INTERVAL = 3;
    private static final int RECHECK = 24;
    private static final int LINGER = 30;
    private static final int RETAIN = 40;
    private static final double REACH = 3;

    private final Plugin plugin;
    private final Map<World, Long2ObjectOpenHashMap<Long2ObjectOpenHashMap<IngredientHints>>> worlds = new IdentityHashMap<>();
    private final Map<org.bukkit.entity.Player, View> views = new HashMap<>();
    private final Set<Object> nearby = Collections.newSetFromMap(new IdentityHashMap<>());
    private BukkitTask task;

    HintFocus(Plugin plugin) {
        this.plugin = plugin;
    }

    void add(IngredientHints hints) {
        BlockPos pos = hints.blockPos();
        worlds.computeIfAbsent(hints.world(), key -> new Long2ObjectOpenHashMap<>())
                .computeIfAbsent(chunk(pos.x() >> 4, pos.z() >> 4), key -> new Long2ObjectOpenHashMap<>())
                .put(pos.asLong(), hints);
        invalidate(hints.world(), pos.x(), pos.y(), pos.z());
        start();
    }

    void start() {
        if (task == null && !worlds.isEmpty() && plugin.isEnabled()) {
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, INTERVAL);
        }
    }

    void remove(IngredientHints hints) {
        BlockPos pos = hints.blockPos();
        var index = worlds.get(hints.world());
        if (index != null) {
            long key = chunk(pos.x() >> 4, pos.z() >> 4);
            var bucket = index.get(key);
            if (bucket != null && bucket.remove(pos.asLong(), hints) && bucket.isEmpty()) {
                index.remove(key);
                if (index.isEmpty()) {
                    worlds.remove(hints.world());
                }
            }
        }
        invalidate(hints.world(), pos.x(), pos.y(), pos.z());
        views.values().forEach(view -> {
            if (view.aimed == hints) {
                view.aimed = null;
                view.dirty = true;
            }
            if (view.focused == hints) {
                view.focused = null;
                view.lingering = false;
                view.dirty = true;
            }
            if (view.retained == hints) {
                view.retained = null;
                hints.removeFocus(view.player);
            }
        });
        if (worlds.isEmpty()) {
            stop();
        }
    }

    void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        views.values().forEach(View::clear);
        views.clear();
        worlds.clear();
    }

    private void tick() {
        int tick = Bukkit.getCurrentTick();
        var nms = EntityProxy.INSTANCE;
        for (var active : worlds.entrySet()) {
            World world = active.getKey();
            var index = active.getValue();
            Object players = NativeWorld.INSTANCE.nearbyPlayers(CraftWorldProxy.INSTANCE.getWorld(world));
            var chunks = index.keySet().iterator();
            while (chunks.hasNext()) {
                long key = chunks.nextLong();
                var local = NearbyPlayers.INSTANCE.inChunk(players, (int) key, (int) (key >>> 32), NearbyType.SMALL);
                if (local == null) continue;
                for (Object player : local) nearby.add(player);
            }
            // 同一人可能出现在多个活跃区块的索引里，每轮只采样一次
            for (Object entity : nearby) {
                double x = nms.getX(entity), z = nms.getZ(entity);
                if (!nearActiveChunk(index, x, z)) continue;
                var actor = ServerPlayerProxy.INSTANCE.getBukkitEntity(entity);
                if (actor.isDead() || actor.getGameMode() == GameMode.SPECTATOR) continue;
                View view = views.get(actor);
                if (view == null) {
                    Player player = BukkitAdaptor.adapt(actor);
                    if (player == null) continue;
                    view = new View(player);
                    views.put(actor, view);
                }
                if (view.world != world) {
                    view.clear();
                    view.world = world;
                    view.dirty = true;
                }
                view.sampled = tick;
                sample(actor, index, view, tick, x, z);
            }
            nearby.clear();
        }
        var iterator = views.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            View view = entry.getValue();
            if (view.sampled == tick) continue;
            var actor = entry.getKey();
            var index = worlds.get(view.world);
            if ((view.focused != null || view.retained != null) && index != null && view.world == actor.getWorld()
                    && !actor.isDead() && actor.getGameMode() != GameMode.SPECTATOR) {
                Object entity = view.player.minecraftPlayer();
                sample(actor, index, view, tick, nms.getX(entity), nms.getZ(entity));
                if (view.focused != null || view.retained != null) continue;
            }
            view.clear();
            iterator.remove();
        }
    }

    private static boolean nearActiveChunk(Long2ObjectOpenHashMap<?> index, double x, double z) {
        int minX = ((int) Math.floor(Math.nextDown(x - REACH))) >> 4, maxX = ((int) Math.floor(x + REACH)) >> 4;
        int minZ = ((int) Math.floor(Math.nextDown(z - REACH))) >> 4, maxZ = ((int) Math.floor(z + REACH)) >> 4;
        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) {
                if (index.containsKey(chunk(cx, cz))) return true;
            }
        }
        return false;
    }

    private void sample(org.bukkit.entity.Player actor,
                        Long2ObjectOpenHashMap<Long2ObjectOpenHashMap<IngredientHints>> index, View view, int tick,
                        double x, double z) {
        Object entity = view.player.minecraftPlayer();
        var nms = EntityProxy.INSTANCE;
        double y = nms.getEyeY(entity);
        float yaw = nms.getYRot(entity), pitch = nms.getXRot(entity);
        if (view.retained != null) {
            BlockPos retained = view.retained.blockPos();
            if (tick - view.retainUntil >= 0 || !sent(actor, retained)
                    || tick - view.shrinkUntil >= 0 && !inReach(retained, x, y, z)) {
                view.retained.removeFocus(view.player);
                view.retained = null;
            }
        }
        boolean moved = view.x != x || view.y != y || view.z != z;
        if (view.dirty || moved || view.yaw != yaw || view.pitch != pitch || tick - view.recheck >= 0) {
            // 兜底复查只更新遮挡结果，位置和索引没变时复用候选锅
            if (moved || view.dirty) {
                view.hasCandidate = candidate(index, x, y, z);
            }
            view.x = x;
            view.y = y;
            view.z = z;
            view.yaw = yaw;
            view.pitch = pitch;
            view.dirty = false;
            view.recheck = tick + RECHECK;
            view.aimed = view.hasCandidate ? trace(index, entity) : null;
            if (view.aimed != null && !sent(actor, view.aimed.blockPos())) {
                view.aimed = null;
                view.dirty = true;
            }
        }
        IngredientHints next = view.aimed;
        if (next == view.focused) {
            view.lingering = false;
            return;
        }

        IngredientHints previous = view.focused;
        boolean tracked = previous != null && sent(actor, previous.blockPos());
        if (next == null && tracked && inReach(previous.blockPos(), x, y, z)) {
            if (!view.lingering) {
                view.lingering = true;
                view.lingerUntil = tick + LINGER;
            }
            if (tick - view.lingerUntil < 0) {
                return;
            }
        }
        view.lingering = false;
        if (next != null && next == view.retained) {
            view.retained = null;
        }
        if (previous != null) {
            if (view.retained != null) {
                view.retained.removeFocus(view.player);
                view.retained = null;
            }
            if (tracked) {
                previous.suspendFocus(view.player);
                view.retained = previous;
                view.shrinkUntil = tick + previous.focusFadeTicks();
                view.retainUntil = view.shrinkUntil + RETAIN;
            } else {
                previous.removeFocus(view.player);
            }
        }
        view.focused = next;
        if (next != null) {
            next.showFocus(view.player);
        }
    }

    private static IngredientHints trace(Long2ObjectOpenHashMap<Long2ObjectOpenHashMap<IngredientHints>> index, Object entity) {
        Object result = Ray.INSTANCE.pick(entity, REACH, 1f, false);
        var hit = BlockHitResultProxy.INSTANCE;
        if (!BlockHitResultProxy.CLASS.isInstance(result) || hit.isMiss(result)) {
            return null;
        }
        Object hitPos = hit.getBlockPos(result);
        var vec = Vec3iProxy.INSTANCE;
        int x = vec.getX(hitPos), z = vec.getZ(hitPos);
        var bucket = index.get(chunk(x >> 4, z >> 4));
        return bucket == null ? null : bucket.get(BlockPos.asLong(x, vec.getY(hitPos), z));
    }

    private static boolean candidate(Long2ObjectOpenHashMap<Long2ObjectOpenHashMap<IngredientHints>> index,
                                     double x, double y, double z) {
        int minX = ((int) Math.floor(Math.nextDown(x - REACH))) >> 4, maxX = ((int) Math.floor(x + REACH)) >> 4;
        int minZ = ((int) Math.floor(Math.nextDown(z - REACH))) >> 4, maxZ = ((int) Math.floor(z + REACH)) >> 4;
        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) {
                var bucket = index.get(chunk(cx, cz));
                if (bucket != null) {
                    for (IngredientHints hints : bucket.values()) {
                        if (inReach(hints.blockPos(), x, y, z)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean inReach(BlockPos pos, double x, double y, double z) {
        double dx = distance(x, pos.x()), dy = distance(y, pos.y()), dz = distance(z, pos.z());
        return dx * dx + dy * dy + dz * dz <= REACH * REACH;
    }

    private static double distance(double coordinate, int start) {
        return Math.max(0, Math.max(start - coordinate, coordinate - start - 1));
    }

    private static long chunk(int x, int z) {
        return ChunkPos.asLong(x, z);
    }

    private static boolean sent(org.bukkit.entity.Player player, BlockPos pos) {
        return player.isChunkSent(chunk(pos.x() >> 4, pos.z() >> 4));
    }

    private void invalidate(World world, int x, int y, int z) {
        for (View view : views.values()) {
            if (view.world == world && Math.abs(view.x - x - .5) <= 5 && Math.abs(view.y - y - .5) <= 5
                    && Math.abs(view.z - z - .5) <= 5) {
                view.dirty = true;
            }
        }
    }

    private void invalidate(Block block) {
        invalidate(block.getWorld(), block.getX(), block.getY(), block.getZ());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (event instanceof BlockMultiPlaceEvent multi) {
            multi.getReplacedBlockStates().forEach(state -> invalidate(state.getBlock()));
        } else {
            invalidate(event.getBlockPlaced());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        invalidate(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplosion(BlockExplodeEvent event) {
        event.blockList().forEach(this::invalidate);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplosion(EntityExplodeEvent event) {
        event.blockList().forEach(this::invalidate);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPush(BlockPistonExtendEvent event) {
        invalidate(event.getBlock());
        event.getBlocks().forEach(this::invalidate);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPull(BlockPistonRetractEvent event) {
        invalidate(event.getBlock());
        event.getBlocks().forEach(this::invalidate);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        View view = views.remove(event.getPlayer());
        if (view != null) {
            view.clear();
        }
    }

    private static final class View {
        final Player player;
        World world;
        IngredientHints aimed;
        IngredientHints focused;
        IngredientHints retained;
        double x, y, z;
        float yaw, pitch;
        int sampled, recheck, lingerUntil, shrinkUntil, retainUntil;
        boolean lingering;
        boolean dirty = true;
        boolean hasCandidate;

        View(Player player) {
            this.player = player;
        }

        void clear() {
            aimed = null;
            lingering = false;
            if (focused != null) {
                focused.removeFocus(player);
                focused = null;
            }
            if (retained != null) {
                retained.removeFocus(player);
                retained = null;
            }
        }
    }

    @ReflectionProxy(name = "ca.spottedleaf.moonrise.patches.chunk_system.level.ChunkSystemServerLevel")
    public interface NativeWorld {
        NativeWorld INSTANCE = ASMProxyFactory.create(NativeWorld.class);

        @MethodInvoker(name = "moonrise$getNearbyPlayers")
        Object nearbyPlayers(Object level);
    }

    @ReflectionProxy(name = "ca.spottedleaf.moonrise.common.misc.NearbyPlayers")
    public interface NearbyPlayers {
        NearbyPlayers INSTANCE = ASMProxyFactory.create(NearbyPlayers.class);

        @MethodInvoker(name = "getPlayersByChunk")
        Iterable<?> inChunk(Object nearbyPlayers, int x, int z,
                @Type(name = "ca.spottedleaf.moonrise.common.misc.NearbyPlayers$NearbyMapType") Object type);
    }

    @ReflectionProxy(name = "ca.spottedleaf.moonrise.common.misc.NearbyPlayers$NearbyMapType")
    public interface NearbyType {
        NearbyType INSTANCE = ASMProxyFactory.create(NearbyType.class);
        Object SMALL = INSTANCE.small();

        @FieldGetter(name = "GENERAL_REALLY_SMALL", isStatic = true)
        Object small();
    }

    @ReflectionProxy(name = "net.minecraft.world.entity.Entity")
    public interface Ray {
        Ray INSTANCE = ASMProxyFactory.create(Ray.class);

        @MethodInvoker(name = "pick")
        Object pick(Object entity, double range, float partialTick, boolean fluids);
    }
}
