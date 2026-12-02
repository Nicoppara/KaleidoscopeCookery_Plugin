package net.kaleidoscope.cookery.render;

import net.kaleidoscope.cookery.wok.render.ItemDisplayPackets;
import net.kaleidoscope.cookery.wok.render.ItemDisplaySet;
import net.kaleidoscope.cookery.wok.render.TrackedPlayers;
import net.momirealms.craftengine.bukkit.entity.data.DisplayData;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSetEntityDataPacketProxy;
import org.joml.Vector3f;

import java.util.List;

public final class LiquidVolume implements BlockEntityElement {
    public static final int INTERPOLATION = 5;
    // 零厚度的变换不可逆，首帧与收尾用贴底的薄层
    private static final float MIN_HEIGHT = 1f / 128;
    private static final Object DURATION = DisplayData.TransformationInterpolationDuration.createEntityData(INTERPOLATION);
    private static final Object DELAY = DisplayData.TransformationInterpolationDelay.createEntityData(0);
    private record Shape(Object scale, Object translation) {}

    private final BlockEntity entity;
    private final ItemDisplaySet view;
    private final float bottom;
    private final float depth;
    private Shape minimum;
    private Shape maximum;
    private Object spawn;
    private Object itemData;

    public LiquidVolume(BlockEntity entity, float bottom, float depth) {
        view = new ItemDisplaySet(entity, 1);
        this.entity = entity;
        this.bottom = bottom;
        this.depth = depth;
    }

    public void set(Item model, float level) {
        if (model == null || model.isEmpty()) {
            return;
        }
        itemData = DisplayData.ItemDisplayData.ItemStack.createEntityData(model.minecraftItem());
        if (spawn == null) {
            var pos = entity.pos;
            var center = new WorldPosition(null, pos.x() + .5, pos.y() + .5, pos.z() + .5);
            spawn = ItemDisplayPackets.at(center).spawn(view.id(0), view.uuid(0));
        }
        view.setPackets(0, spawn, full(shapeAt(level)));
    }

    public void resize(float level) {
        if (present()) {
            Shape shape = shapeAt(level);
            var packets = ClientboundSetEntityDataPacketProxy.INSTANCE;
            Object delta = packets.newInstance(view.id(0), List.of(shape.scale(), shape.translation(), DURATION, DELAY));
            view.updateMetadata(0, full(shape), delta);
        }
    }

    public void setModel(Item model, float level) {
        if (!present()) {
            set(model, level);
            return;
        }
        itemData = DisplayData.ItemDisplayData.ItemStack.createEntityData(model.minecraftItem());
        Object delta = ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(view.id(0), List.of(itemData));
        view.updateMetadata(0, full(shapeAt(level)), delta);
    }

    private Object full(Shape shape) {
        return ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(view.id(0),
                List.of(shape.scale(), shape.translation(), itemData));
    }

    private Shape shapeAt(float level) {
        if (level <= 0) {
            if (minimum == null) {
                minimum = shape(MIN_HEIGHT);
            }
            return minimum;
        }
        if (level >= 1) {
            if (maximum == null) {
                maximum = shape(depth);
            }
            return maximum;
        }
        return shape(Math.max(MIN_HEIGHT, depth * level));
    }

    private Shape shape(float height) {
        // 缩放围绕模型中心，补偿半个高度以固定液体底面
        return new Shape(DisplayData.Scale.createEntityData(new Vector3f(1, height, 1)),
                DisplayData.Translation.createEntityData(new Vector3f(0, bottom - .5f + height / 2, 0)));
    }

    public boolean present() {
        return view.spawn(0) != null;
    }

    public boolean hasViewers() {
        return view.hasViewers();
    }

    public void clear() {
        view.clear(0);
        itemData = null;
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
