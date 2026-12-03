package net.kaleidoscope.cookery.millstone;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.kaleidoscope.cookery.render.TrackedPlayers;
import net.kaleidoscope.cookery.render.packet.ItemDisplayPackets;
import net.kaleidoscope.cookery.render.packet.PacketBundles;
import net.momirealms.craftengine.bukkit.entity.data.BaseEntityData;
import net.momirealms.craftengine.bukkit.entity.data.DisplayData;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.core.entity.furniture.element.FurnitureElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundAddEntityPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundMoveEntityPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSetEntityDataPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.syncher.SynchedEntityDataProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.PositionPathProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.function.IntConsumer;

final class MillstoneVisual implements FurnitureElement {
    static final int FRAME_TICKS = 3;
    private static final Object ANIMATION_DURATION = DisplayData.TransformationInterpolationDuration.createEntityData(FRAME_TICKS);
    private static final Object SNAP_DURATION = DisplayData.TransformationInterpolationDuration.createEntityData(0);
    private static final Object INTERPOLATION_START = DisplayData.TransformationInterpolationDelay.createEntityData(0);
    private static final List<Object> ANIMAL_METADATA = List.of(
            BaseEntityData.NoGravity.createEntityData(true), BaseEntityData.Silent.createEntityData(true));
    private static final Key[] MODELS = {
            Key.of("kaleidoscopecookery:display/millstone/axle"),
            Key.of("kaleidoscopecookery:display/millstone/arm"),
            Key.of("kaleidoscopecookery:display/millstone/roller")
    };
    private static final int AXLE = 0, ARM = 1, ROLLER = 2, GRAIN = MODELS.length;
    private static final int DISPLAY_COUNT = GRAIN + MillstoneBatches.POSITIONS;
    private static final float HALF_PI = (float) (Math.PI / 2);

    private final WorldPosition center;
    private final int chunkX, chunkZ;
    private final int[] displayIds = new int[DISPLAY_COUNT];
    private final Object[] spawns = new Object[DISPLAY_COUNT];
    private final ItemDisplayPackets[] grainPoses = new ItemDisplayPackets[MillstoneBatches.POSITIONS];
    private final int animalId = EntityUtils.ENTITY_COUNTER.incrementAndGet();
    private final UUID animalUuid = UUID.randomUUID();
    private Object animalMeta;
    private MillstoneAnimal metadataAnimal;
    private boolean metadataChest;
    private Object chestMeta;
    private final Object removeAnimal = remove(animalId);
    private final Object removeAll;
    private final Map<UUID, Viewer> viewers = new HashMap<>();
    private Item[] models;
    private Frame frame;
    private boolean loaded = true;

    MillstoneVisual(WorldPosition center, MillstoneTrack.Pose initial) {
        this.center = center;
        chunkX = ((int) Math.floor(center.x)) >> 4;
        chunkZ = ((int) Math.floor(center.z)) >> 4;
        for (int slot = 0; slot < displayIds.length; slot++) {
            displayIds[slot] = EntityUtils.ENTITY_COUNTER.incrementAndGet();
            if (slot < GRAIN) spawns[slot] = ItemDisplayPackets.at(center).spawn(displayIds[slot], UUID.randomUUID());
        }
        var ids = new IntArrayList(displayIds);
        ids.add(animalId);
        removeAll = ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(ids);
        frame = new Frame(initial, null, false, MillstoneBatches.EMPTY_VIEW);
    }

    int animalId() {
        return animalId;
    }

    synchronized MillstoneTrack.Pose animalPose(UUID player) {
        var viewer = viewers.get(player);
        return viewer == null || viewer.frame.animal() == null ? null : viewer.frame.pose();
    }

    synchronized void open() {
        loaded = true;
    }

    synchronized void close() {
        loaded = false;
        viewers.values().forEach(viewer -> viewer.player.sendPacket(removeAll, false));
        viewers.clear();
        models = null;
    }

