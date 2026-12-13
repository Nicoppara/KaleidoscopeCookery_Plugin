package net.kaleidoscope.cookery.item.listener;

import net.kaleidoscope.cookery.item.RecipeBinder;
import net.kaleidoscope.cookery.plugin.KaleidoscopeCookeryPlugin;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

public final class RecipeBinderListener implements Listener {
    private static final class Selection implements InventoryHolder {
        final ItemStack original;
        final int slot;
        private final Inventory menu;

        Selection(ItemStack binder, int slot, RecipeBinder contents) {
            this.original = binder.clone();
            this.slot = slot;
            this.menu = Bukkit.createInventory(this, 36, Component.translatable("item.kaleidoscopecookery.recipe_binder"));
            for (int i = 0; i < contents.size(); i++) menu.setItem(i, contents.card(i));
        }

        @Override public Inventory getInventory() { return menu; }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void open(PlayerInteractEvent event) {
        // Bukkit marks a left click in air as cancelled even when no plugin intervenes.
        if (event.getAction() != Action.LEFT_CLICK_AIR || event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        RecipeBinder binder = RecipeBinder.read(hand);
        if (binder == null || binder.size() == 0) return;
        player.openInventory(new Selection(hand, player.getInventory().getHeldItemSlot(), binder).getInventory());
        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1);
    }

    @EventHandler
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Selection) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void click(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getView().getTopInventory().getHolder(false) instanceof Selection selection) {
            event.setCancelled(true);
            if (event.getClickedInventory() != selection.menu) return;
            if (event.getClick() == ClickType.LEFT) {
                ItemStack current = player.getInventory().getItem(selection.slot);
                if (!selection.original.equals(current)) return;
                RecipeBinder binder = RecipeBinder.read(current);
                if (binder == null || !binder.select(event.getSlot())) return;
                player.getInventory().setItem(selection.slot, binder.save(current));
                player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1);
            } else if (event.getClick() != ClickType.RIGHT) return;
            player.getScheduler().run(KaleidoscopeCookeryPlugin.instance(), task -> {
                if (player.getOpenInventory().getTopInventory().getHolder(false) == selection) player.closeInventory();
            }, null);
            return;
        }
        if (event.getClick() != ClickType.RIGHT || !(event.getClickedInventory() instanceof PlayerInventory)
                || event.getSlotType() == InventoryType.SlotType.ARMOR) return;
        ItemStack slot = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        boolean held = RecipeBinder.isBinder(cursor);
        ItemStack original = held ? cursor : slot;
        RecipeBinder binder = RecipeBinder.read(original);
        if (binder == null) return;
        event.setCancelled(true);
        ItemStack other = held ? slot : cursor;
        boolean removing = other == null || other.isEmpty();
        ItemStack extracted = null;
        if (removing) {
            extracted = binder.removeFirst();
            if (extracted == null) return;
        } else if (!binder.add(other)) return;
        ItemStack updated = binder.save(original);
        event.setCurrentItem(held ? extracted : updated);
        event.getView().setCursor(held ? updated : extracted);
        player.playSound(player.getLocation(), removing ? Sound.ITEM_BUNDLE_REMOVE_ONE : Sound.ITEM_BUNDLE_INSERT, 0.8f, 1);
    }
}
