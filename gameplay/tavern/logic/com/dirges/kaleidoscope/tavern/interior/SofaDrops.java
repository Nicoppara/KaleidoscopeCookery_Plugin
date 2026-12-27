package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.loot.LootContext;
import net.momirealms.craftengine.core.loot.entry.SingleItemLootEntryContainer;
import net.momirealms.craftengine.core.loot.function.LootFunctions;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.context.CommonConditions;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.util.Key;

public final class SofaDrops extends SingleItemLootEntryContainer {
    public SofaDrops(ConfigSection section){super(Key.of("kaleidoscope_tavern:black_sofa"),section.getList(ConfigKeys.of("condition(s)"),CommonConditions::fromConfig),section.getList("functions",LootFunctions::fromConfig),section.getInt("weight",1),section.getInt("quality"));}
    @Override protected void createItem(java.util.function.Consumer<Item> consumer,LootContext context){
        var position=context.getOptionalParameter(DirectContextParameters.POSITION);if(position.isEmpty())return;
        var at=position.get();var world=net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt((org.bukkit.World)at.world.platformWorld()).storageWorld();
        var entity=world.getBlockEntityAtIfLoaded(new net.momirealms.craftengine.core.world.BlockPos((int)Math.floor(at.x),(int)Math.floor(at.y),(int)Math.floor(at.z)),false);
        var stool=entity==null?null:entity.controller.get(StoolController.class,0);var item=Item.byId(Key.of(stool==null?"kaleidoscope_tavern:black_sofa":stool.itemId()));if(item!=null)consumer.accept(item);
    }
}
