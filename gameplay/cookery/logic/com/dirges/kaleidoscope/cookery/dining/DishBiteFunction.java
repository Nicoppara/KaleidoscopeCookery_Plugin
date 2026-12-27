package com.dirges.kaleidoscope.cookery.dining;

import com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin;
import net.momirealms.craftengine.core.plugin.context.Context;
import net.momirealms.craftengine.core.plugin.context.function.Function;
import net.momirealms.craftengine.core.plugin.context.function.FunctionFactory;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.util.Key;

// Only invoked from the permitted bite branch, never from pickup or empty-plate removal.
public record DishBiteFunction<C extends Context>(String profile) implements Function<C> {
    @Override public void run(C context) {
        var player = context.getOptionalParameter(DirectContextParameters.PLAYER).orElse(null);
        var plugin = KaleidoscopeCookeryPlugin.instance();
        if (player != null && plugin != null && plugin.isEnabled())
            plugin.applyFoodEffects((org.bukkit.entity.Player)player.platformPlayer(), profile);
    }

    public static <C extends Context> FunctionFactory<C,DishBiteFunction<C>> factory() {
        return section -> {
            var dish = Key.of(section.getString(new String[]{"dish"}, (String)null));
            return new DishBiteFunction<>(dish.namespace() + ":placed/" + dish.value());
        };
    }
}
