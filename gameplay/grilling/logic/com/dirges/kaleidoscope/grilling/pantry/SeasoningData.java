package com.dirges.kaleidoscope.grilling.pantry;

import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.grilling.skewers.SkewerModelState;
import com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes;
import com.dirges.kaleidoscope.runtime.item.component.CustomModelData;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.util.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import java.util.*;

public final class SeasoningData {
    private static final NamespacedKey INGREDIENTS = new NamespacedKey("kaleidoscope_grilling", "seasoning");
    private static final NamespacedKey USES = new NamespacedKey("kaleidoscope_grilling", "seasoning_uses");
    private static final NamespacedKey VARIANT = new NamespacedKey("kaleidoscope_grilling", "seasoning_variant");
    private static final NamespacedKey LORE = new NamespacedKey("kaleidoscope_grilling", "seasoning_lore");
    private static final Set<String> BOTTLES = Set.of("kaleidoscope_grilling:empty_seasoning_bottle", "kaleidoscope_grilling:pending_seasoning", "kaleidoscope_grilling:special_seasoning");
    private SeasoningData() { }

    public static List<String> ingredients(ItemStack item) {
        String value = item.getPersistentDataContainer().getOrDefault(INGREDIENTS, PersistentDataType.STRING, "");
        if (value.isEmpty()) return List.of();
        if (value.length() > 4096) throw new IllegalArgumentException("Seasoning data is too large");
        List<String> result = List.of(value.split(",", -1));
        validate(result); return result;
    }

    public static void ingredients(ItemStack item, List<String> values) {
        validate(values);
        item.editMeta(meta -> meta.getPersistentDataContainer().set(INGREDIENTS, PersistentDataType.STRING, String.join(",", values)));
    }

