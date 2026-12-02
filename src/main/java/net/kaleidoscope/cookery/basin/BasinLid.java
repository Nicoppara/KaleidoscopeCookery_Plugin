package net.kaleidoscope.cookery.basin;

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

final class BasinLid implements BlockEntityElement {
    private static final Key MODEL = Key.of("kaleidoscopecookery:display/enamel_basin/lid");
    private static final int STEP_TICKS = 2;
    private record Pose(float side, float height, int tilt) {}

    // 以靠右的盖沿为支点，先抬左边，再滑出盆沿，最后两端分别接触盆沿和台面
    private static final Pose CLOSED = new Pose(5.5f / 16, 5f / 16, 0);
    private static final Pose[] SIDE = {
            CLOSED, new Pose(.344f, .325f, 8), new Pose(.435f, .358f, 12),
            new Pose(.626f, .366f, 11), new Pose(.788f, .308f, 16),
            new Pose(.881f, .179f, 23), new Pose(.925f, .044f, 28),
            new Pose(.920f, .005f, 27)
    };
    // 右方没有台面或靠墙时，把盖子收在盆边
    private static final Pose[] UPRIGHT = {
            CLOSED, SIDE[1], new Pose(.369f, .351f, 17), new Pose(.410f, .374f, 29),
            new Pose(.446f, .339f, 44), new Pose(.449f, .230f, 56),
            new Pose(.445f, .100f, 66), new Pose(.432f, .009f, 74)
    };
    private static final int OPEN = SIDE.length - 1;

    private final BlockEntity entity;
    private final ItemDisplaySet view = new ItemDisplaySet(1);
    private final Quaternionf facing;
    final int rightX;
    final int rightZ;
    private final Object spawn;
    private final Object[][] full = {new Object[SIDE.length], new Object[UPRIGHT.length]};
    private final Object[][] delta = {new Object[SIDE.length], new Object[UPRIGHT.length]};
    private Item model;
    private int profile;
    private int index;
    private int target;
    private int ticks;

    BasinLid(BlockEntity entity, Direction direction) {
        this.entity = entity;
        rightX = direction.stepZ();
        rightZ = -direction.stepX();
        facing = new Quaternionf().rotateY((float) Math.atan2(-rightZ, rightX));
        var pos = entity.pos;
        var pivot = new WorldPosition(null, pos.x() + .5, pos.y(), pos.z() + .5);
        spawn = ItemDisplayPackets.at(pivot).spawn(view.id(0), view.uuid(0));
    }

    void restore(boolean closed, boolean side) {
        profile = side ? 0 : 1;
        index = target = closed ? 0 : OPEN;
        ticks = 0;
        view.setPackets(0, spawn, full());
    }

    void move(boolean closed, boolean side) {
        profile = side ? 0 : 1;
        target = closed ? 0 : OPEN;
        step();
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
        step();
        return false;
    }

    private void step() {
        index += Integer.compare(target, index);
        Object frame = delta[profile][index];
        if (frame == null) {
            frame = pose().interpolation(STEP_TICKS, 0).meta(view.id(0));
            delta[profile][index] = frame;
        }
        view.updateMetadata(0, full(), frame);
        if (view.hasViewers()) {
            if (index == target) {
                TrackedPlayers.forEach(entity, view::update);
            } else {
                for (var player : TrackedPlayers.snapshotInRange(entity, TrackedPlayers.DEFAULT_ANIM_CHUNK_RADIUS)) {
                    view.update(player);
                }
            }
        }
        ticks = STEP_TICKS;
    }

    private Object full() {
        Object frame = full[profile][index];
        if (frame == null) {
            if (model == null) {
                model = Item.byId(MODEL);
            }
            frame = pose().item(model).itemTransform((byte) 0).meta(view.id(0));
            full[profile][index] = frame;
        }
        return frame;
    }

    private ItemDisplayPackets pose() {
        Pose pose = (profile == 0 ? SIDE : UPRIGHT)[index];
        return ItemDisplayPackets.builder().translation(rightX * pose.side(), pose.height(), rightZ * pose.side())
                .leftRotation(new Quaternionf(facing).rotateZ((float) Math.toRadians(-pose.tilt())));
    }

    Location targetLocation() {
        var pos = entity.pos;
        return new Location((World) entity.world.world().platformWorld(),
                pos.x() + .5 + rightX * .70, pos.y() + .065, pos.z() + .5 + rightZ * .70);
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
}
