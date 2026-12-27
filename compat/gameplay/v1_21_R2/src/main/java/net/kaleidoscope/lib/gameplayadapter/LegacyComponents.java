package net.kaleidoscope.lib.gameplayadapter;

import com.google.gson.*;
import java.util.*;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** Keeps newer component data when an old native schema has no equivalent field. */
final class LegacyComponents {
    private static final NamespacedKey STORAGE=new NamespacedKey("kaleidoscope_lib","components_v1");
    private static final Gson JSON=new Gson();
    private LegacyComponents() { }
    static boolean handles(String key){return Set.of("minecraft:custom_model_data").contains(key);}
    @SuppressWarnings("unchecked") private static Map<String,Object> stored(ItemStack item){
        String value=item.getPersistentDataContainer().get(STORAGE,PersistentDataType.STRING);
        if(value==null)return new LinkedHashMap<>();if(value.length()>2_097_152)throw new IllegalArgumentException("Legacy component data too large");
        return new LinkedHashMap<>(JSON.fromJson(value,Map.class));
    }
    static Object get(Adapter bridge,ItemStack item,String key){
        var stored=stored(item);if(stored.containsKey(key))return stored.get(key);
        if(key.equals("minecraft:consumable")){
            Object value=bridge.component(item,"minecraft:food");if(!(value instanceof Map<?,?> food))return null;
            var result=new LinkedHashMap<String,Object>();result.put("consume_seconds",food.containsKey("eat_seconds")?food.get("eat_seconds"):1.6f);result.put("animation","eat");return result;
        }
        if(key.equals("minecraft:use_remainder")){
            Object value=bridge.component(item,"minecraft:food");return value instanceof Map<?,?> food?food.get("using_converts_to"):null;
        }
        if(key.equals("minecraft:custom_model_data")){var meta=item.getItemMeta();return meta.hasCustomModelData()?Map.of("floats",List.of(meta.getCustomModelData())):null;}
        return null;
    }
    @SuppressWarnings("unchecked") static void set(Adapter bridge,ItemStack item,String key,Object value){
        if(!handles(key))throw new UnsupportedOperationException("Unknown native component: "+key);
        var stored=stored(item);if(value==null)stored.remove(key);else stored.put(key,value);
        var meta=item.getItemMeta();if(stored.isEmpty())meta.getPersistentDataContainer().remove(STORAGE);else meta.getPersistentDataContainer().set(STORAGE,PersistentDataType.STRING,JSON.toJson(stored));item.setItemMeta(meta);
        if(key.equals("minecraft:custom_model_data")&&value instanceof Map<?,?> model&&model.get("colors") instanceof List<?> colors&&!colors.isEmpty()&&colors.getFirst() instanceof Number rgb){
            var colored=item.getItemMeta();var color=org.bukkit.Color.fromRGB(rgb.intValue()&0xFFFFFF);
            if(colored instanceof org.bukkit.inventory.meta.LeatherArmorMeta armor){armor.setColor(color);item.setItemMeta(armor);}
            else if(colored instanceof org.bukkit.inventory.meta.PotionMeta potion){potion.setColor(color);item.setItemMeta(potion);}
        }
    }
}