    private static void validate(List<String> ingredients) {
        if (ingredients.size() > SeasoningModifiers.CAPACITY || ingredients.stream().anyMatch(id -> id == null || NamespacedKey.fromString(id) == null)) throw new IllegalArgumentException("Invalid seasoning ingredients");
    }
    public static boolean bottle(ItemStack item) { return BOTTLES.contains(Items.id(item)); }
    public static boolean hasData(ItemStack item) { return item.getPersistentDataContainer().has(INGREDIENTS); }
    public static boolean finished(ItemStack item) { return Items.id(item).equals("kaleidoscope_grilling:special_seasoning"); }
    public static int used(ItemStack item) { return Math.clamp(item.getPersistentDataContainer().getOrDefault(USES, PersistentDataType.INTEGER, 0), 0, SeasoningModifiers.MAX_USES); }
    public static int variant(ItemStack item) { return Math.clamp(item.getPersistentDataContainer().getOrDefault(VARIANT, PersistentDataType.INTEGER, 0), 0, 7); }
    public static ItemStack append(ItemStack bottle, String ingredient, KaleidoscopeGrillingPlugin plugin) {
        if (!bottle(bottle) || bottle.getAmount()!=1 || finished(bottle) || !plugin.seasonings().accepts(ingredient)) return null;
        List<String> values = new ArrayList<>(ingredients(bottle));
        if (values.size() >= SeasoningModifiers.CAPACITY) return null;
        values.add(ingredient);
        ItemStack result=bottle.asOne();ingredients(result,values);
        if(Items.id(result).equals("kaleidoscope_grilling:empty_seasoning_bottle")&&plugin.seasonings().hasBase(values))return pending(result,plugin);
        refresh(result, plugin); return result;
    }
    public static ItemStack pending(ItemStack bottle,KaleidoscopeGrillingPlugin plugin){
        if(!Items.id(bottle).equals("kaleidoscope_grilling:empty_seasoning_bottle")||bottle.getAmount()!=1||!plugin.seasonings().hasBase(ingredients(bottle)))return null;
        ItemStack result=changeType(bottle,"kaleidoscope_grilling:pending_seasoning");if(result!=null)refresh(result,plugin);return result;
    }
    private static ItemStack changeType(ItemStack original,String id){
        ItemStack defaults=Items.create(id,1);if(defaults==null)return null;List<Component> custom=customLore(original);var next=ItemStackUtils.wrap(original.asOne()).customId(Key.of(id));var base=ItemStackUtils.wrap(defaults);
        next.removeComponent("minecraft:damage");next.removeComponent("minecraft:max_damage");
        for(String component:List.of("minecraft:item_name","minecraft:item_model","minecraft:max_stack_size","minecraft:food","minecraft:consumable","minecraft:use_remainder","minecraft:max_damage","minecraft:damage")){
            var value=base.getComponentAsJson(component);if(value==null)next.removeComponent(component);else next.setJsonComponent(component,value);
        }
        ItemStack result=(ItemStack)next.platformItem();result.editMeta(meta->{meta.lore(custom.isEmpty()?null:custom);meta.getPersistentDataContainer().remove(LORE);});return result;
    }
    public static ItemStack finish(ItemStack pending, KaleidoscopeGrillingPlugin plugin) {
        if (!Items.id(pending).equals("kaleidoscope_grilling:pending_seasoning")||pending.getAmount()!=1) throw new IllegalArgumentException("Only one pending seasoning bottle can be shaken");
        List<String> values = ingredients(pending);
        ItemStack result = changeType(pending,"kaleidoscope_grilling:special_seasoning");
        if (result == null) return null;
        ingredients(result, values);
        result.editMeta(meta -> { meta.getPersistentDataContainer().set(USES, PersistentDataType.INTEGER, 0);
            meta.getPersistentDataContainer().set(VARIANT, PersistentDataType.INTEGER, java.util.concurrent.ThreadLocalRandom.current().nextInt(8)); });
        refresh(result, plugin); return result;
    }
    public static ItemStack afterUse(ItemStack held, int affected, KaleidoscopeGrillingPlugin plugin) {
        if (!finished(held)||held.getAmount()!=1) throw new IllegalArgumentException("Only one finished seasoning has usage charges");
        int used = SeasoningModifiers.usedAfter(used(held), affected);
        if (used == SeasoningModifiers.MAX_USES)return emptied(held,plugin);
        ItemStack result = held.asOne();
        result.editMeta(meta -> meta.getPersistentDataContainer().set(USES, PersistentDataType.INTEGER, used));
        refresh(result, plugin); return result;
    }
    public static boolean clearable(ItemStack item){if(!bottle(item)||item.getAmount()!=1)return false;var values=ingredients(item);return !Items.id(item).equals("kaleidoscope_grilling:empty_seasoning_bottle")||!values.isEmpty();}
    public static ItemStack clear(ItemStack original,KaleidoscopeGrillingPlugin plugin){return clearable(original)?emptied(original,plugin):null;}
    private static ItemStack emptied(ItemStack original,KaleidoscopeGrillingPlugin plugin){
        ItemStack empty=changeType(original,"kaleidoscope_grilling:empty_seasoning_bottle");if(empty==null)return null;
        empty.editMeta(meta->{var tags=meta.getPersistentDataContainer();tags.remove(INGREDIENTS);tags.remove(USES);tags.remove(VARIANT);});refresh(empty,plugin);return empty;
    }
    public static void refresh(ItemStack item, KaleidoscopeGrillingPlugin plugin) {
        if (!bottle(item)) return;
        List<Component> custom=customLore(item);
        List<String> ingredients = ingredients(item);
        List<Integer> colors = new ArrayList<>();
        for (String id : ingredients) colors.addAll(plugin.seasonings().colors(id));
        while (colors.size() < 16) colors.add(0xffffff);
        var wrapped = ItemStackUtils.wrap(item);
        var previous=com.dirges.kaleidoscope.runtime.item.component.Components.get(item,DataComponentTypes.CUSTOM_MODEL_DATA);var model=CustomModelData.customModelData();
        model.addFloats(SkewerModelState.prefix(previous==null?List.of():previous.floats(),List.of((float)ingredients.size(),(float)variant(item),(float)SeasoningModifiers.remainingLayers(used(item)))));
        model.addColors(SkewerModelState.prefix(previous==null?List.of():previous.colors(),colors.stream().map(org.bukkit.Color::fromRGB).toList()));
        if(previous!=null){model.addStrings(previous.strings());model.addFlags(previous.flags());}
        if (finished(item)) { wrapped.setJavaComponent("minecraft:max_damage", SeasoningModifiers.MAX_USES); wrapped.setJavaComponent("minecraft:damage", used(item)); }
        ItemStack display=(ItemStack)wrapped.platformItem();com.dirges.kaleidoscope.runtime.item.component.Components.set(display,DataComponentTypes.CUSTOM_MODEL_DATA,model.build());item.setItemMeta(display.getItemMeta());
        List<Component> lore = new ArrayList<>();
        if (finished(item)) lore.add(Component.text("剩余调味次数：" + (16 - used(item)) + "/16", NamedTextColor.GRAY));
        else {
            lore.add(Component.text("调料：" + ingredients.size() + "/8", NamedTextColor.GRAY));
            var missing = plugin.seasonings().bases().stream().filter(id -> !ingredients.contains(id)).toList();
            lore.add(Component.text(missing.isEmpty() && !ingredients.isEmpty() ? "拿起后持续右键4秒摇匀" : "需要青椒粉、花椒和洋葱粉三种基料", missing.isEmpty() ? NamedTextColor.YELLOW : NamedTextColor.RED));
        }
        for (String id : ingredients) {
            ItemStack ingredient = Items.create(id, 1);
            lore.add(Component.text("- ", NamedTextColor.DARK_GRAY).append(ingredient == null ? Component.text(id) : com.dirges.kaleidoscope.runtime.util.ItemData.name(ingredient)));
        }
        List<Component> generated=lore.stream().map(line->line.decoration(TextDecoration.ITALIC,false)).toList();var combined=new ArrayList<>(generated);combined.addAll(custom);
        item.editMeta(meta->meta.lore(combined));
        String marker=String.join("\n",item.getItemMeta().lore().subList(0,generated.size()).stream().map(GsonComponentSerializer.gson()::serialize).toList());
        com.dirges.kaleidoscope.runtime.util.ItemData.edit(item,tags->tags.set(LORE,PersistentDataType.STRING,marker));
    }
    private static List<Component> customLore(ItemStack item){
        var lore=item.getItemMeta().lore();if(lore==null)return List.of();var remaining=new ArrayList<>(lore);String marker=item.getPersistentDataContainer().get(LORE,PersistentDataType.STRING);
        if(marker!=null){
            if(marker.length()>262144)return remaining;var owned=marker.split("\n",-1);if(owned.length>10)return remaining;
            var encoded=new ArrayList<>(remaining.stream().map(GsonComponentSerializer.gson()::serialize).toList());for(String line:owned){int index=encoded.indexOf(line);if(index>=0){encoded.remove(index);remaining.remove(index);}}return remaining;
        }
        if(lore.isEmpty()||!(lore.getFirst() instanceof TextComponent first)||!NamedTextColor.GRAY.equals(first.color())||first.decoration(TextDecoration.ITALIC)!=TextDecoration.State.FALSE)return remaining;
        int header,count;String text=first.content();
        if(text.matches("调料：[0-8]/8")){header=2;count=Character.digit(text.charAt(3),10);if(lore.size()<2||!(lore.get(1) instanceof TextComponent second)||!Set.of("拿起后持续右键4秒摇匀","需要青椒粉、花椒和洋葱粉三种基料").contains(second.content()))return remaining;}
        else if(text.matches("剩余调味次数：(1[0-6]|[0-9])/16")){header=1;count=ingredients(item).size();}
        else return remaining;
        if(lore.size()<header+count)return remaining;
        for(int index=header;index<header+count;index++)if(!(lore.get(index) instanceof TextComponent line)||!line.content().equals("- ")||!NamedTextColor.DARK_GRAY.equals(line.color())||line.decoration(TextDecoration.ITALIC)!=TextDecoration.State.FALSE)return remaining;
        return List.copyOf(lore.subList(header+count,lore.size()));
    }

