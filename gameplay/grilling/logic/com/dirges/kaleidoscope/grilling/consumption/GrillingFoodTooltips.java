package com.dirges.kaleidoscope.grilling.consumption;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.item.FoodTooltips;

public final class GrillingFoodTooltips implements AutoCloseable {
    private final FoodTooltips tips;

    public GrillingFoodTooltips(KaleidoscopeGrillingPlugin plugin) {
        tips = new FoodTooltips(plugin, item -> GrillingListener.effects(item, plugin));
    }

    @Override public void close() { tips.close(); }
}
