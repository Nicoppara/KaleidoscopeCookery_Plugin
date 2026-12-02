package net.kaleidoscope.cookery.render;

import net.kaleidoscope.cookery.wok.render.ItemDisplaySet;
import net.kaleidoscope.cookery.wok.render.TrackedPlayers;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.entity.player.Player;

import java.util.List;

public final class LidAudience {
    private final BlockEntity entity;
    private final ItemDisplaySet view;
    private List<Player> viewers = List.of();

    public LidAudience(BlockEntity entity, ItemDisplaySet view) {
        this.entity = entity;
        this.view = view;
    }

    public void begin() {
        viewers = view.hasViewers()
                ? TrackedPlayers.snapshotInRange(entity, TrackedPlayers.DEFAULT_ANIM_CHUNK_RADIUS) : List.of();
    }

    public void send(boolean settled) {
        if (settled) {
            clear();
            if (view.hasViewers()) {
                TrackedPlayers.forEach(entity, view::update);
            }
            return;
        }
        // 中间帧只遍历开合时的观众，已离开动画范围或丢失显示的玩家等最终帧
        for (Player player : viewers) {
            if (TrackedPlayers.withinAnimationRange(entity, player) && view.hasViewer(player)) {
                view.update(player);
            }
        }
    }

    public void clear() {
        viewers = List.of();
    }
}
