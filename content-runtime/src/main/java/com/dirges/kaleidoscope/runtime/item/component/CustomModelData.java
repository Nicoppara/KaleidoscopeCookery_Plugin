package com.dirges.kaleidoscope.runtime.item.component;

import java.util.*;
import org.bukkit.Color;

public record CustomModelData(List<Float> floats,List<Boolean> flags,List<String> strings,List<Color> colors) {
    public CustomModelData{floats=List.copyOf(floats);flags=List.copyOf(flags);strings=List.copyOf(strings);colors=List.copyOf(colors);}
    public static Builder customModelData(){return new Builder();}
    public static final class Builder {
        private final List<Float> floats=new ArrayList<>();private final List<Boolean> flags=new ArrayList<>();private final List<String> strings=new ArrayList<>();private final List<Color> colors=new ArrayList<>();
        public Builder addFloats(List<Float> values){floats.addAll(values);return this;}
        public Builder addFlags(List<Boolean> values){flags.addAll(values);return this;}
        public Builder addStrings(List<String> values){strings.addAll(values);return this;}
        public Builder addColors(List<Color> values){colors.addAll(values);return this;}
        public CustomModelData build(){return new CustomModelData(floats,flags,strings,colors);}
    }
}
