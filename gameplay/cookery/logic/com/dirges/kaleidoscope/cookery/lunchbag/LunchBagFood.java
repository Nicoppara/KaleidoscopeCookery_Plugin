package com.dirges.kaleidoscope.cookery.lunchbag;

import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;

final class LunchBagFood {
    private LunchBagFood() {}

    static boolean accepts(Item item) {
        String base = item.vanillaId().asString();
        if (base.endsWith("shulker_box") || base.endsWith("bundle")
                || item.id().asString().startsWith("kaleidoscope_end:void_lunch_bag")) return false;
        return item.id().asString().equals("minecraft:potion") || item.hasComponent(DataComponentKeys.FOOD);
    }
}
