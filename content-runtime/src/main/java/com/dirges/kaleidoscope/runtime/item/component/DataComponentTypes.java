package com.dirges.kaleidoscope.runtime.item.component;

import java.util.*;
import java.util.function.Function;
import org.bukkit.Color;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;

public final class DataComponentTypes {
    private DataComponentTypes() { }
    public record Type<T>(String key,Function<Object,T> read,Function<T,Object> write) { }
    @SuppressWarnings("unchecked") private static Map<String,Object> map(Object value){return (Map<String,Object>)value;}
    public static final Type<Consumable> CONSUMABLE=new Type<>("consumable",v->new Consumable(map(v)),Consumable::values);
    public static final Type<FoodProperties> FOOD=new Type<>("food",v->new FoodProperties(map(v)),FoodProperties::values);
    public static final Type<CustomModelData> CUSTOM_MODEL_DATA=new Type<>("custom_model_data",v->{
        if(v instanceof Number number)return new CustomModelData(List.of(number.floatValue()),List.of(),List.of(),List.of());
        var m=map(v);return new CustomModelData(((List<?>)m.getOrDefault("floats",List.of())).stream().map(n->((Number)n).floatValue()).toList(),
            ((List<?>)m.getOrDefault("flags",List.of())).stream().map(Boolean.class::cast).toList(),((List<?>)m.getOrDefault("strings",List.of())).stream().map(Object::toString).toList(),
            ((List<?>)m.getOrDefault("colors",List.of())).stream().map(n->Color.fromRGB(((Number)n).intValue())).toList());
    },v->Map.of("floats",v.floats(),"flags",v.flags(),"strings",v.strings(),"colors",v.colors().stream().map(Color::asRGB).toList()));
    public static final Type<ItemContainerContents> CONTAINER=new Type<>("container",v->{
        var entries=(List<?>)v;var contents=new ArrayList<org.bukkit.inventory.ItemStack>();
        for(Object raw:entries){var entry=map(raw);int slot=((Number)entry.getOrDefault("slot",contents.size())).intValue();if(slot<0||slot>255)throw new IllegalArgumentException("Invalid container slot");while(contents.size()<=slot)contents.add(org.bukkit.inventory.ItemStack.empty());contents.set(slot,NativeGameplay.bridge().decodeItem(entry.get("item")));}
        return new ItemContainerContents(contents);
    },v->{var entries=new ArrayList<Object>();var contents=v.contents();for(int i=0;i<contents.size();i++)if(!contents.get(i).isEmpty())entries.add(Map.of("slot",i,"item",NativeGameplay.bridge().encodeItem(contents.get(i))));return entries;});
    public static final Type<UseRemainder> USE_REMAINDER=new Type<>("use_remainder",v->new UseRemainder(NativeGameplay.bridge().decodeItem(v)),v->NativeGameplay.bridge().encodeItem(v.transformInto()));
    private static Type<Integer> number(String key){return new Type<>(key,v->((Number)v).intValue(),v->v);}
    private static Type<Object> raw(String key){return new Type<>(key,Function.identity(),Function.identity());}
    public static final Type<Integer> MAX_STACK_SIZE=number("max_stack_size"),MAX_DAMAGE=number("max_damage"),DAMAGE=number("damage");
    public static final Type<Object> UNBREAKABLE=raw("unbreakable"),EQUIPPABLE=raw("equippable");
}
