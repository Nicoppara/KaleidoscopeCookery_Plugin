package net.kaleidoscope.cookery.block.entity;

import net.kaleidoscope.cookery.block.entity.render.ItemDisplayPackets;
import net.kaleidoscope.cookery.block.entity.render.ItemDisplaySet;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.WorldPosition;
import org.joml.Quaternionf;

final class KitchenShelfElement implements BlockEntityElement {
    private static final int SLOTS = 16;
    private final KitchenShelfController shelf;
    private final BlockEntity block;
    private volatile ItemDisplaySet displays;
    private Item lastItem;
    private Direction lastFront;
    private int visible;

    KitchenShelfElement(KitchenShelfController shelf, BlockEntity block) {
        this.shelf = shelf;
        this.block = block;
    }

    boolean rebuild(Direction front) {
        int next = Math.min(shelf.count(), SLOTS);
        Item item = shelf.sample();
        boolean moved = item != lastItem || front != lastFront;
        if (visible == next && (!moved || next == 0)) return false;
        if (displays == null) displays = new ItemDisplaySet(SLOTS);
        Direction right = front.clockWise();
        float yaw = (float) Math.atan2(-front.stepX(), -front.stepZ());
        for (int i = moved ? 0 : visible; i < next; i++) {
            double x = (i % 2 == 0 ? -0.25 : 0.25);
            double depth = -0.30 + ((i % 8) / 2) * 0.20;
            var pos = new WorldPosition(block.world.world(),
                    block.pos.x() + 0.5 + right.stepX() * x + front.stepX() * depth,
                    block.pos.y() + (i < 8 ? 0.7 : 0.2),
                    block.pos.z() + 0.5 + right.stepZ() * x + front.stepZ() * depth);
            displays.setPackets(i, ItemDisplayPackets.at(pos).spawn(displays.id(i), displays.uuid(i)),
                    ItemDisplayPackets.builder().item(item).scale(0.5f).itemTransform((byte) 8)
                            .leftRotation(new Quaternionf().rotateY(yaw).rotateX((float) Math.PI / 4))
                            .meta(displays.id(i)));
        }
        for (int i = next; i < visible; i++) displays.clear(i);
        visible = next;
        lastItem = item;
        lastFront = front;
        return true;
    }

    @Override
    public void show(Player player) {
        if (displays != null) displays.show(player);
    }

    @Override
    public void hide(Player player) { if (displays != null) displays.hide(player); }

    @Override
    public void update(Player player) { if (displays != null) displays.update(player); }
}
