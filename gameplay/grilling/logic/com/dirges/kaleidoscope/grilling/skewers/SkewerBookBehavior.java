package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.core.entity.furniture.*;
import net.momirealms.craftengine.core.entity.furniture.behavior.*;

import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.item.behavior.ItemBehaviors;
import net.momirealms.craftengine.bukkit.item.behavior.FurnitureItemBehavior;

public final class SkewerBookBehavior extends FurnitureBehaviorTemplate {
    public static void register(KaleidoscopeGrillingPlugin plugin) {
        Key key = Key.of("kaleidoscope_grilling:skewer_book");
        ItemBehaviors.register(key, (pack, path, id, section) ->
                new SkewerBookUse(plugin, FurnitureItemBehavior.FACTORY.create(pack, path, id, section)));
        FurnitureBehaviors.register(key, (definition, section) -> new SkewerBookBehavior(definition, plugin));
    }

    private final KaleidoscopeGrillingPlugin plugin;
    public SkewerBookBehavior(FurnitureDefinition definition, KaleidoscopeGrillingPlugin plugin) { super(definition); this.plugin = plugin; }
    @Override public FurnitureController createController(Furniture furniture) { return new SkewerBookController(furniture, plugin); }
}
