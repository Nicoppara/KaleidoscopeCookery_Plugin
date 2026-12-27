package com.dirges.kaleidoscope.grilling.skewers;

import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import org.bukkit.inventory.ItemStack;
import com.google.gson.JsonObject;

/** Numeric rules from SecretSkewerItem; saturation is stored as points in modern food components. */
public final class SkewerFoodComponents {
    private SkewerFoodComponents() { }
    private static JsonObject component(ItemStack stack) {
        var component = ItemStackUtils.wrap(stack).getComponentAsJson("minecraft:food");
        if (component == null || !component.isJsonObject()) return null;
        return component.getAsJsonObject();
    }

    public static SkewerFoodValues food(ItemStack stack) {
        var data = component(stack);
        if (data == null) return null;
        var nutrition = data.get("nutrition");
        var saturation = data.get("saturation");
        return new SkewerFoodValues(nutrition == null ? 0 : nutrition.getAsInt(),
                saturation == null ? 0 : saturation.getAsDouble());
    }
    public static boolean edible(ItemStack stack) { return stack != null && !stack.isEmpty() && food(stack) != null; }
}
