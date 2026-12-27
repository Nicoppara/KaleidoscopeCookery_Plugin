package com.dirges.kaleidoscope.cookery.lunchbag;

import java.util.List;
import net.momirealms.craftengine.core.item.Item;

final class LunchBagTransfer {
    private LunchBagTransfer() {}

    static Item takeFirst(List<Item> items) {
        return items.remove(0);
    }

    static int insert(List<Item> items, Item food) {
        int remaining = food.count();
        int max = Math.min(64,food.maxStackSize());
        if (max <= 0) return 0;

        for (Item stored : items) {
            if (remaining <= 0) {
                break;
            }
            if (!stored.isSimilar(food) || stored.count() >= max) {
                continue;
            }
            int toAdd = Math.min(max - stored.count(), remaining);
            stored.grow(toAdd);
            remaining -= toAdd;
        }

        while (remaining > 0 && items.size() < LunchBagContents.MAX_SLOTS) {
            int toAdd = Math.min(max, remaining);
            items.add(food.copyWithCount(toAdd));
            remaining -= toAdd;
        }

        return food.count() - remaining;
    }
}
