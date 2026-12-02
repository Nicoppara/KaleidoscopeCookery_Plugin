package net.kaleidoscope.cookery.wok;

import net.kaleidoscope.cookery.wok.render.ItemDisplayPackets;
import net.kaleidoscope.cookery.wok.render.ItemDisplaySet;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.WorldPosition;
import org.joml.Quaternionf;

final class WokPan {
    private static final Key PLAIN = Key.of(CookeryPlugin.NAMESPACE, "display/wok/plain");
    private static final Key OILED = Key.of(CookeryPlugin.NAMESPACE, "display/wok/oiled");
    private static final float[] TRAVEL = {.12f, .12f, -.22f, -.13f, .047f, -.027f, .011f, 0};
    private static final int[] PITCH = {8, 8, -16, -9, 5, -3, 1, 0};
    private static final float[] BOUNCE = {0, 0, .083f, .062f, .025f, .016f, .009f, 0};

    private final ItemDisplaySet view;
    private final Object spawn;
    private final Quaternionf facing;
    private final int[] durations;
    final int forwardX;
    final int forwardZ;
    private Object[] frames;
    private Key texture;

    WokPan(BlockEntity entity, int[] durations) {
        view = new ItemDisplaySet(entity, 1);
        this.durations = durations;
        var state = entity.blockState;
        var direction = state.<Direction>getProperty("facing");
        Direction front = direction == null ? Direction.NORTH : state.get(direction);
        forwardX = front.stepX();
        forwardZ = front.stepZ();
        facing = new Quaternionf().rotateY((float) Math.atan2(forwardX, forwardZ));
        var pos = entity.pos;
        spawn = ItemDisplayPackets.at(new WorldPosition(null, pos.x() + .5, pos.y() + .5, pos.z() + .5))
                .spawn(view.id(0), view.uuid(0));
    }

    private void prepareFrames() {
        frames = new Object[TRAVEL.length];
        // 后撤前后的锅底支点固定在原模型的下沿
        float pivot = -.4375f;
        for (int i = 0; i < frames.length; i++) {
            if (i == 1) {
                continue;
            }
            float pitch = (float) Math.toRadians(PITCH[i]);
            float travel = TRAVEL[i] - pivot * (float) Math.sin(pitch);
            float lift = BOUNCE[i] + pivot * (1 - (float) Math.cos(pitch));
            frames[i] = ItemDisplayPackets.builder().translation(forwardX * travel, lift, forwardZ * travel)
                    .leftRotation(new Quaternionf(facing).rotateX(pitch)).interpolation(durations[i], 0)
                    .meta(view.id(0));
        }
    }

    boolean refresh(boolean oiled) {
        Key next = oiled ? OILED : PLAIN;
        if (texture == next) {
            return false;
        }
        Item item = Item.byId(next);
        if (item == null || item.isEmpty()) {
            return false;
        }
        Object full = ItemDisplayPackets.builder().item(item).itemTransform((byte) 0).leftRotation(facing)
                .scale(1).translation(0, 0, 0).meta(view.id(0));
        if (texture == null) {
            view.setPackets(0, spawn, full);
        } else {
            Object delta = ItemDisplayPackets.builder().item(item).meta(view.id(0));
            view.updateMetadata(0, full, delta);
        }
        texture = next;
        return true;
    }

    Object frame(int frame) {
        if (texture == null) {
            return null;
        }
        if (frames == null) {
            prepareFrames();
        }
        return frames[frame];
    }

    boolean visibleTo(Player player) {
        return view.hasViewer(player);
    }

    void show(Player player) {
        view.show(player);
    }

    void update(Player player) {
        view.update(player);
    }

    void hide(Player player) {
        view.hide(player);
    }
}
