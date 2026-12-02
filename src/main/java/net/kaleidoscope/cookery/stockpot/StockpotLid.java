package net.kaleidoscope.cookery.stockpot;

import net.kaleidoscope.cookery.render.LidAudience;
import net.kaleidoscope.cookery.render.packet.ItemDisplayPackets;
import net.kaleidoscope.cookery.render.packet.ItemDisplaySet;
import net.kaleidoscope.cookery.world.LidSpace;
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
    // lid.json 的板身为 12×1.98×12 像素；body.json 的后缘外侧为 1/16，顶部为 7/16
    private static final float CLOSED_HEIGHT = 7.02f / 16;
    private static final float CLOSED_REAR = -6f / 16;
    private static final float RIM_HEIGHT = 7f / 16;
    private static final float RIM_REAR = -7f / 16;
    private static final float FLOOR = .002f;
    private static final Tilt CLOSED = new Tilt(0, CLOSED_HEIGHT, CLOSED_REAR, 1);
    private static final Tilt FIRST = new Tilt(8, .466f, CLOSED_REAR, 1);
    private static final Tilt[] REAR = {
            CLOSED, FIRST, new Tilt(19, .512f, -.407f, 1), new Tilt(34, .530f, -.490f, 1),
            new Tilt(61, .458f, -.540f, 1), new Tilt(77, .292f, -.541f, 1),
            new Tilt(87, .094f, -.526f, 1), new Tilt(90, FLOOR, -.52f, 1)
    };
    // 后墙与锅沿只留 1 像素，靠墙时沿厚度轴收薄，盖面的高和宽保留
    private static final Tilt[] UPRIGHT = {
            CLOSED, FIRST, new Tilt(21, .487f, -.386f, .89f), new Tilt(43, .486f, -.402f, .59f),
            new Tilt(73, .474f, -.451f, .30f), againstRim(83, .338f, .26f, .007f),
            againstRim(87, .118f, .25f, .004f), new Tilt(90, FLOOR, RIM_REAR, .25f)
    };
    private record Tilt(int degrees, float height, float rear, float thickness) {}

    private static Tilt againstRim(int degrees, float height, float thickness, float gap) {
        // 盖面上升到锅沿高度时，盖内侧刚好贴到锅沿外侧
        float rear = RIM_REAR - (RIM_HEIGHT - height) / (float) Math.tan(Math.toRadians(degrees)) - gap;
        return new Tilt(degrees, height, rear, thickness);
    }
    private static final int OPEN = LIFT.length - 1;
    private enum Route { RIGHT, LEFT, REAR, UPRIGHT }
    private record Frame(Quaternionf rotation, Vector3f translation, float thickness) {}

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
        return LidSpace.sideSupported(entity, rightZ, -rightX) ? Route.REAR : Route.UPRIGHT;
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
            delta = transform(false).interpolation(FRAME_TICKS, 0).meta(view.id(0));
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
            packet = transform(true).itemTransform((byte) 0).item(model).meta(view.id(0));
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

    private ItemDisplayPackets transform(boolean complete) {
        Frame frame = pose.frames[route.ordinal()][index];
        var packets = ItemDisplayPackets.builder().leftRotation(frame.rotation());
        if (complete || route == Route.UPRIGHT) {
            packets.scale(1, frame.thickness(), 1);
        }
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
            case REAR, UPRIGHT -> .67f;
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
            hinge = facing.transform(new Vector3f(6f / 16, CLOSED_HEIGHT - .5f, CLOSED_REAR));
            hit = new Vector3f[]{facing.transform(new Vector3f(.862f, .43f, -.01f)),
                    facing.transform(new Vector3f(-.862f, .43f, -.01f)),
                    facing.transform(new Vector3f(0, .10f, -.52f)),
                    facing.transform(new Vector3f(0, .10f, -.44f))};
            for (int i = 0; i < LIFT.length; i++) {
                frames[Route.RIGHT.ordinal()][i] = new Frame(new Quaternionf(facing).rotateY(radians(TURN[i]))
                        .rotateZ(radians(-LIFT[i])), null, 1);
                var left = new Quaternionf().rotateY(radians(-TURN[i])).rotateZ(radians(LIFT[i]));
                // 平移补偿左后角的旋转位移，使轴点停在原地
                var pivot = new Vector3f(-.75f, 0, 0);
                var offset = new Vector3f(pivot).sub(left.transform(pivot));
                frames[Route.LEFT.ordinal()][i] = new Frame(new Quaternionf(facing).mul(left), facing.transform(offset), 1);
                frames[Route.REAR.ordinal()][i] = rearTilt(facing, REAR[i]);
                frames[Route.UPRIGHT.ordinal()][i] = rearTilt(facing, UPRIGHT[i]);
            }
        }

        private static Frame rearTilt(Quaternionf facing, Tilt tilt) {
            return new Frame(new Quaternionf(facing).rotateX(radians(-tilt.degrees())),
                    facing.transform(new Vector3f(0, tilt.height() - CLOSED_HEIGHT, tilt.rear() - CLOSED_REAR)),
                    tilt.thickness());
        }

        private static float radians(int degrees) {
            return (float) Math.toRadians(degrees);
        }
    }
}