    synchronized void render(MillstoneTrack.Pose pose, MillstoneAnimal animal, boolean chest, Item[] grains,
                             boolean moving, MillstoneBatches.Batch grinding, int frames, Object sound) {
        Frame previous = frame;
        Frame next = new Frame(pose, animal, chest, grains);
        frame = next;
        if (viewers.isEmpty() || moving && next.equals(previous) && grinding == null) return;

        Object common = null;
        Object distant = null;
        List<Object> effects = null;
        boolean commonBuilt = false;
        Frame distantFrom = null;
        boolean distantDurationChanged = false;
        for (Viewer viewer : viewers.values()) {
            boolean near = TrackedPlayers.withinChunkRange(viewer.player, chunkX, chunkZ, TrackedPlayers.DEFAULT_ANIM_CHUNK_RADIUS);
            if (moving && !near) continue;
            if (near && effects == null && (grinding != null || sound != null)) {
                effects = new ArrayList<>(2);
                if (grinding != null) MillstoneEffects.appendGrinding(effects, center, pose, grinding, frames);
                if (sound != null) effects.add(MillstoneEffects.soundPacket(center, sound, 1.05f));
            }
            int duration = near ? FRAME_TICKS : 0;
            boolean durationChanged = viewer.interpolation != duration;
            Object durationData = durationChanged ? interpolationDuration(duration) : null;
            Object packet;
            if (near && !durationChanged && viewer.frame.equals(previous)) {
                if (!commonBuilt) common = wire(delta(previous, next, null), effects);
                commonBuilt = true;
                packet = common;
            } else if (!near && distantFrom == null) {
                distantFrom = viewer.frame;
                distantDurationChanged = durationChanged;
                distant = wire(delta(distantFrom, next, durationData), null);
                packet = distant;
            } else if (!near && durationChanged == distantDurationChanged && viewer.frame.equals(distantFrom)) {
                packet = distant;
            } else {
                packet = wire(delta(viewer.frame, next, durationData), near ? effects : null);
            }
            if (packet != null) viewer.player.sendPacket(packet, false);
            if (durationChanged && assemblyChanged(viewer.frame.pose(), next.pose())) viewer.interpolation = duration;
            viewer.frame = next;
        }
    }

    private static Object wire(List<Object> packets, List<Object> effects) {
        if (effects != null) packets.addAll(effects);
        return switch (packets.size()) {
            case 0 -> null;
            case 1 -> packets.getFirst();
            default -> PacketBundles.of(packets);
        };
    }

    @Override
    public synchronized void show(Player player) {
        if (!loaded || viewers.containsKey(player.uuid())) {
            return;
        }
        int duration = TrackedPlayers.withinChunkRange(player, chunkX, chunkZ, TrackedPlayers.DEFAULT_ANIM_CHUNK_RADIUS)
                ? FRAME_TICKS : 0;
        List<Object> packets = new ArrayList<>(10);
        for (int slot = AXLE; slot <= ROLLER; slot++) {
            appendDisplay(packets, slot, frame, duration);
        }
        for (int i = 0; i < frame.grains().length; i++) {
            Item grain = frame.grains()[i];
            if (grain == null) break;
            appendGrain(packets, i, grain, true);
        }
        if (frame.animal() != null) {
            appendAnimal(packets, frame);
        }
        viewers.put(player.uuid(), new Viewer(player, frame, duration));
        PacketBundles.send(player, packets);
    }

    @Override
    public synchronized void hide(Player player) {
        if (viewers.remove(player.uuid()) != null) {
            player.sendPacket(removeAll, false);
        }
    }

    @Override
    public void update(Player player) {}

    @Override
    public void gatherInteractableEntityId(IntConsumer collector) {}

    private static boolean assemblyChanged(MillstoneTrack.Pose from, MillstoneTrack.Pose to) {
        return from.angle() != to.angle() || from.tilt() != to.tilt();
    }

    private static Object interpolationDuration(int duration) {
        return duration == 0 ? SNAP_DURATION : ANIMATION_DURATION;
    }

    private static Object animated(ItemDisplayPackets transform, int id, Object duration) {
        // 每帧重置插值起点，时长只在切换时补发
        if (duration != null) transform.data().add(duration);
        transform.data().add(INTERPOLATION_START);
        return transform.meta(id);
    }

