package com.dirges.kaleidoscope.grilling.orchard;

import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.component.value.Enchantment;
import net.momirealms.craftengine.core.loot.LootContext;
import net.momirealms.craftengine.core.loot.function.LootFunction;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.GameRule;
import org.bukkit.World;

public record GrassSeedLoot(float chance) implements LootFunction {
    public GrassSeedLoot {
        if (!Float.isFinite(chance) || chance < 0 || chance > 1) throw new IllegalArgumentException("Invalid seed chance");
    }
    @Override public Item apply(Item item, LootContext context) {
        int fortune = context.getOptionalParameter(DirectContextParameters.ITEM_IN_HAND)
                .flatMap(hand -> hand.getEnchantment(Key.of("minecraft:fortune"))).map(Enchantment::level).orElse(0);
        int count = 1 + context.random().nextInt(Math.max(0, Math.min(Integer.MAX_VALUE - 1, fortune)) + 1);
        item.count(context.random().nextFloat() < chance
                && Boolean.TRUE.equals(((World) context.world().platformWorld()).getGameRuleValue(GameRule.DO_TILE_DROPS)) ? count : 0);
        GrassSeedDrops.defer(item, context);
        return item;
    }
}
