package com.dirges.kaleidoscope.grilling.pantry;

import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import java.util.List;

public final class OilPressTools {
    private OilPressTools(){ }
    public static int progress(ItemStack stack,List<String> selectors){
        if(stack==null||stack.isEmpty())return 0;
        if(switch(stack.getType()){case ANVIL,CHIPPED_ANVIL,DAMAGED_ANVIL->true;default->false;})return 4;
        var item=ItemStackUtils.wrap(stack);
        String id = null;
        for(String selector:selectors){
            if (!selector.startsWith("#")) {
                if (id == null) id = item.id().asString();
                if (id.equals(selector)) return 1;
                continue;
            }
            var tag=NamespacedKey.fromString(selector.substring(1));
            // CE plugin tags resolve logical IDs; native tags on a carrier must not leak into custom items.
            if(tag!=null&&item.hasPluginTag(Key.of(tag.toString())))return 1;
        }
        return 0;
    }
}
