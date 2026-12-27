package com.dirges.kaleidoscope.runtime.item.component;
import java.util.*;
public record FoodProperties(Map<String,Object> values) {
    public FoodProperties{values=Map.copyOf(values);}
    public int nutrition(){return ((Number)values.getOrDefault("nutrition",0)).intValue();}
    public float saturation(){return ((Number)values.getOrDefault("saturation",0f)).floatValue();}
    public boolean canAlwaysEat(){return Boolean.TRUE.equals(values.get("can_always_eat"));}
    public Builder toBuilder(){return new Builder(values);}
    public static final class Builder {
        private final Map<String,Object> values;
        Builder(Map<String,Object> values){this.values=new LinkedHashMap<>(values);}
        public Builder canAlwaysEat(boolean value){values.put("can_always_eat",value);return this;}
        public FoodProperties build(){return new FoodProperties(values);}
    }
}
