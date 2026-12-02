package net.kaleidoscope.cookery.stockpot;

import net.kaleidoscope.cookery.render.LiquidVolume;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;

final class StockpotSurface implements BlockEntityElement {
    // 锅底 2 像素、锅沿 7 像素，液体填到锅沿下 0.45 像素
    static final float BOTTOM = 2.1f / 16;
    private static final float DEPTH = 4.45f / 16;
    static final float FILLED_HEIGHT = BOTTOM + DEPTH;
    static final int INTERPOLATION = 5;
    static final int SPAWN_DELAY = 2;
    private static final Key FINISHED = Key.of("kaleidoscopecookery", "display/stockpot/finished");

    private final LiquidVolume volume;
    private StockpotController.Liquid liquid;
    private int ticks;

    StockpotSurface(BlockEntity entity) {
        volume = new LiquidVolume(entity, BOTTOM, DEPTH);
    }

    void restore(StockpotController.Liquid restored, boolean cooked) {
        liquid = restored;
        if (restored == null) {
            volume.clear();
        } else {
            volume.set(Item.byId(cooked ? FINISHED : restored.model), 1);
        }
    }

    void change(StockpotController.Liquid next) {
        liquid = next;
        if (next == null) {
            if (!volume.hasViewers()) {
                volume.clear();
                return;
            }
            volume.resize(0, INTERPOLATION);
            volume.flush();
            ticks = INTERPOLATION + 1;
            return;
        }
        volume.set(Item.byId(next.model), 0);
        volume.flush();
        volume.resize(1, INTERPOLATION);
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
            volume.flush();
        } else if (liquid == null && ticks == 0) {
            volume.clear();
            volume.flush();
        }
        return ticks == 0;
    }

    void finish() {
        Item cooked = Item.byId(FINISHED);
        if (cooked == null || cooked.isEmpty()) {
            return;
        }
        volume.setModel(cooked, 1);
        volume.flush();
    }

    @Override
    public void show(Player player) {
        if (liquid != null) {
            volume.show(player);
        }
    }

    @Override
    public void update(Player player) {
        if (liquid != null) {
            volume.update(player);
        }
    }

    @Override
    public void hide(Player player) {
        volume.hide(player);
    }

    @Override
    public void deactivate() {
        if (ticks > 0 && liquid == null) {
            volume.clear();
        }
        ticks = 0;
    }
}
