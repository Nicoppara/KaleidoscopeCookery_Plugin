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
    // 沿前后滑出时先抬内侧，末帧把外侧降到台面附近
    private static final Slide[] SLIDE = {
            new Slide(0, 0, 0), new Slide(.015f, .012f, 7), new Slide(.095f, .035f, 10),
            new Slide(.270f, .055f, 11), new Slide(.475f, .001f, 15), new Slide(.590f, -.165f, 24),
            new Slide(.670f, -.394f, 34), new Slide(.667f, -.430f, 36)
    };
    private static final float[] TUCK = {0, .012f, .029f, .047f, .076f, .098f, .108f, .115f};
    private record Slide(float distance, float lift, int angle) {}
    private static final int OPEN = LIFT.length - 1;
    private enum Route { RIGHT, LEFT, BACK, FRONT, TUCK }
    private record Frame(Quaternionf rotation, Vector3f translation) {}

    private static final Map<Direction, Pose> POSES = Map.of(
            Direction.SOUTH, new Pose(0), Direction.NORTH, new Pose(180),
            Direction.EAST, new Pose(90), Direction.WEST, new Pose(-90));

    private final BlockEntity entity;
    private final ItemDisplaySet view = new ItemDisplaySet(1);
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
        if (LidSpace.sideClear(entity, rightZ, -rightX)) {
            return Route.BACK;
        }
        return LidSpace.sideClear(entity, -rightZ, rightX) ? Route.FRONT : Route.TUCK;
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
            case BACK, FRONT -> .32f;
            case TUCK -> .17f;
        };
    }

    float targetWidth() {
        return switch (route) {
            case RIGHT, LEFT -> .70f;
            case BACK, FRONT -> .48f;
            case TUCK -> .44f;
        };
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
                    facing.transform(new Vector3f(0, .085f, -.77f)),
                    facing.transform(new Vector3f(0, .085f, .77f)),
                    facing.transform(new Vector3f(0, .48f, .265f))};
            for (int i = 0; i < LIFT.length; i++) {
                frames[Route.RIGHT.ordinal()][i] = new Frame(new Quaternionf(facing).rotateY(radians(TURN[i]))
                        .rotateZ(radians(-LIFT[i])), null);
                var left = new Quaternionf().rotateY(radians(-TURN[i])).rotateZ(radians(LIFT[i]));
                // 平移补偿左后角的旋转位移，使轴点停在原地
                var pivot = new Vector3f(-.75f, 0, 0);
                var offset = new Vector3f(pivot).sub(left.transform(pivot));
                frames[Route.LEFT.ordinal()][i] = new Frame(new Quaternionf(facing).mul(left), facing.transform(offset));
                Slide slide = SLIDE[i];
                var rear = new Quaternionf().rotateX(radians(-slide.angle()));
                frames[Route.BACK.ordinal()][i] = new Frame(new Quaternionf(facing).mul(rear),
                        facing.transform(new Vector3f(0, slide.lift(), -slide.distance())));
                var front = new Quaternionf().rotateX(radians(slide.angle()));
                var edge = new Vector3f(0, 0, .75f);
                var frontOffset = new Vector3f(edge).sub(front.transform(edge))
                        .add(0, slide.lift(), slide.distance());
                frames[Route.FRONT.ordinal()][i] = new Frame(new Quaternionf(facing).mul(front),
                        facing.transform(frontOffset));
                // 前后也没有空间时，略抬后沿并沿前侧低位收起，给锅后方的提示留视线
                var tucked = new Quaternionf().rotateX(radians(i == 0 ? 0 : 3));
                frames[Route.TUCK.ordinal()][i] = new Frame(new Quaternionf(facing).mul(tucked),
                        facing.transform(new Vector3f(0, i == 0 ? 0 : .040f, TUCK[i])));
            }
        }

        private static float radians(int degrees) {
            return (float) Math.toRadians(degrees);
        }
    }
}
