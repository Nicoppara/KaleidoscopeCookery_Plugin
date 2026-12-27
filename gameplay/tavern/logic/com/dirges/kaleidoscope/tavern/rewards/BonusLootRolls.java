package com.dirges.kaleidoscope.tavern.rewards;

import java.util.*;
import java.util.function.*;

/** Source order: one chance draw per level, then raw reroll; only the first stack of each new item type survives. */
public final class BonusLootRolls {
    private BonusLootRolls() { }
    public static <T,K> List<T> bonus(Set<K> original,Set<Object> visiting,int amplifier,float chance,DoubleSupplier random,
                              Consumer<Consumer<T>> roll,Function<T,K> itemType) {
        if (amplifier<0 || !Float.isFinite(chance) || chance<0 || chance>1) throw new IllegalArgumentException("Invalid luck loot rule");
        List<T> extra = new ArrayList<>();
        int attempts = Math.min(amplifier, 4) + 1;
        int attempt = 0;
        while (attempt < attempts && !(random.getAsDouble() < chance)) attempt++;
        if (attempt == attempts) return extra;

        Set<K> seen = new HashSet<>(original);
        Consumer<T> collect = stack -> {
            K type = itemType.apply(stack);
            if (type != null && seen.add(type)) extra.add(stack);
        };
        Set<Object> previous = Set.copyOf(visiting);
        try {
            roll.accept(collect);
            while (++attempt < attempts) {
                if (random.getAsDouble() < chance) roll.accept(collect);
            }
        } catch(RuntimeException|Error error) {
            visiting.clear(); visiting.addAll(previous); // Native raw generation leaves visited markers behind when a pool throws.
            throw error;
        }
        return extra;
    }
}
