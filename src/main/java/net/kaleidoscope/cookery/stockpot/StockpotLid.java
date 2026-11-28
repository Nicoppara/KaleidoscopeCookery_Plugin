package net.kaleidoscope.cookery.stockpot;

import net.kaleidoscope.cookery.wok.render.ItemDisplayPackets;
import net.kaleidoscope.cookery.wok.render.ItemDisplaySet;
import net.kaleidoscope.cookery.wok.render.TrackedPlayers;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.WorldPosition;
import org.bukkit.Location;
import org.bukkit.World;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;

final class StockpotLid implements BlockEntityElement {
    private static final Key MODEL = Key.of("kaleidoscopecookery", "display/stockpot/lid");
    private static final int FRAME_TICKS = 2;
    private static final int[] LIFT = {0, 6, 10, 10, 10, 8, 3, 0};
    private static final int[] TURN = {0, 0, 0, 15, 39, 65, 85, 92};
    private static final int OPEN = LIFT.length - 1;
    private static final Map<Direction, Pose> POSES = Map.of(
            Direction.SOUTH, new Pose(0), Direction.NORTH, new Pose(180),
            Direction.EAST, new Pose(90), Direction.WEST, new Pose(-90));

    private final BlockEntity entity;
    private final ItemDisplaySet view = new ItemDisplaySet(1);
    private final Pose pose;
    private final Object spawn;
    private final Item model;
    private final Object[] fullFrames = new Object[LIFT.length];
    private final Object[] rotationFrames = new Object[LIFT.length];
    private int index;
    private int target;
    private int ticks;

    StockpotLid(BlockEntity entity, Direction facing) {
        this.entity = entity;
        pose = POSES.get(facing);
        var pos = entity.pos;
        Vector3f hinge = pose.hinge;
        var pivot = new WorldPosition(null, pos.x() + .5 + hinge.x, pos.y() + .5 + hinge.y, pos.z() + .5 + hinge.z);
        spawn = ItemDisplayPackets.at(pivot).spawn(view.id(0), view.uuid(0));
        model = Item.byId(MODEL);
    }

    void restore(boolean closed) {
        index = closed ? 0 : OPEN;
        ticks = 0;
        view.setPackets(0, spawn, full());
    }

    void move(boolean closed) {
        target = closed ? 0 : OPEN;
        nextFrame();
    }

    boolean moving() {
        return ticks > 0;
    }

    boolean advance() {
        if (ticks == 0 || --ticks > 0) {
            return false;
        }
        if (index == target) {
            return true;
        }
        nextFrame();
        return false;
    }

    private void nextFrame() {
        index += Integer.compare(target, index);
        Object delta = rotationFrames[index];
        if (delta == null) {
            delta = ItemDisplayPackets.builder().leftRotation(pose.rotations[index])
                    .interpolation(FRAME_TICKS, 0).meta(view.id(0));
            rotationFrames[index] = delta;
        }
        view.updateMetadata(0, full(), delta);
        if (view.hasViewers()) {
            if (index == target) {
                TrackedPlayers.forEach(entity, view::update);
            } else {
                var viewers = TrackedPlayers.snapshotInRange(entity, TrackedPlayers.DEFAULT_ANIM_CHUNK_RADIUS);
                for (int i = 0; i < viewers.size(); i++) {
                    view.update(viewers.get(i));
                }
            }
        }
        ticks = FRAME_TICKS;
    }

    private Object full() {
        Object packet = fullFrames[index];
        if (packet == null) {
            packet = ItemDisplayPackets.builder().leftRotation(pose.rotations[index])
                    .scale(1).itemTransform((byte) 0).item(model).meta(view.id(0));
            fullFrames[index] = packet;
        }
        return packet;
    }

    Location targetLocation() {
        var pos = entity.pos;
        World world = (World) entity.world.world().platformWorld();
        Vector3f offset = pose.openHit;
        return new Location(world, pos.x() + .5 + offset.x, pos.y() + .43, pos.z() + .5 + offset.z);
    }

    @Override
    public void show(Player player) {
        view.show(player);
    }

    @Override
    public void update(Player player) {
        view.update(player);
    }

    @Override
    public void hide(Player player) {
        view.hide(player);
    }

    private static final class Pose {
        private final Quaternionf[] rotations = new Quaternionf[LIFT.length];
        private final Vector3f hinge;
        private final Vector3f openHit;

        private Pose(int yaw) {
            Quaternionf facing = new Quaternionf().rotateY((float) Math.toRadians(yaw));
            // 盖板落在锅沿外，选区从方块边界外开始
            openHit = facing.transform(new Vector3f(.862f, 0, -.01f));
            // lid.json 的模型中心已经移到盖板右后角，物品渲染时会绕 Y 轴转半圈
            hinge = facing.transform(new Vector3f(6f / 16, -.98f / 16, -6f / 16));
            for (int i = 0; i < rotations.length; i++) {
                rotations[i] = new Quaternionf(facing).rotateY((float) Math.toRadians(TURN[i]))
                        .rotateZ((float) Math.toRadians(-LIFT[i]));
            }
        }
    }
}
