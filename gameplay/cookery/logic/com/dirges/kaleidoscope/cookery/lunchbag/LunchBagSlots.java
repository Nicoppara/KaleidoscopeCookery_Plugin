package com.dirges.kaleidoscope.cookery.lunchbag;

import org.bukkit.event.inventory.InventoryClickEvent;

public final class LunchBagSlots {
    private LunchBagSlots() {}

    public static boolean blocksVanillaInsert(org.bukkit.event.inventory.ClickType click,
                                               boolean occupied, boolean carrying) {
        return occupied && carrying && (click == org.bukkit.event.inventory.ClickType.LEFT
                || click == org.bukkit.event.inventory.ClickType.UNKNOWN);
    }

    public static boolean allow(InventoryClickEvent event, org.bukkit.entity.Player actor) {
        if (actor.getGameMode()==org.bukkit.GameMode.SPECTATOR
                || event instanceof org.bukkit.event.inventory.InventoryCreativeEvent
                || event.getClickedInventory()==null) return false;
        // Never manually write result, merchant, equipment or virtual plugin slots.
        var inventory = event.getClickedInventory();
        if (inventory instanceof org.bukkit.inventory.PlayerInventory playerInventory
                && actor.equals(playerInventory.getHolder())) {
            if (event.getSlot() < 0 || event.getSlot() >= 36 && event.getSlot()!=40) return false;
        } else if (!(inventory.getHolder() instanceof org.bukkit.block.Container
                || inventory.getHolder() instanceof org.bukkit.block.DoubleChest)
                || event.getSlotType() != org.bukkit.event.inventory.InventoryType.SlotType.CONTAINER
                || !switch (inventory.getType()) {
                    case CHEST, BARREL, SHULKER_BOX, HOPPER, DISPENSER, DROPPER -> true;
                    default -> false;
                }) return false;

        return true;
    }
}
