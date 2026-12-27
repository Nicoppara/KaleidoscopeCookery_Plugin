package com.dirges.kaleidoscope.runtime.recipe;

import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.NamespacedKey;
import java.util.*;
import java.util.function.Function;

/** A content-load-local tag cache; matching only sees resolved logical item IDs. */
public final class IngredientSelectors {
    private final Function<String,List<String>> lookup;
    private final Map<String,Set<String>> tags = new HashMap<>();
    public IngredientSelectors(Function<String,List<String>> lookup) { this.lookup=Objects.requireNonNull(lookup); }
    public List<String> tag(String id) {return lookup.apply(id);}
    public static IngredientSelectors ce() {
        return new IngredientSelectors(tag->CraftEngine.instance().itemManager().itemIdsByTag(Key.of(tag)).stream().map(id->id.key().asString()).toList());
    }
    public static Set<String> parse(String group) {
        Set<String> values=new LinkedHashSet<>(Arrays.asList(group.split("\\|")));
        if(values.isEmpty())throw new IllegalArgumentException("Empty ingredient selector");
        for(String value:values)identifier(value.startsWith("#")?value.substring(1):value);
        return Set.copyOf(values);
    }
    public static void identifier(String value) {
        if(NamespacedKey.fromString(value)==null)throw new IllegalArgumentException("Invalid recipe item/tag identifier: "+value);
    }
    public Set<String> resolve(Set<String> choices) {
        Set<String> result=new HashSet<>();
        for(String value:choices){
            if(value.startsWith("#"))result.addAll(tags.computeIfAbsent(value.substring(1),tag->Set.copyOf(lookup.apply(tag))));
            else result.add(value);
        }
        return Set.copyOf(result);
    }
    public List<Set<String>> resolve(List<Set<String>> groups) { return groups.stream().map(this::resolve).toList(); }
}
