package com.dirges.kaleidoscope.cookery.dining;

import com.dirges.kaleidoscope.cookery.interaction.InteractGuard;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.plugin.context.Condition;
import net.momirealms.craftengine.core.plugin.context.Context;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;

public final class DishAccessCondition implements Condition<Context> {
    @Override public boolean test(Context ctx) {
        if (ctx.getOptionalParameter(DirectContextParameters.HAND).orElse(InteractionHand.MAIN_HAND)
                != InteractionHand.MAIN_HAND) return false;
        var player = ctx.getOptionalParameter(DirectContextParameters.PLAYER).orElse(null);
        var position = ctx.getOptionalParameter(DirectContextParameters.POSITION).orElse(null);
        return player != null && position != null && InteractGuard.canEatDish(player, position);
    }
}
