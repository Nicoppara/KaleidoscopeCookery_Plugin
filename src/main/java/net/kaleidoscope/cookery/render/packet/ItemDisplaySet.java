package net.kaleidoscope.cookery.render.packet;

import it.unimi.dsi.fastutil.ints.IntArrayList;

import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.entity.culling.Cullable;
import net.momirealms.craftengine.core.entity.culling.CullingData;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.world.collision.AABB;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacketProxy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// 展示实体槽集合 管理一组假 ItemDisplay 的 entityId/uuid 与已构建的生成/元数据包
public final class ItemDisplaySet {
    private final BlockEntity owner;
    private final boolean cullSlots;
    private final Set<UUID> suspended;
    private final int[] entityIds;
    private final UUID[] uuids;
    private final Object[] removePackets;
    private final Object removeAllPacket;

    // 数组元素的原地写没有 happens-before 别的 region 线程可能永远读到陈旧值
    // 所以改画面一律新建数组加一次 volatile 写 rebuild 不在热路径 这份拷贝可忽略
    private volatile Slot[] frame;

    // 每个玩家已收到的各槽帧号 0 表示还没发过 共用一份会让后进视野的玩家收不到 spawn
    private final Map<UUID, int[]> sent = new ConcurrentHashMap<>();

    // 玩家退出登录时 CE 不发忘记区块包 也就不会走 hide 这条清理路径
    // 反向记一份 玩家出现在哪些集合里 退出时按它去清 整条以玩家为键 退出即整条摘掉 不会无界增长
    private static final Map<UUID, Set<ItemDisplaySet>> BY_PLAYER = new ConcurrentHashMap<>();

    public static void forgetPlayer(UUID playerId) {
        Set<ItemDisplaySet> sets = BY_PLAYER.remove(playerId);
        if (sets != null) {
            sets.forEach(set -> {
                set.sent.remove(playerId);
                if (set.suspended != null) {
                    set.suspended.remove(playerId);
                }
            });
        }
    }

    public static void clearAll() {
        BY_PLAYER.clear();
    }

    private int[] seenOf(Player player) {
        UUID playerId = player.uuid();
        int[] seen = this.sent.get(playerId);
        if (seen != null) {
            return seen;
        }
        int[] created = new int[size()];
        int[] existing = this.sent.putIfAbsent(playerId, created);
        if (existing != null) {
            return existing;
        }
        BY_PLAYER.computeIfAbsent(playerId, k -> ConcurrentHashMap.newKeySet()).add(this);
        return created;
    }

    private record Motion(Object impact, Object impactDelta, Object settle) {}

    private final class CulledSlot implements Cullable {
        private final int index;
        private final CullingData data;
        private final Object opaqueFlags;

        private CulledSlot(int index, AABB bounds, Object opaqueFlags) {
            this.index = index;
            this.data = new CullingData(bounds, Config.entityCullingViewDistance(), 0, true);
            this.opaqueFlags = opaqueFlags;
        }

        @Override
        public CullingData cullingData() {
            return data;
        }

        @Override
        public void show(Player player) {
            changed(player);
        }

        @Override
        public void hide(Player player) {
            changed(player);
        }

        private void changed(Player player) {
            synchronized (ItemDisplaySet.this) {
                var holder = player.getTrackedEntity(entityIds[index]);
                if (holder != null && holder.cullable == this) {
                    update(player);
                }
            }
        }
    }

    // 帧号 0 表示没发过。动画首帧与稳定姿态各占一个连续帧号
    private record Slot(Object spawn, Object meta, Object delta, int version, int spawnedAt, Motion motion,
                        CulledSlot culling) {
        private static final Slot EMPTY = new Slot(null, null, null, 1, 0, null, null);

        Slot next(Object spawnPacket, Object metaPacket, Object deltaPacket) {
            return next(spawnPacket, metaPacket, deltaPacket, null, spawnPacket == null ? null : culling);
        }

        Slot next(Object spawnPacket, Object metaPacket, Object deltaPacket, Motion motion, CulledSlot bounds) {
            int firstVersion = this.version + 1;
            int generation = this.spawn == null && spawnPacket != null ? firstVersion : spawnedAt;
            int stableVersion = firstVersion + (motion == null ? 0 : 1);
            return new Slot(spawnPacket, metaPacket, deltaPacket, stableVersion, generation, motion, bounds);
        }

        Slot settled() {
            return new Slot(spawn, meta, motion.settle(), version, spawnedAt, null, culling);
        }
    }

    public ItemDisplaySet(BlockEntity owner, int size) {
        this(owner, size, false, false);
    }

