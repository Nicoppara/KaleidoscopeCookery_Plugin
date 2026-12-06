package net.kaleidoscope.cookery.item;

import net.momirealms.craftengine.core.util.Key;
import org.bukkit.entity.EntityType;

import java.util.HashMap;
import java.util.Map;

public enum FruitSkewer {
    APPLE("apple", EntityType.BEE),
    GLOW_BERRY("glow_berry", EntityType.BEE),
    SWEET_BERRY("sweet_berry", EntityType.FOX),
    CHORUS_FRUIT("chorus_fruit", EntityType.ENDERMAN),
    CATERPILLAR("caterpillar", EntityType.CHICKEN);

    public static final Key SYRUP = Key.of(ItemKeys.NAMESPACE, "sugar_syrup");
    private static final Map<Key, Key> COATINGS = new HashMap<>();
    private static final Map<Key, EntityType> LURES = new HashMap<>();

    static {
        for (FruitSkewer skewer : values()) {
            COATINGS.put(skewer.raw, skewer.candied);
            LURES.put(skewer.candied, skewer.attracts);
        }
    }

    private final Key raw;
    private final Key candied;
    private final EntityType attracts;

    FruitSkewer(String fruit, EntityType attracts) {
        this.raw = Key.of(ItemKeys.NAMESPACE, fruit + "_skewer");
        this.candied = Key.of(ItemKeys.NAMESPACE, "candied_" + fruit + "_skewer");
        this.attracts = attracts;
    }

    public Key raw() {
        return raw;
    }

    public Key candied() {
        return candied;
    }

    public static Key candied(Key raw) {
        return COATINGS.get(raw);
    }

    public static boolean attracts(Key held, EntityType mob) {
        return LURES.get(held) == mob;
    }

    public static boolean isCandied(Key item) {
        return LURES.containsKey(item);
    }
}
