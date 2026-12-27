package com.dirges.kaleidoscope.cookery.furnishing;

import com.dirges.kaleidoscope.cookery.stations.LanternLinks;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.behavior.ItemBehavior;
import net.momirealms.craftengine.core.item.behavior.ItemBehaviorFactory;
import net.momirealms.craftengine.core.world.context.UseOnContext;

public final class LanternItemBehavior extends ItemBehavior {
    public static final ItemBehaviorFactory<LanternItemBehavior> FACTORY =
            (pack, path, key, section) -> new LanternItemBehavior();

    @Override public InteractionResult useOnBlock(UseOnContext ctx) {
        return LanternLinks.click(ctx);
    }
}
