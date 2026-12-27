package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes;
import com.dirges.kaleidoscope.runtime.item.component.ItemContainerContents;
import com.dirges.kaleidoscope.runtime.item.component.CustomModelData;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import org.bukkit.inventory.ItemStack;
import java.util.*;

public final class SkewerPlateData {
    public static final String ID = "kaleidoscope_grilling:skewer_plate";
    private SkewerPlateData() { }
    public static boolean plate(ItemStack stack) { return Items.id(stack).equals(ID); }
    public static boolean skewer(ItemStack stack, KaleidoscopeGrillingPlugin plugin) {
        String id = Items.id(stack);
        if(id.equals(ID))return false;
        return SkewerEating.animated(stack) || plugin.skewers().skewer(stack);
    }
    public static List<ItemStack> read(ItemStack plate, KaleidoscopeGrillingPlugin plugin) {
        if (!plate(plate) || plate.getAmount() != 1) throw new IllegalArgumentException("Expected one packed plate");
        var container = com.dirges.kaleidoscope.runtime.item.component.Components.get(plate,DataComponentTypes.CONTAINER);
        List<ItemStack> contents = container == null ? List.of() : container.contents().stream().filter(item -> !item.isEmpty()).toList();
        validate(contents, plugin);
        if (plate.serializeAsBytes().length > 2_097_152) throw new IllegalArgumentException("Skewer plate data is too large");
        for (ItemStack item : contents) if (SkewerData.secret(item)) SkewerData.effective(item);
        return contents.stream().map(ItemStack::asOne).toList();
    }
    private static void validate(List<ItemStack> values, KaleidoscopeGrillingPlugin plugin) {
        if (values.size() > SkewerPlateModel.CAPACITY || values.stream().anyMatch(item -> item.getAmount() != 1 || !skewer(item, plugin)))
            throw new IllegalArgumentException("Invalid skewer plate contents");
    }
    public static int highest(List<ItemStack> values) {
        return SkewerPlateModel.highest(values.stream().map(item -> { var food = SkewerFoodComponents.food(item); return food == null ? Integer.MIN_VALUE : food.nutrition(); }).toList());
    }
    public static ItemStack create(List<ItemStack> values, KaleidoscopeGrillingPlugin plugin) {
        ItemStack base = Items.create(ID, 1); return base == null ? null : write(base, values, plugin);
    }
    public static ItemStack write(ItemStack base, List<ItemStack> values, KaleidoscopeGrillingPlugin plugin) {
        validate(values, plugin); List<Component> custom = customLore(base); ItemStack result = base.asOne();
        long generation=plugin.contentGeneration();
        values=values.stream().map(ItemStack::asOne).toList();for(var value:values)plugin.skewerVisuals().refresh(value);
        com.dirges.kaleidoscope.runtime.item.component.Components.set(result,DataComponentTypes.CONTAINER, ItemContainerContents.containerContents(values));
        int selected = highest(values); var food = selected < 0 ? null : SkewerFoodComponents.food(values.get(selected));
        var item = ItemStackUtils.wrap(result);
        item.setJavaComponent("minecraft:food", Map.of("nutrition", food == null ? 1 : food.nutrition(), "saturation", food == null ? 0 : food.saturation(),
                "can_always_eat", plugin.getConfig().getBoolean("skewers.allow-full-hunger", true)));
        result = (ItemStack) item.platformItem();
        var previous=com.dirges.kaleidoscope.runtime.item.component.Components.get(result,DataComponentTypes.CUSTOM_MODEL_DATA);var data=plugin.skewerVisuals().plateData(values,generation);var model=CustomModelData.customModelData();
        model.addFloats(SkewerModelState.prefix(previous==null?List.of():previous.floats(),data.floats()));
        model.addStrings(SkewerModelState.prefix(previous==null?List.of():previous.strings(),data.strings()));
        model.addColors(SkewerModelState.prefix(previous==null?List.of():previous.colors(),data.colors().stream().map(org.bukkit.Color::fromRGB).toList()));
        if(previous!=null)model.addFlags(previous.flags());com.dirges.kaleidoscope.runtime.item.component.Components.set(result,DataComponentTypes.CUSTOM_MODEL_DATA,model.build());
        plugin.skewerVisuals().markPlate(result,data);
        List<Component> lore = new ArrayList<>();
        lore.add(Component.translatable("tooltip.kaleidoscope_grilling.skewer_plate.count", Component.text(values.size()), Component.text(SkewerPlateModel.CAPACITY)).color(NamedTextColor.GRAY));
        lore.add(Component.translatable("tooltip.kaleidoscope_grilling.skewer_plate.use").color(NamedTextColor.YELLOW));
        lore.add(Component.translatable("tooltip.kaleidoscope_grilling.skewer_plate.place").color(NamedTextColor.DARK_GRAY));
        for (ItemStack skewer : values) lore.add(Component.text("- ", NamedTextColor.DARK_GRAY).append(com.dirges.kaleidoscope.runtime.util.ItemData.name(skewer)));
        lore.addAll(custom);
        result.editMeta(meta -> meta.lore(lore.stream().map(line -> line.decoration(TextDecoration.ITALIC, false)).toList()));
        if (result.serializeAsBytes().length > 2_097_152) throw new IllegalArgumentException("Skewer plate data is too large");
        return result;
    }
    private static List<Component> customLore(ItemStack stack) {
        var lore = stack.getItemMeta().lore(); if (lore == null) return List.of();
        String[] keys = {"count", "use", "place"}; boolean generated = lore.size() >= 3;
        for (int index = 0; generated && index < 3; index++) generated = lore.get(index) instanceof net.kyori.adventure.text.TranslatableComponent line
                && line.key().equals("tooltip.kaleidoscope_grilling.skewer_plate." + keys[index]);
        if (!generated) return List.copyOf(lore);
        var container = com.dirges.kaleidoscope.runtime.item.component.Components.get(stack,DataComponentTypes.CONTAINER); int size = container == null ? 0 : (int) container.contents().stream().filter(item -> !item.isEmpty()).count();
        return List.copyOf(lore.subList(Math.min(lore.size(), 3 + size), lore.size()));
    }
    public static ItemStack template(ItemStack packed) {
        ItemStack result = packed.asOne(); List<Component> lore = customLore(result);
        result.editMeta(meta -> meta.lore(lore.isEmpty() ? null : lore)); com.dirges.kaleidoscope.runtime.item.component.Components.unset(result,DataComponentTypes.CONTAINER); return result;
    }
}
