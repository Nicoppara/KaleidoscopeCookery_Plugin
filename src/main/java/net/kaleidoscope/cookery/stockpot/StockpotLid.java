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
    private static final int[] ANGLES = {0, 12, 31, 55, 78, 96, 106};
    private static final int OPEN = ANGLES.length - 1;
    private static final Map<Direction, Pose> POSES = Map.of(
            Direction.SOUTH, new Pose(0, 1, 0), Direction.NORTH, new Pose(180, -1, 0),
            Direction.EAST, new Pose(90, 0, -1), Direction.WEST, new Pose(-90, 0, 1));

    private final BlockEntity entity;
    private final ItemDisplaySet view = new ItemDisplaySet(1);
    private final Pose pose;
    private final WorldPosition center;
    private Item model;
    private int index;
    private int target;
    private int ticks;

    StockpotLid(BlockEntity entity, Direction facing) {
        this.entity = entity;
        pose = POSES.get(facing);
        var pos = entity.pos;
        center = new WorldPosition(null, pos.x() + .5, pos.y() + .5, pos.z() + .5);
    }

    void restore(boolean closed) {
        ticks = 0;
        if (closed) {
            index = 0;
            view.clear(0);
            model = null;
        } else {
            showAt(OPEN);
        }
    }

    void open() {
        showAt(0);
        flush();
        target = OPEN;
        ticks = FRAME_TICKS;
    }

    void close() {
        target = 0;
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

    void finishClose() {
        restore(true);
        flush();
    }

    private void showAt(int index) {
        this.index = index;
        model = Item.byId(MODEL);
        Object spawn = ItemDisplayPackets.at(center).spawn(view.id(0), view.uuid(0));
        view.setPackets(0, spawn, full());
    }

    private void nextFrame() {
        index += Integer.compare(target, index);
        Object delta = transform().interpolation(FRAME_TICKS, 0).meta(view.id(0));
        view.updateMetadata(0, full(), delta);
        flush();
        ticks = FRAME_TICKS;
    }

    private void flush() {
        TrackedPlayers.forEach(entity, view::update);
    }

    private ItemDisplayPackets transform() {
        Frame frame = pose.frames[index];
        Vector3f offset = frame.offset;
        return ItemDisplayPackets.builder().leftRotation(frame.rotation).translation(offset.x, offset.y, offset.z);
    }

    private Object full() {
        return transform().scale(1).itemTransform((byte) 0).item(model).meta(view.id(0));
    }

    Location targetLocation(boolean lid) {
        var pos = entity.pos;
        World world = (World) entity.world.world().platformWorld();
        return lid ? new Location(world, pos.x() + .5 + pose.x * .499, pos.y() + .44, pos.z() + .5 + pose.z * .499)
                : new Location(world, pos.x() + .5, pos.y() + .43, pos.z() + .5);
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

    private record Frame(Quaternionf rotation, Vector3f offset) {}

    private record Pose(int x, int z, Frame[] frames) {
        Pose(int yaw, int x, int z) {
            this(x, z, frames(yaw));
        }

        private static Frame[] frames(int yaw) {
            Quaternionf facing = new Quaternionf().rotateY((float) Math.toRadians(yaw));
            // ItemDisplayRenderer 会绕 Y 轴转半圈，铰链取渲染坐标的右侧锅沿
            Vector3f hinge = new Vector3f(6f / 16, -1f / 16, 0);
            Frame[] result = new Frame[ANGLES.length];
            for (int i = 0; i < result.length; i++) {
                Quaternionf tilt = new Quaternionf().rotateZ((float) Math.toRadians(-ANGLES[i]));
                Vector3f offset = facing.transform(new Vector3f(hinge).sub(tilt.transform(new Vector3f(hinge))));
                result[i] = new Frame(new Quaternionf(facing).mul(tilt), offset);
            }
            return result;
        }
    }
}
