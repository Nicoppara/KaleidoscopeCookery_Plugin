package com.dirges.kaleidoscope.nether.equipment;

import com.dirges.kaleidoscope.runtime.util.Items;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import org.bukkit.Bukkit;
import com.dirges.kaleidoscope.runtime.compat.ItemComponentAccess;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.PrepareAnvilEvent;

public final class BootAnvilListener implements Listener {
    private final BootUpgradeRecipes recipes;
    public BootAnvilListener(BootUpgradeRecipes recipes){this.recipes=recipes;}
    // CE's earlier HIGHEST listener rejects mixed custom IDs before this explicit source upgrade is supplied.
    @EventHandler(priority=EventPriority.HIGHEST) public void prepare(PrepareAnvilEvent event){
        if(!(event.getView().getPlayer() instanceof Player player)||!Bukkit.isOwnedByCurrentRegion(player))return;
        var left=event.getInventory().getItem(0);var right=event.getInventory().getItem(1);
        if(left==null||left.isEmpty()||right==null||right.isEmpty())return;
        Object component = ItemComponentAccess.getJavaComponent(left, DataComponentKeys.EQUIPPABLE);
        if (!(component instanceof java.util.Map<?,?> equipment) || !"feet".equals(equipment.get("slot"))) return;
        var recipe=recipes.find(Items.id(right));if(recipe==null||right.getAmount()<recipe.materials()||left.getEnchantmentLevel(recipe.enchantment())>0)return;
        var result=ItemStackUtils.wrap(left.clone());result.removeTag("StriderShellCount");var output=ItemStackUtils.getBukkitStack(result);var meta=output.getItemMeta();
        meta.addEnchant(recipe.enchantment(),recipe.level(),true);
        String rename = event.getView().getRenameText();
        if (rename != null && !rename.isBlank()) {
            Component existingName = meta.displayName();
            String currentPlain = existingName == null ? "" : PlainTextComponentSerializer.plainText().serialize(existingName);
            if (!rename.equals(currentPlain)) {
                meta.displayName(Component.text(rename));
            }
        }
        output.setItemMeta(meta);
        event.getView().setRepairItemCountCost(recipe.materials());event.getView().setRepairCost(recipe.experience());event.setResult(output);
    }
}
