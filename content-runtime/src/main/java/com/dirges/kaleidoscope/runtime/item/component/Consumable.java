package com.dirges.kaleidoscope.runtime.item.component;

import java.util.*;
import net.kyori.adventure.key.Key;

/** Portable component value; unknown codec fields survive a read/modify/write. */
public record Consumable(Map<String,Object> values) {
    public Consumable{values=Map.copyOf(values);}
    public float consumeSeconds(){return ((Number)values.getOrDefault("consume_seconds",1.6f)).floatValue();}
    public ItemUseAnimation animation(){return ItemUseAnimation.valueOf(values.getOrDefault("animation","eat").toString().toUpperCase(Locale.ROOT));}
    public Key sound(){Object sound=values.getOrDefault("sound","minecraft:entity.generic.eat");if(sound instanceof Map<?,?> map)sound=map.get("sound_id");return Key.key(sound.toString());}
    public boolean hasConsumeParticles(){return !Boolean.FALSE.equals(values.get("has_consume_particles"));}
    public List<?> consumeEffects(){return (List<?>)values.getOrDefault("on_consume_effects",List.of());}
    public Builder toBuilder(){return new Builder(values);}
    public static Builder consumable(){return new Builder(Map.of());}
    public static final class Builder {
        private final Map<String,Object> values;
        Builder(Map<String,Object> values){this.values=new LinkedHashMap<>(values);}
        public Builder consumeSeconds(float value){values.put("consume_seconds",value);return this;}
        public Builder animation(ItemUseAnimation value){values.put("animation",value.name().toLowerCase(Locale.ROOT));return this;}
        public Builder sound(Key value){values.put("sound",value.asString());return this;}
        public Builder hasConsumeParticles(boolean value){values.put("has_consume_particles",value);return this;}
        public Consumable build(){return new Consumable(values);}
    }
}
