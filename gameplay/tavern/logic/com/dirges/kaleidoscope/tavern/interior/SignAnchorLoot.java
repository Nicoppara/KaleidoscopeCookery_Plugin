package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.loot.LootContext;
import net.momirealms.craftengine.core.loot.entry.SingleItemLootEntryContainer;
import net.momirealms.craftengine.core.loot.function.LootFunctions;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.context.CommonConditions;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.World;
import java.util.function.Consumer;

public final class SignAnchorLoot extends SingleItemLootEntryContainer {
    public SignAnchorLoot(ConfigSection section){super(Key.of("kaleidoscope_tavern:base_sandwich_board"),section.getList(ConfigKeys.of("condition(s)"),CommonConditions::fromConfig),section.getList("functions",LootFunctions::fromConfig),section.getInt("weight",1),section.getInt("quality"));}
    @Override protected void createItem(Consumer<Item> consumer, LootContext context) {
        var at = context.getOptionalParameter(DirectContextParameters.POSITION).orElse(null);
        if (at == null) return;
        World world = (World) at.world.platformWorld();
        Item item = BoardAnchors.claimAt(world.getUID(), at.x, at.y, at.z);
        if (item != null) consumer.accept(item);
    }
}
