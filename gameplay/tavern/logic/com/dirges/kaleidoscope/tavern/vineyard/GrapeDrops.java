package com.dirges.kaleidoscope.tavern.vineyard;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.loot.LootContext;
import net.momirealms.craftengine.core.loot.entry.SingleItemLootEntryContainer;
import net.momirealms.craftengine.core.loot.function.LootFunctions;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.context.CommonConditions;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/** Reads live data for loot previews, or the short-lived snapshot after native removal. */
public final class GrapeDrops extends SingleItemLootEntryContainer {
    public GrapeDrops(ConfigSection section){super(Key.of("kaleidoscope_tavern:grape"),section.getList(ConfigKeys.of("condition(s)"),CommonConditions::fromConfig),section.getList("functions",LootFunctions::fromConfig),section.getInt("weight",1),section.getInt("quality"));}
    @Override protected void createItem(Consumer<Item> consumer,LootContext context){
        var position=context.getOptionalParameter(DirectContextParameters.POSITION);if(position.isEmpty())return;
        var at=position.get();var entity=BukkitAdaptor.adapt((org.bukkit.World)at.world.platformWorld()).storageWorld().getBlockEntityAtIfLoaded(new BlockPos((int)Math.floor(at.x),(int)Math.floor(at.y),(int)Math.floor(at.z)),false);
        var data=entity==null?null:entity.controller.get(GrapeData.class,0);
        var drop=data==null?GrapeData.claimRemovedDrop(new org.bukkit.Location((org.bukkit.World)at.world.platformWorld(),at.x,at.y,at.z)):data.dropSnapshot();
        if(drop==null)return;
        if(drop.trellis()){
            add(consumer,"trellis",1);if(drop.strain()!=GrapeData.Strain.NONE)add(consumer,"grapevine",1);
        }else if(drop.age()==5&&drop.strain()!=GrapeData.Strain.NONE){
            var random=ThreadLocalRandom.current();add(consumer,drop.strain().fruit,random.nextInt(1,3));
            if(random.nextFloat()<.3f)add(consumer,"green_grape",random.nextInt(1,3));
        }
    }
    private static void add(Consumer<Item> consumer,String id,int count){var item=Item.byId(Key.of("kaleidoscope_tavern:"+id));if(item!=null)consumer.accept(item.copyWithCount(count));}
}