    private List<Object> delta(Frame from, Frame to, Object duration) {
        List<Object> packets = new ArrayList<>(7);
        var oldPose = from.pose();
        var nextPose = to.pose();
        if (assemblyChanged(oldPose, nextPose)) {
            var rotation = assemblyRotation(nextPose);
            var arm = ItemDisplayPackets.builder().leftRotation(rotation);
            if (oldPose.tilt() != nextPose.tilt()) arm.scale(1, 1, MillstoneArm.lengthScale(nextPose.tilt()));
            packets.add(animated(arm, displayIds[ARM], duration));
            packets.add(animated(rollerPose(nextPose, rotation), displayIds[ROLLER], duration));
        }
        if (from.animal() != to.animal()) {
            if (from.animal() != null) packets.add(removeAnimal);
            if (to.animal() != null) appendAnimal(packets, to);
        } else if (to.animal() != null) {
            if (!from.pose().equals(to.pose())) packets.add(moveAnimal(from.pose(), to.pose()));
            if (to.chest() && !from.chest()) packets.add(chest());
        }
        if (from.grains() != to.grains()) {
            IntArrayList removed = null;
            for (int i = 0; i < to.grains().length; i++) {
                Item old = from.grains()[i], grain = to.grains()[i];
                if (old == grain) continue;
                if (grain == null) {
                    if (removed == null) removed = new IntArrayList();
                    removed.add(displayIds[GRAIN + i]);
                } else {
                    appendGrain(packets, i, grain, old == null);
                }
            }
            if (removed != null) packets.add(ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(removed));
        }
        return packets;
    }

    private void appendDisplay(List<Object> target, int slot, Frame frame, int duration) {
        if (models == null) {
            models = new Item[MODELS.length];
            for (int i = 0; i < MODELS.length; i++) {
                models[i] = Item.byId(MODELS[i]);
            }
        }
        Item model = models[slot];
        if (model == null || model.isEmpty()) return;
        target.add(spawns[slot]);
        var meta = switch (slot) {
            case AXLE -> ItemDisplayPackets.builder().translation(0, .9f, 0);
            case ARM -> armPose(assemblyRotation(frame.pose())).scale(1, 1, MillstoneArm.lengthScale(frame.pose().tilt()));
            default -> rollerPose(frame.pose(), assemblyRotation(frame.pose()));
        };
        if (slot != AXLE) meta.data().add(interpolationDuration(duration));
        target.add(meta.item(model).itemTransform((byte) 8).meta(displayIds[slot]));
    }

    private void appendGrain(List<Object> packets, int index, Item grain, boolean spawn) {
        int slot = GRAIN + index;
        var meta = ItemDisplayPackets.builder();
        if (spawn) {
            if (spawns[slot] == null) {
                spawns[slot] = ItemDisplayPackets.at(center).spawn(displayIds[slot], UUID.randomUUID());
                grainPoses[index] = grainPose(index);
            }
            packets.add(spawns[slot]);
            meta.data().addAll(grainPoses[index].data());
        }
        packets.add(meta.item(grain).meta(displayIds[slot]));
    }

    private ItemDisplayPackets grainPose(int index) {
        // 固定每处的随机角，换观众或重新加载也保持同一姿态
        long block = BlockPos.asLong((int) Math.floor(center.x), (int) Math.floor(center.y), (int) Math.floor(center.z));
        var random = new SplittableRandom(block + index);
        float angle = (float) Math.toRadians(center.yRot() + index * 45 + random.nextInt(15) - 7);
        float yaw = angle + (float) Math.toRadians(random.nextInt(20));
        float pitch = (float) Math.toRadians(-80 - random.nextInt(20));
        float radius = (index & 1) == 0 ? .76f : .93f;
        return ItemDisplayPackets.builder()
                .translation((float) Math.sin(angle) * radius, .97f, (float) Math.cos(angle) * radius)
                .leftRotation(new Quaternionf().rotateY(yaw).rotateX(pitch))
                .scale(.65f).itemTransform((byte) 8);
    }

    private static Quaternionf assemblyRotation(MillstoneTrack.Pose pose) {
        return new Quaternionf().rotateY(pose.angle() - HALF_PI).rotateX(-pose.tilt());
    }

