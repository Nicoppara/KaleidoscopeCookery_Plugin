package com.dirges.kaleidoscope.grilling.pantry;

import com.dirges.kaleidoscope.runtime.util.Items;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

public final class VatData {
    public static final String ID = "kaleidoscope_grilling:big_vat";
    private static final NamespacedKey FLUID = new NamespacedKey("kaleidoscope_grilling", "vat_fluid");
    private static final NamespacedKey AMOUNT = new NamespacedKey("kaleidoscope_grilling", "vat_amount");
    private VatData() { }
    public static PantryFluidTank read(ItemStack stack) {
        if (!Items.id(stack).equals(ID) || stack.getAmount() != 1) throw new IllegalArgumentException("Expected one vat");
        if (stack.serializeAsBytes().length > 2_097_152) throw new IllegalArgumentException("Vat data is too large");
        var data = stack.getPersistentDataContainer();
        if (data.has(AMOUNT) && !data.has(AMOUNT, PersistentDataType.INTEGER)) throw new IllegalArgumentException("Invalid vat volume tag");
        String fluid = data.getOrDefault(FLUID, PersistentDataType.STRING, "");
        int amount = data.getOrDefault(AMOUNT, PersistentDataType.INTEGER, 0);
        PantryFluidTank tank = new PantryFluidTank(); tank.restore(fluid, amount); return tank;
    }
    public static ItemStack write(ItemStack template, PantryFluidTank tank) {
        ItemStack stack = template == null ? Items.create(ID, 1) : template.asOne();
        if (stack == null) return null;
        stack.editMeta(meta -> {
            var data = meta.getPersistentDataContainer(); 
            if (tank.amount() == 0) { data.remove(FLUID); data.remove(AMOUNT); }
            else { data.set(FLUID, PersistentDataType.STRING, tank.fluid()); data.set(AMOUNT, PersistentDataType.INTEGER, tank.amount()); }
        });
        return stack;
    }
}
