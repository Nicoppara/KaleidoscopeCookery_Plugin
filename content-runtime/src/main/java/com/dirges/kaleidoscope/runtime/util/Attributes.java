package com.dirges.kaleidoscope.runtime.util;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;

/** Registry keys survived the Bukkit constant rename between 1.21 and 1.21.3. */
public final class Attributes {
    private Attributes() { }
    public static Attribute get(String name){
        for(String key:new String[]{name,"generic."+name,"player."+name}){
            var value=Registry.ATTRIBUTE.get(NamespacedKey.minecraft(key));if(value!=null)return value;
        }
        throw new IllegalStateException("Missing vanilla attribute: "+name);
    }
}
