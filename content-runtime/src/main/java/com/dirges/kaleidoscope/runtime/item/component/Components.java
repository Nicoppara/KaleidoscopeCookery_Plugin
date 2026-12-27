package com.dirges.kaleidoscope.runtime.item.component;

import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import org.bukkit.inventory.ItemStack;

/** Exact-version native component codecs provide the version boundary. */
public final class Components {
    private Components() { }
    public static <T> T get(ItemStack item,DataComponentTypes.Type<T> type){
        if(item==null||item.isEmpty())return null;
        Object value=com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().component(item,"minecraft:"+type.key());return value==null?null:type.read().apply(value);
    }
    public static <T> T getOrDefault(ItemStack item,DataComponentTypes.Type<T> type,T fallback){var value=get(item,type);return value==null?fallback:value;}
    public static boolean has(ItemStack item,DataComponentTypes.Type<?> type){return get(item,type)!=null;}
    public static <T> void set(ItemStack item,DataComponentTypes.Type<T> type,T value){
        com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().component(item,"minecraft:"+type.key(),type.write().apply(value));
    }
    public static void unset(ItemStack item,DataComponentTypes.Type<?> type){com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().component(item,"minecraft:"+type.key(),null);}
    public static Object nativeValue(Object item,String key){var bridge=com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge();return bridge.component(bridge.mirrorItem(item),key);}
    public static void nativeValue(Object item,String key,Object value){var bridge=com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge();bridge.component(bridge.mirrorItem(item),key,value);}
}