    public ItemDisplaySet(BlockEntity owner, int size, boolean cullSlots, boolean independent) {
        this.owner = owner;
        this.cullSlots = cullSlots;
        this.suspended = independent ? ConcurrentHashMap.newKeySet() : null;
        this.entityIds = new int[size];
        this.uuids = new UUID[size];
        this.removePackets = new Object[size];
        this.frame = new Slot[size];
        Arrays.fill(this.frame, Slot.EMPTY);
        IntArrayList all = new IntArrayList(size);
        for (int i = 0; i < size; i++) {
            this.entityIds[i] = EntityUtils.ENTITY_COUNTER.incrementAndGet();
            this.uuids[i] = UUID.randomUUID();
            all.add(this.entityIds[i]);
            IntArrayList single = new IntArrayList(1);
            single.add(this.entityIds[i]);
            this.removePackets[i] = ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(single);
        }
        this.removeAllPacket = ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(all);
    }

    public int size() {
        return entityIds.length;
    }

    public int id(int index) {
        return entityIds[index];
    }

    public UUID uuid(int index) {
        return uuids[index];
    }

    public void setPackets(int index, Object spawnPacket, Object metaPacket) {
        setPackets(index, spawnPacket, metaPacket, null);
    }

    public void setCulledPackets(int index, Object spawn, Object meta, AABB bounds, Object opaqueFlags) {
        Slot[] next = frame.clone();
        next[index] = next[index].next(spawn, meta, null, null, new CulledSlot(index, bounds, opaqueFlags));
        frame = next;
    }

    public void updateMetadata(int index, Object fullPacket, Object deltaPacket) {
        setPackets(index, frame[index].spawn(), fullPacket, deltaPacket);
    }

    private void setPackets(int index, Object spawnPacket, Object metaPacket, Object deltaPacket) {
        Slot[] current = frame;
        if (spawnPacket == null && current[index].spawn() == null) {
            return;
        }
        Slot[] next = current.clone();
        next[index] = current[index].next(spawnPacket, metaPacket, deltaPacket);
        this.frame = next;
    }

    // 同一帧的槽位由所属线程一次发布，观察者只能看到提交后的完整快照
    public FrameUpdate editFrame() {
        return new FrameUpdate(frame.clone());
    }

    public final class FrameUpdate {
        private Slot[] slots;

        private FrameUpdate(Slot[] slots) {
            this.slots = slots;
        }

        public void setPackets(int index, Object spawnPacket, Object fullPacket, Object deltaPacket) {
            slots[index] = slots[index].next(spawnPacket, fullPacket, deltaPacket);
        }

        public void setMotion(int index, Object spawn, Object stable, Object stableDelta,
                              Object impact, Object impactDelta, Object settle) {
            slots[index] = slots[index].next(spawn, stable, stableDelta, new Motion(impact, impactDelta, settle), null);
        }

        public void publish() {
            frame = slots;
            slots = null;
        }
    }

    public void finishMotions() {
        Slot[] current = frame;
        Slot[] next = null;
        for (int index = 0; index < current.length; index++) {
            if (current[index].motion() != null) {
                if (next == null) {
                    next = current.clone();
                }
                next[index] = current[index].settled();
            }
        }
        if (next != null) {
            frame = next;
        }
    }

    public Object spawn(int index) {
        return this.frame[index].spawn();
    }

    public void clear(int index) {
        setPackets(index, null, null);
    }

    public void clearThrough(int count) {
        Slot[] current = frame;
        Slot[] next = current.clone();
        for (int index = 0; index < count; index++) {
            if (current[index].spawn() != null) {
                next[index] = current[index].next(null, null, null);
            }
        }
        frame = next;
    }

    public void removeAll(Player player) {
        player.sendPacket(removeAllPacket, false);
    }


    // 有内容的槽整帧发出 合成一个 Bundle 客户端才会在同一帧一起应用
    public void show(Player player) {
        update(player);
    }

    // 按槽差异补包 已生成的只补元数据 重发 spawn 会让客户端重建实体丢插值
    // 帧号没变的槽一个包都不发 邻居更新会把整帧重建一遍 内容其实大多没动
    public void update(Player player) {
        update(player, null, false);
    }

    public synchronized boolean update(Player player, List<Object> leadingPackets, boolean animate) {
        return update(player, leadingPackets, animate, null);
    }

