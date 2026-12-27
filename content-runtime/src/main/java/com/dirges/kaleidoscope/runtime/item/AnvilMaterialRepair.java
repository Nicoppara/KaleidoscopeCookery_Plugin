package com.dirges.kaleidoscope.runtime.item;

import com.dirges.kaleidoscope.runtime.util.Items;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.Repairable;
import org.bukkit.inventory.view.AnvilView;

/** Material repair for a single CraftEngine item/ingredient pair. Call from the owning HIGHEST listener. */
public final class AnvilMaterialRepair {
    private AnvilMaterialRepair() { }

    enum RightInput { MATERIAL, PASS_THROUGH, REJECT }

    static RightInput classify(String itemId, String ingredientId, String rightId) {
        if (ingredientId.equals(rightId)) {
            return RightInput.MATERIAL;
        }
        // Preserve existing combine/enchant previews, but reject unrelated vanilla repair materials.
        return itemId.equals(rightId) || "minecraft:enchanted_book".equals(rightId)
                ? RightInput.PASS_THROUGH : RightInput.REJECT;
    }

    @SuppressWarnings("deprecation")
    static boolean renameChanged(String rename, boolean hasDisplayName, String currentName) {
        return (rename == null || rename.isBlank()) ? hasDisplayName : !rename.equals(ChatColor.stripColor(currentName));
    }

    public static void prepare(PrepareAnvilEvent event, String itemId, String ingredientId) {
        AnvilView view = event.getView();
        if (!(view.getPlayer() instanceof Player actor) || !Bukkit.isOwnedByCurrentRegion(actor)) return;

        var inventory = view.getTopInventory();
        ItemStack right = inventory.getItem(1);
        if (right == null || right.isEmpty()) return;
        ItemStack left = inventory.getItem(0);
        if (left == null || left.isEmpty() || !itemId.equals(Items.id(left))) return;

        switch (classify(itemId, ingredientId, Items.id(right))) {
            case PASS_THROUGH -> { }
            case REJECT -> event.setResult(null);
            case MATERIAL -> event.setResult(preview(view, left, right, actor.getGameMode()));
        }
    }

    private static int priorWork(org.bukkit.inventory.meta.ItemMeta meta) {
        return meta instanceof Repairable repairable ? repairable.getRepairCost() : 0;
    }

    @SuppressWarnings("deprecation")
    private static ItemStack preview(AnvilView view, ItemStack left, ItemStack right, GameMode mode) {
        // getItemMeta returns a detached copy. Validate it once and only clone the stack for a payable repair.
        if (left.getAmount() != 1 || !(left.getItemMeta() instanceof Damageable meta)
                || !meta.hasDamage() || meta.isUnbreakable()) return null;
        int maximum = ItemStackUtils.wrap(left).maxDamage();
        int damage = meta.getDamage();
        if (damage <= 0 || damage >= maximum) return null;

        String rename = view.getRenameText();
        boolean custom = meta.hasDisplayName();
        String name = custom ? meta.getDisplayName() : meta.hasItemName() ? meta.getItemName() : "";
        boolean changeName = renameChanged(rename, custom, name);
        var plan = KnifeRepairPlan.repair(maximum, damage, right.getAmount(), priorWork(meta),
                priorWork(right.getItemMeta()), changeName);
        if (plan == null) return null;

        view.setRepairCost(plan.levels());
        view.setRepairItemCountCost(plan.materials());
        if (mode != GameMode.CREATIVE && plan.levels() >= view.getMaximumRepairCost()) return null;

        meta.setDamage(plan.damage());
        if (changeName) {
            if (rename == null || rename.isBlank()) meta.setDisplayName(null);
            else meta.displayName(Component.text(rename));
        }
        if (meta instanceof Repairable repairable) repairable.setRepairCost(plan.priorWork());
        var result = left.clone();
        return result.setItemMeta(meta) ? result : null;
    }
}