    public static void apply(LivingEntity player, ItemStack food, KaleidoscopeGrillingPlugin plugin) {
        List<String> values = ingredients(food);
        var counts = plugin.seasonings().summarize(values);
        int multiplier = SeasoningModifiers.multiplier(counts.duration());
        int duration = 3600 * multiplier;
        apply(player, counts.speed(), PotionEffectType.SPEED, duration);
        apply(player, counts.strength(), PotionEffectType.STRENGTH, duration);
        long totem = counts.totem();
        if (totem > 0) {
            if(plugin.effects().has(player.getUniqueId(), "kaleidoscope_grilling:heavy_metal_poisoning"))plugin.advancements().award(player,"metal_tolerance_failed");
            else plugin.effects().apply(player, "kaleidoscope_grilling:heavy_metal", duration, SeasoningModifiers.amplifier(totem));
        }
        long dragon = counts.vitality();
        if (dragon > 0) plugin.effects().apply(player, "kaleidoscope_grilling:dragon_blood", duration, SeasoningModifiers.amplifier(dragon));
        if (counts.numbness() >= 4)
            plugin.effects().apply(player, "kaleidoscope_grilling:numb", 900 * multiplier, 0);
    }

    private static void apply(LivingEntity player, long count, PotionEffectType type, int duration) {
        if (count > 0) player.addPotionEffect(new PotionEffect(type, duration, SeasoningModifiers.amplifier(count)));
    }
}