    private boolean update(Player player, List<Object> leadingPackets, boolean animate, List<Object> trailingPackets) {
        // CE 的剔除回调和烹饪更新可以来自不同线程，不能在 hide 后重新生成
        if (suspended != null ? suspended.contains(player.uuid()) : !player.isDynamicBlockEntityVisible(owner.pos)) {
            if (leadingPackets != null && !leadingPackets.isEmpty()) {
                PacketBundles.send(player, leadingPackets);
            }
            return false;
        }
        Slot[] current = this.frame;
        int[] seen = sent.get(player.uuid());
        List<Object> packets = null;
        if (leadingPackets != null && !leadingPackets.isEmpty()) {
            packets = new ArrayList<>(leadingPackets.size() + current.length);
            packets.addAll(leadingPackets);
        }
        boolean firstView = seen == null;
        boolean rayTracing = cullSlots && Config.entityCullingRayTracing() && player.enableEntityCulling();
        boolean animated = false;
        int firstRemoved = -1;
        IntArrayList removed = null;
        for (int index = 0; index < current.length; index++) {
            Slot slot = current[index];
            int previous = seen == null ? 0 : seen[index];
            boolean visible = cullSlots ? visible(player, index, slot, rayTracing) : slot.spawn() != null;
            Motion motion = slot.motion();
            if (!visible ? previous == 0 : previous == slot.version()
                    || motion != null && previous == slot.version() - 1) {
                continue;
            }
            if (!visible) {
                if (firstRemoved < 0) {
                    firstRemoved = index;
                } else {
                    if (removed == null) {
                        removed = new IntArrayList(4);
                        removed.add(entityIds[firstRemoved]);
                    }
                    removed.add(entityIds[index]);
                }
                seen[index] = 0;
                continue;
            }
            if (packets == null) {
                packets = new ArrayList<>();
            }
            if (seen == null) {
                seen = seenOf(player);
            }
            boolean newSpawn = previous < slot.spawnedAt();
            if (newSpawn) {
                if (previous != 0) {
                    packets.add(removePackets[index]);
                }
                packets.add(slot.spawn());
            }
            // 首包可以直接跳到稳定姿态。只有收到动画首帧的观众才需要回落
            boolean impact = !firstView && animate && motion != null;
            animated |= impact;
            int delivered = impact ? slot.version() - 1 : slot.version();
            int baseline = slot.version() - (motion == null ? 1 : 2);
            Object full = impact ? motion.impact() : slot.meta();
            Object delta = impact ? motion.impactDelta() : slot.delta();
            if (!newSpawn && previous == baseline && delta != null) {
                packets.add(delta);
            } else {
                packets.add(full);
                if (slot.culling() != null && !rayTracing) {
                    packets.add(slot.culling().opaqueFlags);
                }
            }
            seen[index] = delivered;
        }
        if (firstRemoved >= 0) {
            Object removal;
            if (removed == null) {
                removal = removePackets[firstRemoved];
            } else if (removed.size() == current.length) {
                removal = removeAllPacket;
            } else {
                removal = ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(removed);
            }
            if (packets == null && trailingPackets == null) {
                player.sendPacket(removal, false);
                return false;
            }
            if (packets == null) {
                packets = new ArrayList<>(1 + trailingPackets.size());
            }
            packets.add(removal);
        }
        if (packets == null) {
            PacketBundles.send(player, trailingPackets);
        } else {
            if (trailingPackets != null) {
                packets.addAll(trailingPackets);
            }
            PacketBundles.send(player, packets);
        }
        return animated;
    }

    private boolean visible(Player player, int index, Slot slot, boolean rayTracing) {
        var holder = player.getTrackedEntity(entityIds[index]);
        CulledSlot culling = rayTracing ? slot.culling() : null;
        if (holder != null && holder.cullable == culling) {
            return holder.isShown;
        }
        if (holder != null) {
            player.removeTrackedEntity(entityIds[index]);
        }
        if (culling != null) {
            player.addTrackedEntity(entityIds[index], culling);
            return false;
        }
        return slot.spawn() != null;
    }

    public synchronized void suspend(Player player, List<Object> shrink) {
        if (sent.containsKey(player.uuid()) && suspended.add(player.uuid())) {
            // 缩到零即隐藏，保留实体 ID，期间不发槽位更新
            PacketBundles.send(player, shrink);
        }
    }

    public synchronized boolean resume(Player player, List<Object> zero, List<Object> grow) {
        UUID id = player.uuid();
        boolean firstView = !sent.containsKey(id);
        boolean wasSuspended = suspended.remove(id);
        // 补齐最新内容后在同一 Bundle 恢复缩放，客户端继续用已有实体插值
        update(player, null, false, firstView ? zero : wasSuspended ? grow : null);
        return firstView;
    }

    public boolean hasActiveViewer(Player player) {
        return hasViewer(player) && (suspended == null || !suspended.contains(player.uuid()));
    }

    public boolean hasActiveViewers() {
        return suspended == null ? hasViewers() : sent.size() > suspended.size();
    }

    public boolean hasViewer(Player player) {
        return sent.containsKey(player.uuid());
    }

    public boolean hasViewers() {
        return !sent.isEmpty();
    }

    public synchronized void hideAll() {
        // 缩小期间玩家可能离开区块，按实际收到实体的观众清理
        var platform = CraftEngine.instance().platform();
        for (UUID id : sent.keySet()) {
            Player viewer = platform.getPlayer(id);
            if (viewer == null) {
                forgetViewer(id);
            } else {
                hide(viewer);
            }
        }
    }

    public synchronized void hide(Player player) {
        if (cullSlots) {
            for (int id : entityIds) {
                player.removeTrackedEntity(id);
            }
        }
        if (forgetViewer(player.uuid())) {
            removeAll(player);
        }
    }

    private boolean forgetViewer(UUID playerId) {
        if (suspended != null) {
            suspended.remove(playerId);
        }
        if (sent.remove(playerId) == null) {
            return false;
        }
        Set<ItemDisplaySet> sets = BY_PLAYER.get(playerId);
        if (sets != null) {
            sets.remove(this);
        }
        return true;
    }
}
