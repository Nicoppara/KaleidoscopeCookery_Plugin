package net.kaleidoscope.cookery.stockpot;

import net.kaleidoscope.cookery.render.LidSpace;
import net.kaleidoscope.cookery.render.LidAudience;
import net.kaleidoscope.cookery.wok.render.ItemDisplayPackets;
import net.kaleidoscope.cookery.wok.render.ItemDisplaySet;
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
    // 先抬盖再后移，停下时约半片盖面仍伸进锅的这一格
    private static final Tilt[] REAR = {
            new Tilt(0, 0, 0), new Tilt(5, .018f, 0), new Tilt(13, .036f, -.018f),
            new Tilt(26, .048f, -.078f), new Tilt(41, .041f, -.181f),
            new Tilt(53, .007f, -.278f), new Tilt(60, -.054f, -.319f),
            new Tilt(63, -.069f, -.32f)
    };
    // 后方靠墙时抬得更陡，整条轨迹留在锅这一格
    private static final Tilt[] UPRIGHT = {
            REAR[0], REAR[1], new Tilt(16, .028f, -.006f), new Tilt(30, .032f, -.020f),
            new Tilt(49, .022f, -.038f), new Tilt(65, -.012f, -.051f),
            new Tilt(74, -.065f, -.061f), new Tilt(77, -.080f, -.062f)
    };
    private record Tilt(int degrees, float lift, float depth) {}
    private static final int OPEN = LIFT.length - 1;
    private enum Route { RIGHT, LEFT, REAR, UPRIGHT }
    private record Frame(Quaternionf rotation, Vector3f translation) {}

    private static final Map<Direction, Pose> POSES = Map.of(
            Direction.SOUTH, new Pose(0), Direction.NORTH, new Pose(180),
            Direction.EAST, new Pose(90), Direction.WEST, new Pose(-90));

    private final BlockEntity entity;
    private final ItemDisplaySet view;
    private final LidAudience audience;
    private final Pose pose;
    private final int rightX;
    private final int rightZ;
    private final Object spawn;
    private final Item model;
    private final Object[][] fullFrames = new Object[Route.values().length][];
    private final Object[][] motionFrames = new Object[Route.values().length][];
    private Route route = Route.RIGHT;
    private int index;
    private int target;
    private int ticks;

    StockpotLid(BlockEntity entity, Direction facing) {
        view = new ItemDisplaySet(entity, 1);
        this.entity = entity;
        audience = new LidAudience(entity, view);
        pose = POSES.get(facing);
        rightX = facing.stepZ();
        rightZ = -facing.stepX();
        var pos = entity.pos;
        Vector3f hinge = pose.hinge;
        var pivot = new WorldPosition(null, pos.x() + .5 + hinge.x, pos.y() + .5 + hinge.y, pos.z() + .5 + hinge.z);
        spawn = ItemDisplayPackets.at(pivot).spawn(view.id(0), view.uuid(0));
        model = Item.byId(MODEL);
    }

    void restore(boolean closed) {
        audience.clear();
        index = target = closed ? 0 : OPEN;
        ticks = 0;
        view.setPackets(0, spawn, full());
    }

    void restoreOpen() {
        Route selected = openRoute();
        if (route != selected) {
            route = selected;
            restore(false);
            audience.send(true);
        }
    }

    void move(boolean closed) {
        if (!closed) {
            route = openRoute();
        }
        target = closed ? 0 : OPEN;
        audience.begin();
        nextFrame();
    }

    private Route openRoute() {
        if (LidSpace.sideClear(entity, rightX, rightZ)) {
            return Route.RIGHT;
        }
        if (LidSpace.sideClear(entity, -rightX, -rightZ)) {
            return Route.LEFT;
        }
        return LidSpace.sideClear(entity, rightZ, -rightX) ? Route.REAR : Route.UPRIGHT;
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
        Object[] packets = packetsFor(motionFrames);
        Object delta = packets[index];
        if (delta == null) {
            delta = transform().interpolation(FRAME_TICKS, 0).meta(view.id(0));
            packets[index] = delta;
        }
        view.updateMetadata(0, full(), delta);
        audience.send(index == target);
        ticks = FRAME_TICKS;
    }

    private Object full() {
        Object[] packets = packetsFor(fullFrames);
        Object packet = packets[index];
        if (packet == null) {
            packet = transform().scale(1).itemTransform((byte) 0).item(model).meta(view.id(0));
            packets[index] = packet;
        }
        return packet;
    }

    private Object[] packetsFor(Object[][] routes) {
        int slot = route.ordinal();
        Object[] packets = routes[slot];
        if (packets == null) {
            packets = new Object[LIFT.length];
            routes[slot] = packets;
        }
        return packets;
    }

    private ItemDisplayPackets transform() {
        Frame frame = pose.frames[route.ordinal()][index];
        var packets = ItemDisplayPackets.builder().leftRotation(frame.rotation());
        var offset = frame.translation();
        return offset == null ? packets : packets.translation(offset.x, offset.y, offset.z);
    }

    Location targetLocation() {
        var pos = entity.pos;
        World world = (World) entity.world.world().platformWorld();
        Vector3f offset = pose.hit[route.ordinal()];
        return new Location(world, pos.x() + .5 + offset.x, pos.y() + offset.y, pos.z() + .5 + offset.z);
    }

    float targetHeight() {
        return switch (route) {
            case RIGHT, LEFT -> .22f;
            case REAR, UPRIGHT -> .51f;
        };
    }

    float targetWidth() {
        return .70f;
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
    public void deactivate() {
        audience.clear();
    }

    @Override
    public void hide(Player player) {
        view.hide(player);
    }

    private static final class Pose {
        private final Frame[][] frames = new Frame[Route.values().length][LIFT.length];
        private final Vector3f hinge;
        private final Vector3f[] hit;

        private Pose(int yaw) {
            Quaternionf facing = new Quaternionf().rotateY(radians(yaw));
            // 模型原点在右后角，左右转轴共用一个展示实体
            hinge = facing.transform(new Vector3f(6f / 16, -.98f / 16, -6f / 16));
            hit = new Vector3f[]{facing.transform(new Vector3f(.862f, .43f, -.01f)),
                    facing.transform(new Vector3f(-.862f, .43f, -.01f)),
                    facing.transform(new Vector3f(0, .60f, -.36f)),
                    facing.transform(new Vector3f(0, .60f, -.23f))};
            for (int i = 0; i < LIFT.length; i++) {
                frames[Route.RIGHT.ordinal()][i] = new Frame(new Quaternionf(facing).rotateY(radians(TURN[i]))
                        .rotateZ(radians(-LIFT[i])), null);
                var left = new Quaternionf().rotateY(radians(-TURN[i])).rotateZ(radians(LIFT[i]));
                // 平移补偿左后角的旋转位移，使轴点停在原地
                var pivot = new Vector3f(-.75f, 0, 0);
                var offset = new Vector3f(pivot).sub(left.transform(pivot));
                frames[Route.LEFT.ordinal()][i] = new Frame(new Quaternionf(facing).mul(left), facing.transform(offset));
                frames[Route.REAR.ordinal()][i] = rearTilt(facing, REAR[i]);
                frames[Route.UPRIGHT.ordinal()][i] = rearTilt(facing, UPRIGHT[i]);
            }
        }

        private static Frame rearTilt(Quaternionf facing, Tilt tilt) {
            return new Frame(new Quaternionf(facing).rotateX(radians(-tilt.degrees())),
                    facing.transform(new Vector3f(0, tilt.lift(), tilt.depth())));
        }

        private static float radians(int degrees) {
            return (float) Math.toRadians(degrees);
        }
    }
}
