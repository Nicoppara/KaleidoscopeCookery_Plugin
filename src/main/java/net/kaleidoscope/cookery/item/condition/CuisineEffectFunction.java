package net.kaleidoscope.cookery.item.condition;

import net.momirealms.craftengine.core.plugin.context.Context;
import net.momirealms.craftengine.core.plugin.context.function.Function;
import net.momirealms.craftengine.core.plugin.context.function.FunctionFactory;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.util.Key;

public final class CuisineEffectFunction<CTX extends Context> implements Function<CTX> {

    // 家具菜上下文不包含成品物品，因此由配置提供菜品 ID
    private final Key dish;

    private CuisineEffectFunction(Key dish) {
        this.dish = dish;
    }

    @Override
    public void run(CTX ctx) {
        ctx.getOptionalParameter(DirectContextParameters.PLAYER)
                .ifPresent(
                        player -> {
                            var effects =
                                    net.kaleidoscope.cookery.plugin.KaleidoscopeCookeryPlugin
                                            .instance()
                                            .cuisineEffects();
                            if (effects != null
                                    && player.platformPlayer()
                                            instanceof org.bukkit.entity.Player bukkit)
                                effects.eat(bukkit, this.dish);
                        });
    }

    public static <CTX extends Context> FunctionFactory<CTX, CuisineEffectFunction<CTX>> factory() {
        return section -> {
            String dish = section.getString(new String[] {"dish"}, (String) null);
            if (dish == null || dish.isBlank()) {
                throw new IllegalArgumentException("cuisine_effect requires a dish");
            }
            return new CuisineEffectFunction<>(Key.of(dish));
        };
    }
}
