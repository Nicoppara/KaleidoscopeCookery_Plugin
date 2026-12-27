package com.dirges.kaleidoscope.grilling.consumption;

import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.inventory.ItemStack;
import java.util.Set;

/** Legacy stacks acquire the same native remainder as newly built CE dishes. */
public final class BowlFoods {
    public static final Set<String> IDS = Set.of("kaleidoscope_grilling:braised_chicken_wings", "kaleidoscope_grilling:green_pepper_squid_tentacles",
            "kaleidoscope_grilling:houttuynia_stir_fried_pork", "kaleidoscope_grilling:sugared_tomato",
            "kaleidoscope_grilling:pepper_honey", "kaleidoscope_grilling:potato_beef_stew", "kaleidoscope_grilling:red_sweet_potato_porridge",
            "kaleidoscope_grilling:sour_spicy_noodles");
    private static final Key BOWL = Key.of("minecraft:bowl");
    private BowlFoods() { }
    public static void hydrate(ItemStack stack) {
        var item = ItemStackUtils.wrap(stack);
        if (!IDS.contains(item.id().asString()) || com.dirges.kaleidoscope.runtime.item.component.Components.has(stack,com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes.USE_REMAINDER)) return;
        Item bowl = Item.byId(BOWL);
        if (bowl == null || bowl.isEmpty()) throw new IllegalStateException("Native bowl item is unavailable");
        com.dirges.kaleidoscope.runtime.item.component.Components.set(stack,com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes.USE_REMAINDER,new com.dirges.kaleidoscope.runtime.item.component.UseRemainder(ItemStack.of(org.bukkit.Material.BOWL)));
    }
}
