package com.dirges.kaleidoscope.tavern.signage;

import com.dirges.kaleidoscope.runtime.compat.CraftEnginePackets;
import net.momirealms.craftengine.bukkit.entity.furniture.element.*;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.core.entity.culling.ViewRangeCullable;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.element.FurnitureElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import org.joml.Quaternionf;
import java.lang.reflect.Method;
import java.util.*;

/** CE owns the text entity/metadata; owner edits replace one cached immutable configuration. */
public final class BoardTextElement implements FurnitureElement,ViewRangeCullable {
    private static final class Colors {
        static final int[] VALUES=load();
        private static int[] load(){try{Class<?> type=Class.forName("net.minecraft.world.item.DyeColor");Method getter=type.getMethod("getTextColor");int[] result=new int[16];for(Object value:type.getEnumConstants())result[((Enum<?>)value).ordinal()]=(int)getter.invoke(value);return result;}catch(ReflectiveOperationException error){throw new ExceptionInInitializerError(error);}}
    }
    private final Furniture furniture;
    private volatile TextDisplayFurnitureElement element;
    public BoardTextElement(Furniture furniture){this.furniture=furniture;}
    public boolean initialized(){return element!=null;}
    public void rebuild(SignTextState data,boolean sandwich,boolean large){
        if(!sandwich && data.text().isBlank() && element==null)return;
        boolean wall=!sandwich && furniture.currentVariant()!=null && furniture.currentVariant().name().startsWith("wall");
        var layout=BoardTextLayout.of(data.text(),sandwich,large);int width=layout.width();float pixel=layout.pixel();
        int rgb=Colors.VALUES[data.color()];if(!data.glowing())rgb=SignTextState.darken(rgb);
        var config=new LinkedHashMap<String,Object>();config.put("text",data.visibleText(layout.text()).miniMessage(rgb,sandwich));config.put("alignment",data.alignment().name());config.put("line_width",width);
        config.put("scale",List.of(pixel/.025f,pixel/.025f,pixel/.025f));
        config.put("position",List.of(0,layout.bottom()-(wall?.5:0),sandwich?layout.boardDepth():wall?.161:-.339));
        if(sandwich){var q=new Quaternionf().rotateX((float)BoardTextLayout.SLOPE);config.put("rotation",List.of(q.x,q.y,q.z,q.w));}
        config.put("background_color","#00000000");config.put("has_shadow",false);config.put("use_default_background_color",false);
        if(data.glowing())config.put("brightness",Map.of("block_light",15,"sky_light",15));
        var next=(TextDisplayFurnitureElementConfig)TextDisplayFurnitureElementConfig.FACTORY.create(ConfigSection.ofRoot(config));
        var previous=element;element=previous==null?next.create(furniture,next.getPos(furniture)):next.transform(furniture,previous,next.getPos(furniture));
    }
    @Override public void gatherInteractableEntityId(java.util.function.IntConsumer collector){ }
    @Override public void show(Player player){var frame=element;if(frame!=null)frame.show(player);}
    @Override public void hide(Player player){var frame=element;if(frame!=null)frame.hide(player);}
    @Override public void update(Player player){var frame=element;if(frame==null)return;var pos=frame.position;CraftEnginePackets.send(player, EntityUtils.createUpdatePosPacket(frame.entityId,pos.x,pos.y,pos.z,pos.yRot,pos.xRot,false));frame.update(player);}
    @Override public void setCulled(Player player,boolean culled){var frame=element;if(frame!=null)frame.setCulled(player,culled);}
}
