package net.kaleidoscope.cookery.render;

import net.kaleidoscope.cookery.wok.render.ItemDisplayPackets;
import net.kaleidoscope.cookery.wok.render.ItemDisplaySet;
import net.kaleidoscope.cookery.wok.render.TrackedPlayers;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.world.WorldPosition;

public final class LiquidVolume implements BlockEntityElement {
    private final BlockEntity entity;
    private final ItemDisplaySet view = new ItemDisplaySet(1);
    private final float bottom;
    private final float depth;
    private Object spawn;
    private Item model;

    public LiquidVolume(BlockEntity entity, float bottom, float depth) {
        this.entity = entity;
        this.bottom = bottom;
        this.depth = depth;
    }

    public void set(Item model, float level) {
        if (model == null || model.isEmpty()) {
            return;
        }
        this.model = model;
        if (spawn == null) {
            var pos = entity.pos;
            var center = new WorldPosition(null, pos.x() + .5, pos.y() + .5, pos.z() + .5);
            spawn = ItemDisplayPackets.at(center).spawn(view.id(0), view.uuid(0));
        }
        view.setPackets(0, spawn, full(level));
    }

    public void resize(float level, int ticks) {
        if (present()) {
            Object delta = shape(level).interpolation(ticks, 0).meta(view.id(0));
            view.updateMetadata(0, full(level), delta);
        }
    }

    public void setModel(Item model, float level) {
        if (!present()) {
            set(model, level);
            return;
        }
        this.model = model;
        Object delta = ItemDisplayPackets.builder().item(model).meta(view.id(0));
        view.updateMetadata(0, full(level), delta);
    }

    private Object full(float level) {
        return shape(level).item(model).meta(view.id(0));
    }

    private ItemDisplayPackets shape(float level) {
        // 缩放围绕模型中心，补偿半个高度以固定液体底面
        float height = depth * level;
        return ItemDisplayPackets.builder().scale(1, height, 1).translation(0, bottom - .5f + height / 2, 0);
    }

    public boolean present() {
        return view.spawn(0) != null;
    }

    public boolean hasViewers() {
        return view.hasViewers();
    }

    public void clear() {
        view.clear(0);
        model = null;
    }

    public void flush() {
        TrackedPlayers.forEach(entity, view::update);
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
