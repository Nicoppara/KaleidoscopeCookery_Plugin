package com.dirges.kaleidoscope.nether.equipment;

import com.dirges.kaleidoscope.runtime.plugin.ItemSectionIndex;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.*;
import org.bukkit.enchantments.Enchantment;
import java.nio.file.Path;
import java.util.*;

/** CE owns recipe data; the native anvil owns slots, experience, material payment and cancellation. */
public final class BootUpgradeRecipes extends ItemSectionIndex<String, BootUpgradeRecipes.Upgrade, Map<String, BootUpgradeRecipes.Upgrade>> {
    public record Upgrade(Enchantment enchantment,int level,int experience,int materials){}
    public BootUpgradeRecipes() {
        super("kaleidoscope_nether:boot_anvil_upgrades", "nether boot anvil upgrades", Map.of());
    }

    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection section){
        Key ingredient=section.getNonNullIdentifier("ingredient");var stack=Item.byId(ingredient);if(stack==null||stack.isEmpty())throw new IllegalArgumentException("Unknown boot-upgrade ingredient: "+ingredient);
        Key enchantment=section.getNonNullIdentifier("enchantment");var enchant=Registry.ENCHANTMENT.get(NamespacedKey.fromString(enchantment.asString()));
        if (enchant == null) {
            Bukkit.getLogger().warning("Cannot load boot upgrade " + id + " from " + path
                    + ": missing enchantment " + enchantment + "; check the native datapack and restart.");
            return;
        }
        int level=section.getInt("level",1),experience=section.getInt("experience_cost",1),materials=section.getInt("material_cost",1);
        if(level<1||level>enchant.getMaxLevel()||experience<1||experience>39||materials<1||materials>64)throw new IllegalArgumentException("Invalid boot anvil upgrade");
        if(pending.putIfAbsent(ingredient.asString(),new Upgrade(enchant,level,experience,materials))!=null)throw new IllegalArgumentException("Overlapping boot-upgrade ingredient");
    }
    @Override protected Map<String, Upgrade> compileIndex() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(pending));
    }

    public Upgrade find(String ingredient) { return index().get(ingredient); }
    public Map<String, Upgrade> recipes() { return index(); }
}
