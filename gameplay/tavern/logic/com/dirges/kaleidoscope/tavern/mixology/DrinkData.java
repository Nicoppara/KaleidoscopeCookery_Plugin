package com.dirges.kaleidoscope.tavern.mixology;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import java.util.List;
import java.util.ArrayList;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.util.Key;

public final class DrinkData {
    private static final NamespacedKey QUALITY = new NamespacedKey("kaleidoscope_tavern", "brew_level");
    private static final NamespacedKey BREWER = new NamespacedKey("kaleidoscope_tavern", "brewer_name");
    private static final NamespacedKey YEAR = new NamespacedKey("kaleidoscope_tavern", "brew_year");
    private DrinkData() { }

    public static BrewOrigin origin(ItemStack stack) {
        var pdc = stack.getPersistentDataContainer();
        return new BrewOrigin(pdc.getOrDefault(BREWER, PersistentDataType.STRING, ""),
                pdc.getOrDefault(YEAR, PersistentDataType.INTEGER, 0));
    }

    public static void origin(ItemStack stack, BrewOrigin origin) {
        if (origin == null || origin.equals(BrewOrigin.UNKNOWN)) return;
        var previous = origin(stack);
        stack.editMeta(meta -> {
            var data = meta.getPersistentDataContainer();
            var lore = meta.lore() == null ? new ArrayList<Component>() : new ArrayList<>(meta.lore());
            lore.removeAll(originLines(previous));
            lore.addAll(originLines(origin));
            if (!origin.brewer().isEmpty()) data.set(BREWER, PersistentDataType.STRING, origin.brewer());
            else data.remove(BREWER);
            if (origin.year() > 0) data.set(YEAR, PersistentDataType.INTEGER, origin.year());
            else data.remove(YEAR);
            meta.lore(lore);
        });
    }

    private static List<Component> originLines(BrewOrigin value) {
        var lines = new ArrayList<Component>(2);
        if (!value.brewer().isEmpty()) lines.add(Component.text("酿造者　"+value.brewer(), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        if (value.year() > 0) lines.add(Component.text("酿造年份　第 "+value.year()+" 年", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        return lines;
    }
    private static DrinkBehavior behavior(String id){
        var block=CraftEngineBlocks.byId(Key.of(id));
        return block==null?null:block.defaultState().behavior().getFirst(DrinkBehavior.class);
    }
    public static boolean isDrink(String id){return behavior(id)!=null;}
    public static boolean bottled(AddonPlugin plugin,String id) {
        var behavior=behavior(id);
        return behavior!=null?behavior.bottled:plugin.getConfig().getStringList("bottled-drinks").contains(id);
    }

    public static int quality(ItemStack item) {
        return Math.clamp(item.getPersistentDataContainer().getOrDefault(QUALITY, PersistentDataType.INTEGER, 0), 0, 6);
    }

    /** World Liquor items obtained directly from CE carry no brew tag. */
    public static int qualityOrDefault(ItemStack item, String id) {
        if (item.getPersistentDataContainer().has(QUALITY, PersistentDataType.INTEGER)) return quality(item);
        return id.startsWith("kaleidoscope_world_liquor:") || id.startsWith("smc:") ? 3 : 0;
    }

    public static void quality(ItemStack item, int level) {
        int value = Math.clamp(level, 0, 6);
        item.editMeta(meta -> {
            int previous=meta.getPersistentDataContainer().getOrDefault(QUALITY,PersistentDataType.INTEGER,0);
            meta.lore(qualityLore(meta.lore(),previous,value));
            meta.getPersistentDataContainer().set(QUALITY, PersistentDataType.INTEGER, value);
        });
    }
    static List<Component> qualityLore(List<Component> existing,int previous,int value) {
        var lore=existing==null?new ArrayList<Component>():new ArrayList<>(existing);
        int line=previous>0?lore.indexOf(qualityLine(previous)):-1;
        if(line<0&&previous>0)line=lore.indexOf(Component.text("发酵品质："+previous+"/6"));
        if(value<=0){if(line>=0)lore.remove(line);}
        else if(line>=0)lore.set(line,qualityLine(value));else lore.add(qualityLine(value));
        return List.copyOf(lore);
    }
    static Component qualityLine(int value){
        return Component.translatable("tooltip.kaleidoscope_tavern.bottle_block.brew_level",
                Component.translatable("message.kaleidoscope_tavern.barrel.brew_level."+value))
                .color(NamedTextColor.GRAY).decoration(TextDecoration.ITALIC,false);
    }
}
