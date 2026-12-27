package com.dirges.kaleidoscope.runtime.block.entity.render;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.momirealms.craftengine.bukkit.entity.data.DisplayData;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.*;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import org.bukkit.plugin.Plugin;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** CE owns tracking; block owners publish immutable frames and viewers only receive cached packets. */
public final class ItemDisplaySlots implements BlockEntityElement, net.momirealms.craftengine.core.entity.furniture.element.FurnitureElement {
    @Override public void gatherInteractableEntityId(java.util.function.IntConsumer collector) { }
    public record Appearance(Item item, Vector3f scale, Quaternionf rotation, byte context, int brightness) {
        public Appearance { scale = new Vector3f(scale); rotation = new Quaternionf(rotation); }
        boolean sameModel(Appearance other) {return Objects.equals(item,other.item)&&scale.equals(other.scale)&&context==other.context&&brightness==other.brightness;}
    }
    public record Draw(Appearance appearance, Vector3f translation) {
        public Draw { translation = new Vector3f(translation); }
    }
    record Slot(Draw draw, Object spawn, Object full, Object motion, long version, long appearanceVersion, long fullVersion) { }
    record Viewer(Player player, long[] frames, long[] appearances) {
        Viewer expanded(int size){return size<=frames.length?this:new Viewer(player,Arrays.copyOf(frames,size),Arrays.copyOf(appearances,size));}
    }
    private static final Map<UUID, Set<ItemDisplaySlots>> BY_PLAYER = new ConcurrentHashMap<>();
    private static final Map<Plugin, Set<ItemDisplaySlots>> BY_OWNER = new ConcurrentHashMap<>();
    private final Plugin owner;
    private final BlockPos pos;
    private DisplayCapacity.State capacity;
    private volatile boolean active;
    private final Map<UUID, Viewer> viewers = new ConcurrentHashMap<>();
    private volatile Slot[] frame;
    private final int interpolationTicks;
    private final float viewRange;

