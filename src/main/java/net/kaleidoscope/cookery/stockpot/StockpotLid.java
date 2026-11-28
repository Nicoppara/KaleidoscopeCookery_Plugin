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
    private static final int[] LIFT = {0, 11, 32, 58, 79, 91, 93};
    private static final int[] TURN = {0, 0, -3, -9, -16, -19, -20};
    private static final int OPEN = LIFT.length - 1;
    private static final Map<Direction, Pose> POSES = Map.of(
            Direction.SOUTH, new Pose(0), Direction.NORTH, new Pose(180),
            Direction.EAST, new Pose(90), Direction.WEST, new Pose(-90));

    private final BlockEntity entity;
    private final ItemDisplaySet view = new ItemDisplaySet(1);
    private final Pose pose;
    private final Object spawn;
    private final Item model;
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
        Object delta = ItemDisplayPackets.builder().leftRotation(pose.rotations[index])
                .interpolation(FRAME_TICKS, 0).meta(view.id(0));
        view.updateMetadata(0, full(), delta);
        TrackedPlayers.forEach(entity, view::update);
        ticks = FRAME_TICKS;
    }

    private Object full() {
        return ItemDisplayPackets.builder().leftRotation(pose.rotations[index])
                .scale(1).itemTransform((byte) 0).item(model).meta(view.id(0));
    }

    Location targetLocation(boolean back) {
        var pos = entity.pos;
        World world = (World) entity.world.world().platformWorld();
        Vector3f offset = back ? pose.backHit : pose.frontHit;
        return new Location(world, pos.x() + .5 + offset.x, pos.y() + .51, pos.z() + .5 + offset.z);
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
        private final Vector3f frontHit;
        private final Vector3f backHit;

        private Pose(int yaw) {
            Quaternionf facing = new Quaternionf().rotateY((float) Math.toRadians(yaw));
            frontHit = facing.transform(new Vector3f(.46f, 0, .055f));
            backHit = facing.transform(new Vector3f(.43f, 0, -.45f));
            // lid.json 的模型中心已经移到盖板右后角，物品渲染时会绕 Y 轴转半圈
            hinge = facing.transform(new Vector3f(6f / 16, -.98f / 16, -6f / 16));
            Vector3f liftAxis = new Vector3f(-.44f, 0, -.898f).normalize();
            for (int i = 0; i < rotations.length; i++) {
                rotations[i] = new Quaternionf(facing).rotateY((float) Math.toRadians(TURN[i]))
                        .rotateAxis((float) Math.toRadians(LIFT[i]), liftAxis.x, liftAxis.y, liftAxis.z);
            }
        }
    }
}
