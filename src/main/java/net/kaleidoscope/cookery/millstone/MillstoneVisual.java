package net.kaleidoscope.cookery.millstone;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.kaleidoscope.cookery.render.TrackedPlayers;
import net.kaleidoscope.cookery.render.packet.ItemDisplayPackets;
import net.kaleidoscope.cookery.render.packet.PacketBundles;
import net.momirealms.craftengine.bukkit.entity.data.BaseEntityData;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.core.entity.furniture.element.FurnitureElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundAddEntityPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundMoveEntityPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSetEntityDataPacketProxy;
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
import java.util.UUID;
import java.util.function.IntConsumer;

final class MillstoneVisual implements FurnitureElement {
    static final int FRAME_TICKS = 3;
    private static final Key[] MODELS = {
            Key.of("kaleidoscopecookery:display/millstone/axle"),
            Key.of("kaleidoscopecookery:display/millstone/arm"),
            Key.of("kaleidoscopecookery:display/millstone/roller"),
            Key.of("minecraft:wheat")
    };
    private static final int AXLE = 0, ARM = 1, ROLLER = 2, GRAIN = 3;
    private static final float HALF_PI = (float) (Math.PI / 2);

    private final WorldPosition center;
    private final int chunkX, chunkZ;
    private final int[] displayIds = new int[MODELS.length];
    private final Object[] spawns = new Object[MODELS.length];
    private final int animalId = EntityUtils.ENTITY_COUNTER.incrementAndGet();
    private final UUID animalUuid = UUID.randomUUID();
    private final Object animalMeta = ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(animalId, List.of(
            BaseEntityData.NoGravity.createEntityData(true), BaseEntityData.Silent.createEntityData(true)));
    private final Object removeAnimal = remove(animalId);
    private final Object removeGrain;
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
            spawns[slot] = ItemDisplayPackets.at(center).spawn(displayIds[slot], UUID.randomUUID());
        }
        removeGrain = remove(displayIds[GRAIN]);
        removeAll = remove(displayIds[AXLE], displayIds[ARM], displayIds[ROLLER], displayIds[GRAIN], animalId);
        frame = new Frame(initial, false, false);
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

    synchronized void render(MillstoneTrack.Pose pose, boolean animal, boolean grain, boolean moving) {
        Frame previous = frame;
        Frame next = new Frame(pose, animal, grain);
        frame = next;
        if (viewers.isEmpty() || next.equals(previous) && moving) {
            return;
        }
        List<Object> common = null;
        for (Viewer viewer : viewers.values()) {
            if (moving && !TrackedPlayers.withinChunkRange(viewer.player, chunkX, chunkZ,
                    TrackedPlayers.DEFAULT_ANIM_CHUNK_RADIUS)) {
                continue;
            }
            if (viewer.frame.equals(previous)) {
                if (common == null) {
                    common = delta(previous, next, moving);
                }
                PacketBundles.send(viewer.player, common);
            } else {
                PacketBundles.send(viewer.player, delta(viewer.frame, next, moving));
            }
            viewer.frame = next;
        }
    }

    @Override
    public synchronized void show(Player player) {
        if (!loaded || viewers.containsKey(player.uuid())) {
            return;
        }
        List<Object> packets = new ArrayList<>(10);
        for (int slot = AXLE; slot <= ROLLER; slot++) {
            appendDisplay(packets, slot, frame.pose());
        }
        if (frame.grain()) {
            appendDisplay(packets, GRAIN, frame.pose());
        }
        if (frame.animal()) {
            appendAnimal(packets, frame.pose());
        }
        viewers.put(player.uuid(), new Viewer(player, frame));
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

    private List<Object> delta(Frame from, Frame to, boolean moving) {
        List<Object> packets = new ArrayList<>(7);
        if (!from.pose().equals(to.pose())) {
            for (int slot = AXLE; slot <= ROLLER; slot++) {
                packets.add(pose(slot, to.pose()).interpolation(moving ? FRAME_TICKS : 0, 0).meta(displayIds[slot]));
            }
        }
        if (from.animal() != to.animal()) {
            if (to.animal()) {
                appendAnimal(packets, to.pose());
            } else {
                packets.add(removeAnimal);
            }
        } else if (to.animal() && !from.pose().equals(to.pose())) {
            packets.add(moveAnimal(from.pose(), to.pose()));
        }
        if (from.grain() != to.grain()) {
            if (to.grain()) {
                appendDisplay(packets, GRAIN, to.pose());
            } else {
                packets.add(removeGrain);
            }
        }
        return packets;
    }

    private void appendDisplay(List<Object> target, int slot, MillstoneTrack.Pose pose) {
        if (models == null) {
            models = new Item[MODELS.length];
            for (int i = 0; i < MODELS.length; i++) {
                models[i] = Item.byId(MODELS[i]);
            }
        }
        Item model = models[slot];
        if (model != null && !model.isEmpty()) {
            target.add(spawns[slot]);
            target.add(pose(slot, pose).item(model).scale(slot == GRAIN ? .55f : 1f)
                    .itemTransform((byte) 8).meta(displayIds[slot]));
        }
    }

    private ItemDisplayPackets pose(int slot, MillstoneTrack.Pose frame) {
        float rotation = frame.angle() - HALF_PI;
        var builder = ItemDisplayPackets.builder();
        return switch (slot) {
            case AXLE -> builder.translation(0, .9f, 0).leftRotation(new Quaternionf().rotateY(rotation));
            case ARM -> builder.translation(0, .6f, 0).leftRotation(new Quaternionf().rotateY(rotation).rotateX(-frame.tilt()));
            case ROLLER -> {
                var offset = new Vector3f(0, 1.4f, -.5f).rotateY(rotation + (float) Math.PI);
                yield builder.translation(offset.x, offset.y, offset.z)
                        .leftRotation(new Quaternionf().rotateY(rotation).rotateZ(frame.angle() * 6f));
            }
            default -> builder.translation(.36f, .95f, .35f).rotation(0);
        };
    }

    private void appendAnimal(List<Object> packets, MillstoneTrack.Pose pose) {
        packets.add(ClientboundAddEntityPacketProxy.INSTANCE.newInstance(animalId, animalUuid,
                pose.x(), pose.y(), pose.z(), 0, pose.yaw(), Types.INSTANCE.donkey(), 0, Vec3Proxy.ZERO, pose.yaw()));
        packets.add(animalMeta);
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

    private record Frame(MillstoneTrack.Pose pose, boolean animal, boolean grain) {}

    private static final class Viewer {
        private final Player player;
        private Frame frame;

        private Viewer(Player player, Frame frame) {
            this.player = player;
            this.frame = frame;
        }
    }

    @ReflectionProxy(name = "net.minecraft.world.entity.EntityTypes")
    public interface Types {
        Types INSTANCE = ASMProxyFactory.create(Types.class);

        @FieldGetter(name = "DONKEY", isStatic = true)
        Object donkey();
    }
}
