package com.dirges.kaleidoscope.tavern.signage;

import com.dirges.kaleidoscope.runtime.compat.CraftEnginePackets;
import net.momirealms.craftengine.bukkit.entity.furniture.element.*;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.core.entity.culling.ViewRangeCullable;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.element.FurnitureElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import java.util.Map;

/** Changing flowers replaces the cached CE item metadata, without replacing the furniture entity. */
public final class SignBodyDisplay implements FurnitureElement,ViewRangeCullable {
    private final Furniture furniture;
    private volatile ItemDisplayFurnitureElement element;
    public SignBodyDisplay(Furniture furniture){this.furniture=furniture;}
    private record Model(String item, ItemDisplayFurnitureElementConfig config) {}
    private volatile Model model;

    public void rebuild(String item) {
        var current = model;
        if (current == null || !current.item.equals(item)) {
            current = new Model(item, configFor(item));
            model = current;
        }
        var config = current.config;
        var position = config.getPos(furniture);
        var previous = element;
        element = previous == null ? config.create(furniture, position) : config.transform(furniture, previous, position);
    }

    private static ItemDisplayFurnitureElementConfig configFor(String item) {
        return (ItemDisplayFurnitureElementConfig)ItemDisplayFurnitureElementConfig.FACTORY.create(ConfigSection.ofRoot(Map.of("item",item,"display_transform","NONE","translation","0,0.5,0")));
    }
    @Override public void gatherInteractableEntityId(java.util.function.IntConsumer collector){ }
    @Override public void show(Player player){var frame=element;if(frame!=null)frame.show(player);}
    @Override public void hide(Player player){var frame=element;if(frame!=null)frame.hide(player);}
    @Override public void update(Player player){var frame=element;if(frame==null)return;var pos=frame.position;CraftEnginePackets.send(player, EntityUtils.createUpdatePosPacket(frame.entityId,pos.x,pos.y,pos.z,pos.yRot,pos.xRot,false));frame.update(player);}
    @Override public void setCulled(Player player,boolean culled){var frame=element;if(frame!=null)frame.setCulled(player,culled);}
}
