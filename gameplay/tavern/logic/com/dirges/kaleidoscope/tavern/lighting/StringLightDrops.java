package com.dirges.kaleidoscope.tavern.lighting;

import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.loot.LootContext;
import net.momirealms.craftengine.core.loot.entry.SingleItemLootEntryContainer;
import net.momirealms.craftengine.core.loot.function.LootFunctions;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.context.CommonConditions;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Location;

/** The furniture owns the colour even when its eight physical states are shared. */
public final class StringLightDrops extends SingleItemLootEntryContainer {
    public StringLightDrops(ConfigSection section){super(Key.of("kaleidoscope_tavern:string_lights_colorless"),section.getList(ConfigKeys.of("condition(s)"),CommonConditions::fromConfig),section.getList("functions",LootFunctions::fromConfig),section.getInt("weight",1),section.getInt("quality"));}
    @Override protected void createItem(java.util.function.Consumer<Item> consumer,LootContext context){
        var position=context.getOptionalParameter(DirectContextParameters.POSITION);if(position.isEmpty())return;
        var at=position.get();Item item=StringLightsController.claimDrop(new Location((org.bukkit.World)at.world.platformWorld(),at.x,at.y,at.z));if(item!=null)consumer.accept(item);
    }
}
