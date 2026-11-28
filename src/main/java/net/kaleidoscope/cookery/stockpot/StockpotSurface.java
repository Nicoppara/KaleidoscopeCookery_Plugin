package net.kaleidoscope.cookery.stockpot;

import net.kaleidoscope.cookery.wok.render.ItemDisplayPackets;
import net.kaleidoscope.cookery.wok.render.ItemDisplaySet;
import net.kaleidoscope.cookery.wok.render.TrackedPlayers;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.WorldPosition;

final class StockpotSurface implements BlockEntityElement {
    // 锅底 2 像素、锅沿 7 像素，液体填到锅沿下 0.45 像素
    static final float BOTTOM = 2.1f / 16;
    private static final float DEPTH = 4.45f / 16;
    static final float FILLED_HEIGHT = BOTTOM + DEPTH;
    static final int INTERPOLATION = 5;
    static final int SPAWN_DELAY = 2;
    private static final Key FINISHED = Key.of("kaleidoscopecookery", "display/stockpot/finished");

    private final BlockEntity entity;
    private final WorldPosition center;
    private final ItemDisplaySet view = new ItemDisplaySet(1);
    private StockpotController.Liquid liquid;
    private Item model;
    private int ticks;

    StockpotSurface(BlockEntity entity) {
        this.entity = entity;
        var pos = entity.pos;
        center = new WorldPosition(null, pos.x() + .5, pos.y() + .5, pos.z() + .5);
    }

    void restore(StockpotController.Liquid restored, boolean cooked) {
        liquid = restored;
        if (restored == null) {
            view.clear(0);
            model = null;
        } else {
            model = Item.byId(cooked ? FINISHED : restored.model);
            setSpawn(1);
        }
    }

    void change(StockpotController.Liquid next) {
        liquid = next;
        if (next == null) {
            if (!view.hasViewers()) {
                view.clear(0);
                model = null;
                return;
            }
            setHeight(0);
            flush();
            ticks = INTERPOLATION + 1;
            return;
        }
        model = Item.byId(next.model);
        setSpawn(0);
        flush();
        setHeight(1);
        // 客户端先收到贴底的首帧，再用插值补包升到满液面
        ticks = SPAWN_DELAY + INTERPOLATION;
    }

    boolean animating() {
        return ticks > 0;
    }

    boolean advance() {
        if (ticks == 0) {
            return true;
        }
        ticks--;
        if (liquid != null && ticks == INTERPOLATION) {
            flush();
        } else if (liquid == null && ticks == 0) {
            view.clear(0);
            model = null;
            flush();
        }
        return ticks == 0;
    }

    void finish() {
        Item cooked = Item.byId(FINISHED);
        if (cooked == null || cooked.isEmpty()) {
            return;
        }
        model = cooked;
        if (view.spawn(0) == null) {
            setSpawn(1);
        } else {
            var delta = ItemDisplayPackets.builder().item(model).meta(view.id(0));
            view.updateMetadata(0, full(1), delta);
        }
        flush();
    }

    private void setSpawn(float level) {
        if (model == null || model.isEmpty()) {
            return;
        }
        var packets = ItemDisplayPackets.at(center);
        view.setPackets(0, packets.spawn(view.id(0), view.uuid(0)), full(level));
    }

    private void setHeight(float level) {
        if (view.spawn(0) != null) {
            var delta = shape(ItemDisplayPackets.builder(), level).interpolation(INTERPOLATION, 0).meta(view.id(0));
            view.updateMetadata(0, full(level), delta);
        }
    }

    private Object full(float level) {
        return shape(ItemDisplayPackets.builder(), level).item(model).meta(view.id(0));
    }

    // 展示模型以中心为轴缩放，同步平移半个高度才能让底面固定
    private static ItemDisplayPackets shape(ItemDisplayPackets packets, float level) {
        float height = DEPTH * level;
        return packets.scale(1, height, 1).translation(0, BOTTOM - .5f + height / 2, 0);
    }

    private void flush() {
        TrackedPlayers.forEach(entity, view::update);
    }

    @Override
    public void show(Player player) {
        if (liquid != null) {
            view.show(player);
        }
    }

    @Override
    public void update(Player player) {
        if (liquid != null) {
            view.update(player);
        }
    }

    @Override
    public void hide(Player player) {
        view.hide(player);
    }

    @Override
    public void deactivate() {
        if (ticks > 0 && liquid == null) {
            view.clear(0);
        }
        ticks = 0;
    }
}
