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

import java.util.Map;

final class StockpotLid implements BlockEntityElement {
    private static final Key MODEL = Key.of("kaleidoscopecookery", "display/stockpot/lid");
    private static final int FRAME_TICKS = 3;
    private static final float HINGE_Y = 7f / 16;
    private static final int[] ANGLES = {0, 15, 49, 85, 106};
    private static final int OPEN_FRAME = ANGLES.length - 1;
    private static final Map<Direction, Pose> POSES = Map.of(
            Direction.SOUTH, new Pose(0, 1, 0), Direction.NORTH, new Pose(180, -1, 0),
            Direction.EAST, new Pose(90, 0, -1), Direction.WEST, new Pose(-90, 0, 1));

    private final BlockEntity entity;
    private final ItemDisplaySet view = new ItemDisplaySet(1);
    private final Pose pose;
    private Item model;
    private int frame;
    private int target;
    private int ticks;

    StockpotLid(BlockEntity entity, Direction facing) {
        this.entity = entity;
        this.pose = POSES.get(facing);
    }

    void restore(boolean open) {
        frame = open ? OPEN_FRAME : 0;
        target = frame;
        ticks = 0;
        model = Item.byId(MODEL);
        var pos = entity.pos;
        var hinge = new WorldPosition(null, pos.x() + .5 + pose.x * .375, pos.y() + HINGE_Y,
                pos.z() + .5 + pose.z * .375);
        Object spawn = ItemDisplayPackets.at(hinge).spawn(view.id(0), view.uuid(0));
        view.setPackets(0, spawn, full());
    }

    void start(boolean open) {
        target = open ? OPEN_FRAME : 0;
        sendFrame();
    }

    boolean moving() {
        return ticks > 0;
    }

    boolean advance() {
        if (ticks == 0 || --ticks > 0) {
            return false;
        }
        if (frame == target) {
            return true;
        }
        sendFrame();
        return false;
    }

    private void sendFrame() {
        frame += Integer.compare(target, frame);
        Object delta = rotation().interpolation(FRAME_TICKS, 0).meta(view.id(0));
        view.updateMetadata(0, full(), delta);
        TrackedPlayers.forEach(entity, view::update);
        ticks = FRAME_TICKS;
    }

    private ItemDisplayPackets rotation() {
        return ItemDisplayPackets.builder().leftRotation(pose.rotations[frame]);
    }

    private Object full() {
        return rotation().item(model).meta(view.id(0));
    }

    Location hitLocation() {
        var pos = entity.pos;
        World world = (World) entity.world.world().platformWorld();
        return new Location(world, pos.x() + .5 + pose.x * .499, pos.y() + .46,
                pos.z() + .5 + pose.z * .499);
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

    private record Pose(int x, int z, Quaternionf[] rotations) {
        Pose(int yaw, int x, int z) {
            this(x, z, rotations(yaw));
        }

        private static Quaternionf[] rotations(int yaw) {
            var frames = new Quaternionf[ANGLES.length];
            for (int i = 0; i < frames.length; i++) {
                frames[i] = new Quaternionf().rotateY((float) Math.toRadians(yaw))
                        .rotateZ((float) Math.toRadians(-ANGLES[i]));
            }
            return frames;
        }
    }
}
