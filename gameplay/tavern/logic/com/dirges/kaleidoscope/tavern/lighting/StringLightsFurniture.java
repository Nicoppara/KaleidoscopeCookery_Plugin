package com.dirges.kaleidoscope.tavern.lighting;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.core.entity.furniture.*;
import net.momirealms.craftengine.core.entity.furniture.behavior.*;

import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.item.behavior.ItemBehaviors;
import net.momirealms.craftengine.bukkit.item.behavior.FurnitureItemBehavior;

public final class StringLightsFurniture extends FurnitureBehaviorTemplate {
    public static void register(KaleidoscopeTavernPlugin plugin) {
        Key key = Key.of("kaleidoscope_tavern:string_lights");
        net.momirealms.craftengine.core.block.behavior.BlockBehaviors.register(key,
                (block, section) -> new StringLightsBehavior(block, section.getBoolean("palette", false)));
        net.momirealms.craftengine.core.loot.entry.LootEntryContainers.register(
                Key.of("kaleidoscope_tavern:light_item"), StringLightDrops::new);
        FurnitureBehaviors.register(key, (definition, section) -> new StringLightsFurniture(definition, plugin));
        ItemBehaviors.register(key, (pack, path, id, section) ->
                new StringLightsItemBehavior(plugin, FurnitureItemBehavior.FACTORY.create(pack, path, id, section)));
    }

    private final KaleidoscopeTavernPlugin plugin;
    public StringLightsFurniture(FurnitureDefinition definition, KaleidoscopeTavernPlugin plugin) { super(definition); this.plugin = plugin; }
    @Override public FurnitureController createController(Furniture furniture) { return new StringLightsController(furniture, plugin); }
}
