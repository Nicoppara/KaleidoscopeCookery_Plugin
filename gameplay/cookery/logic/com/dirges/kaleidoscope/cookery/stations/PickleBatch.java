package com.dirges.kaleidoscope.cookery.stations;

import java.util.List;
import java.util.Set;

record PickleBatch(String id,int stacks) {
    private static final String NS="kaleidoscope_chinesefood:";
    private static final String SALT=NS+"salt", EGG="minecraft:egg", EYE="minecraft:spider_eye";
    private static final Set<String> INPUTS=Set.of(SALT,EGG,EYE,"minecraft:charcoal","kaleidoscopecookery:lettuce");
    private static final net.momirealms.craftengine.core.util.Key EGGS = net.momirealms.craftengine.core.util.Key.of("c:eggs");
    private static final net.momirealms.craftengine.core.util.Key SALTS = net.momirealms.craftengine.core.util.Key.of("c:salt");

    static String ingredient(net.momirealms.craftengine.core.item.Item item) {
        String id = canonical(item.id().asString());
        if (INPUTS.contains(id)) return id;
        var tags = com.dirges.kaleidoscope.cookery.kitchen.ItemTags.instance();
        if (tags.matchesId(EGGS, item.id()) || item.hasPluginTag(EGGS) || item.hasVanillaTag(EGGS)) return EGG;
        if (tags.matchesId(SALTS, item.id()) || item.hasPluginTag(SALTS) || item.hasVanillaTag(SALTS)) return SALT;
        return id;
    }
    static String canonical(String id) {
        return switch (id) {
            case "minecraft:blue_egg", "minecraft:brown_egg" -> EGG;
            default -> id;
        };
    }
    static boolean accepts(String id){return INPUTS.contains(canonical(id));}
    static PickleBatch match(List<String> slots){
        if(slots.isEmpty() || slots.size()>4)return null;
        if(slots.stream().allMatch(EYE::equals))return new PickleBatch("minecraft:fermented_spider_eye",slots.size());
        if(slots.size()!=3)return null;
        slots=slots.stream().map(PickleBatch::canonical).toList();
        int salt=java.util.Collections.frequency(slots,SALT);
        if(salt==2 && slots.contains(EGG))return new PickleBatch(NS+"salted_egg",1);
        if(salt==2 && slots.contains("kaleidoscopecookery:lettuce"))return new PickleBatch(NS+"chinese_sauerkraut",1);
        if(salt==1 && slots.contains(EGG) && slots.contains("minecraft:charcoal"))return new PickleBatch(NS+"century_egg",1);
        return null;
    }
}