    private static ItemDisplayPackets armPose(Quaternionf rotation) {
        return ItemDisplayPackets.builder().translation(0, MillstoneArm.JOINT_Y, 0).leftRotation(rotation);
    }

    private static ItemDisplayPackets rollerPose(MillstoneTrack.Pose pose, Quaternionf rotation) {
        // 磨石跟随木架绕磨心俯仰，滚动只叠加在自身轴上
        var offset = new Vector3f(0, 1.34f - MillstoneArm.JOINT_Y,
                .5f * MillstoneArm.lengthScale(pose.tilt())).rotate(rotation);
        return ItemDisplayPackets.builder().translation(offset.x, offset.y + MillstoneArm.JOINT_Y, offset.z)
                .leftRotation(new Quaternionf(rotation).rotateZ(pose.angle() * 6f));
    }

    private void appendAnimal(List<Object> packets, Frame frame) {
        var pose = frame.pose();
        packets.add(ClientboundAddEntityPacketProxy.INSTANCE.newInstance(animalId, animalUuid,
                pose.x(), pose.y(), pose.z(), 0, pose.yaw(), frame.animal().entityType(), 0, Vec3Proxy.ZERO, pose.yaw()));
        if (metadataAnimal != frame.animal() || metadataChest != frame.chest()) {
            var initial = frame.animal().initialMetadata();
            List<Object> data = ANIMAL_METADATA;
            if (!initial.isEmpty() || frame.chest()) {
                data = new ArrayList<>(ANIMAL_METADATA.size() + initial.size() + (frame.chest() ? 1 : 0));
                data.addAll(ANIMAL_METADATA);
                data.addAll(initial);
                if (frame.chest()) data.add(Chest.ATTACHED);
            }
            animalMeta = ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(animalId, data);
            metadataAnimal = frame.animal();
            metadataChest = frame.chest();
        }
        packets.add(animalMeta);
    }

    private Object chest() {
        if (chestMeta == null) {
            chestMeta = ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(animalId, List.of(Chest.ATTACHED));
        }
        return chestMeta;
    }

    private Object moveAnimal(MillstoneTrack.Pose from, MillstoneTrack.Pose to) {
        long dx = encode(to.x()) - encode(from.x());
        long dy = encode(to.y()) - encode(from.y());
        long dz = encode(to.z()) - encode(from.z());
        if (Math.abs(dx) <= Short.MAX_VALUE && Math.abs(dy) <= Short.MAX_VALUE && Math.abs(dz) <= Short.MAX_VALUE) {
            return ClientboundMoveEntityPacketProxy.PosRotProxy.INSTANCE.newInstance(animalId, (short) dx, (short) dy, (short) dz,
                    (byte) Math.floor(to.yaw() * 256f / 360f), (byte) 0, true);
        }
        return ClientboundEntityPositionSyncPacketProxy.INSTANCE.newInstance(animalId, PositionPathProxy.INSTANCE.of(
                Vec3Proxy.INSTANCE.newInstance(to.x(), to.y(), to.z())), to.yaw(), 0, true);
    }

    private static long encode(double coordinate) {
        return Math.round(coordinate * 4096);
    }

    private static Object remove(int... ids) {
        return ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(new IntArrayList(ids));
    }

    private record Frame(MillstoneTrack.Pose pose, MillstoneAnimal animal, boolean chest, Item[] grains) {}

    private static final class Viewer {
        private final Player player;
        private Frame frame;
        private int interpolation;

        private Viewer(Player player, Frame frame, int interpolation) {
            this.player = player;
            this.frame = frame;
            this.interpolation = interpolation;
        }
    }

    @ReflectionProxy(name = "net.minecraft.world.entity.animal.equine.AbstractChestedHorse")
    public interface Chest {
        Chest INSTANCE = ASMProxyFactory.create(Chest.class);
        Object ATTACHED = SynchedEntityDataProxy.DataValueProxy.INSTANCE.create(INSTANCE.chest(), true);

        @FieldGetter(name = "DATA_ID_CHEST", isStatic = true)
        Object chest();
    }
}