    public ItemDisplaySlots(Plugin owner, BlockPos pos, int size) {
        this(owner,pos,size,3);
    }
    public ItemDisplaySlots(Plugin owner, BlockPos pos, int size,int interpolationTicks) {
        this(owner,pos,size,interpolationTicks,1f);
    }
    public ItemDisplaySlots(Plugin owner,BlockPos pos,int size,int interpolationTicks,float viewRange) {
        if(interpolationTicks<0||interpolationTicks>60)throw new IllegalArgumentException("Invalid display interpolation duration");
        if(!Float.isFinite(viewRange)||viewRange<=0||viewRange>16)throw new IllegalArgumentException("Invalid display view range");
        this.viewRange=viewRange;
        this.interpolationTicks=interpolationTicks;
        this.owner = owner; this.pos = pos;
        capacity=DisplayCapacity.grow(null,size,EntityUtils.ENTITY_COUNTER::incrementAndGet,ItemDisplaySlots::removal);
        frame=new Slot[size];
        activate();
    }
    private static Object removal(int[] ids){return ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(new IntArrayList(ids));}
    private void ensureCapacity(int size) {
        if(size<=capacity.ids().length)return;
        var expanded=DisplayCapacity.grow(capacity,size,EntityUtils.ENTITY_COUNTER::incrementAndGet,ItemDisplaySlots::removal);
        if(expanded==capacity)return;
        Slot[] next=Arrays.copyOf(frame,expanded.ids().length);
        capacity=expanded;frame=next;
        viewers.replaceAll((id,viewer)->viewer.expanded(expanded.ids().length));
    }
    public boolean hasViewers() { return !viewers.isEmpty(); }
    private Object spawn(int index) {
        return ClientboundAddEntityPacketProxy.INSTANCE.newInstance(capacity.ids()[index], capacity.uuids()[index], pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5,
                0, 0, EntityTypesProxy.ITEM_DISPLAY, 0, Vec3Proxy.ZERO, 0);
    }
    private Object metadata(int index, Draw draw, boolean full) {
        List<Object> data = new ArrayList<>();
        if (full) {
            Appearance appearance = draw.appearance;
            if(viewRange!=1f)DisplayData.ItemDisplayData.ViewRange.addEntityData(viewRange,data);
            DisplayData.ItemDisplayData.ItemStack.addEntityData(appearance.item.minecraftItem(), data);
            DisplayData.ItemDisplayData.Scale.addEntityData(appearance.scale, data);
            DisplayData.ItemDisplayData.ItemTransform.addEntityData(appearance.context, data);
            DisplayData.ItemDisplayData.BrightnessOverride.addEntityData(appearance.brightness, data);
        }
        DisplayData.ItemDisplayData.LeftRotation.addEntityData(draw.appearance.rotation, data);
        DisplayData.ItemDisplayData.Translation.addEntityData(draw.translation, data);
        DisplayData.ItemDisplayData.TransformationInterpolationDuration.addEntityData(interpolationTicks, data);
        DisplayData.ItemDisplayData.TransformationInterpolationDelay.addEntityData(0, data);
        return ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(capacity.ids()[index], data);
    }
    public synchronized void publish(List<Draw> draws) {
        // Most refreshes repeat the last frame. Do not allocate a new array or visit viewers.
        int first = 0;
        while(first < frame.length) {
            var old = frame[first];
            var draw = first < draws.size() ? draws.get(first) : null;
            if(!java.util.Objects.equals(old==null?null:old.draw,draw))break;
            first++;
        }
        if(first == frame.length && draws.size() <= first)return;
        ensureCapacity(draws.size());
        Slot[] previous = frame, next = new Slot[capacity.ids().length];
        for (int i = 0; i < next.length; i++) {
            Draw draw = i < draws.size() ? draws.get(i) : null;
            Slot old = previous[i];
            if (draw == null) { if (old != null) capacity.generations()[i]++; continue; }
            if (old != null && old.draw.equals(draw)) { next[i] = old; continue; }
            long version = ++capacity.generations()[i];
            boolean modelChanged=old==null||!old.draw.appearance.sameModel(draw.appearance);
            long appearance = modelChanged ? ++capacity.appearances()[i] : capacity.appearances()[i];
            next[i] = new Slot(draw, old == null ? spawn(i) : old.spawn,modelChanged?metadata(i,draw,true):old.full,
                    modelChanged?null:metadata(i,draw,false),version,appearance,modelChanged?version:old.fullVersion);
        }
        frame = next;
        for (UUID id : viewers.keySet()) viewers.computeIfPresent(id, (key, viewer) -> { send(viewer, false); return viewer; });
    }
    private void send(Viewer viewer, boolean force) {
        Slot[] current = frame;
        List<Object> packets = null;
        for (int i = 0; i < current.length; i++) {
            Slot slot = current[i];
            if (slot == null) {
                if (viewer.frames[i] != 0) {
                    if(packets==null)packets=new ArrayList<>();
                    packets.add(capacity.remove()[i]);
                }
                viewer.frames[i] = viewer.appearances[i] = 0;
            } else if (force || viewer.frames[i] != slot.version) {
                if(packets==null)packets=new ArrayList<>();
                boolean spawned = force || viewer.frames[i] == 0;
                if (spawned) packets.add(slot.spawn);
                appendFrame(packets,slot,spawned||viewer.appearances[i]!=slot.appearanceVersion);
                viewer.frames[i] = slot.version; viewer.appearances[i] = slot.appearanceVersion;
            }
        }
        if (packets!=null&&!packets.isEmpty()) viewer.player.sendPackets(packets, false);
    }
    static void appendFrame(List<Object> packets,Slot slot,boolean full) {
        if(full||slot.motion==null)packets.add(slot.full);
        if(slot.motion!=null&&(!full||slot.fullVersion!=slot.version))packets.add(slot.motion);
    }
    @Override public synchronized void show(Player player) {
        if (!active || !owner.isEnabled()) return;
        viewers.compute(player.uuid(), (id, ignored) -> {
            Viewer viewer = new Viewer(player, new long[capacity.ids().length], new long[capacity.ids().length]);
            send(viewer, true); BY_PLAYER.computeIfAbsent(id, key -> ConcurrentHashMap.newKeySet()).add(this); return viewer;
        });
    }
    public synchronized void showIfAbsent(Player player) {Viewer viewer=viewers.get(player.uuid());if(viewer==null||viewer.player!=player)show(player);}
    @Override public synchronized void update(Player player) { viewers.computeIfPresent(player.uuid(), (id, viewer) -> { if (viewer.player == player) send(viewer, false); return viewer; }); }
    private void forgetReverse(UUID id) {
        BY_PLAYER.computeIfPresent(id, (key, sets) -> { sets.remove(this); return sets.isEmpty() ? null : sets; });
    }
    private void removeVisible(Viewer viewer) {
        for (long version : viewer.frames) if (version != 0) {
            viewer.player.sendPacket(capacity.removeAll(),false);
            return;
        }
    }
    @Override public synchronized void hide(Player player) {
        viewers.computeIfPresent(player.uuid(), (id, viewer) -> {
            if (viewer.player != player) return viewer;
            removeVisible(viewer); forgetReverse(id); return null;
        });
    }
    @Override public synchronized void activate() {
        if (!owner.isEnabled()) return;
        active = true; BY_OWNER.computeIfAbsent(owner, key -> ConcurrentHashMap.newKeySet()).add(this);
    }
    @Override public synchronized void deactivate() {
        active = false;
        for (UUID id : viewers.keySet()) {
            viewers.computeIfPresent(id, (key, viewer) -> { removeVisible(viewer); forgetReverse(id); return null; });
        }
        BY_OWNER.computeIfPresent(owner, (key, sets) -> { sets.remove(this); return sets.isEmpty() ? null : sets; });
    }
    public static void forget(UUID id, org.bukkit.entity.Player session) {
        Set<ItemDisplaySlots> slots = BY_PLAYER.get(id);
        if (slots != null) new ArrayList<>(slots).forEach(value -> value.viewers.computeIfPresent(id, (key, viewer) -> {
            if (viewer.player.platformPlayer() != session) return viewer;
            value.forgetReverse(id); return null;
        }));
    }
    public static void close(Plugin owner) {
        Set<ItemDisplaySlots> slots = BY_OWNER.remove(owner);
        if (slots != null) new ArrayList<>(slots).forEach(ItemDisplaySlots::deactivate);
    }
}
