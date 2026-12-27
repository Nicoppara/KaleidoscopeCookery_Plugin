package com.dirges.kaleidoscope.end.supplies;

import com.dirges.kaleidoscope.runtime.block.RegionBlockAccess;
import com.dirges.kaleidoscope.end.platform.EndPlatform;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import com.dirges.kaleidoscope.cookery.furnishing.FruitBasketBehavior;
import com.dirges.kaleidoscope.cookery.stations.FruitBasketController;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.ItemUtils;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/**
 * Inventory right-click store/extract, sneak left-click dump, FruitBasket transfer,
 * smithing migration, and eating-form recovery listener for kaleidoscope_end:void_lunch_bag.
 */
public final class VoidLunchBagListener implements Listener {
    private final EndPlatform platform;
    private final VoidLunchBagEating eating;

    public VoidLunchBagListener(EndPlatform platform, VoidLunchBagEating eating) {
        this.platform = platform;
        this.eating = eating;
    }

    /**
     * Runs at LOW priority before CraftEngine's BlockEventListener so right-clicking a FruitBasket
     * transfers contents instead of placing the Void Lunch Bag itself inside the basket.
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFruitBasketInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        EquipmentSlot hand = event.getHand();
        if (hand != EquipmentSlot.HAND && hand != EquipmentSlot.OFF_HAND) {
            return;
        }
        ItemStack held = event.getItem();
        if (!VoidBagStorage.isBag(held) || held.getAmount() != 1) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }
        Player player = event.getPlayer();
        Location at = block.getLocation();
        if (!Bukkit.isOwnedByCurrentRegion(player) || !Bukkit.isOwnedByCurrentRegion(at)
                || !player.isValid() || player.isDead() || player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        ImmutableBlockState customState = CraftEngineBlocks.getCustomBlockState(block);
        if (customState == null || customState.isEmpty()
                || customState.behavior().getFirst(FruitBasketBehavior.class) == null) {
            return;
        }
        if (!BukkitCraftEngine.instance().antiGriefProvider().test(player, Flag.INTERACT, at)) {
            return;
        }
        FruitBasketController controller = RegionBlockAccess.interactive(at, FruitBasketController.class);
        if (controller == null) {
            return;
        }

        event.setCancelled(true);
        if (!held.equals(player.getInventory().getItem(hand))) return;
        Item bag = VoidBagStorage.wrap(held.clone());
        List<Item> contents = VoidBagStorage.read(bag);
        boolean deposit = !contents.isEmpty() && controller.isEmpty();
        boolean changed = controller.exchangeContents(slots -> {
            boolean moved = false;
            if (deposit) {
                int index=0;
                for (Item stack:contents) {
                    if (index==slots.length) break;
                    if (!VoidBagStorage.canAdd(stack,this.platform)) continue;
                    slots[index++]=stack.copyWithCount(stack.count());
                    stack.count(0);
                    moved=true;
                }
                contents.removeIf(ItemUtils::isEmpty);
            } else {
                for (int i=0;i<slots.length;i++) {
                    if (!VoidBagStorage.canAdd(slots[i],this.platform)) continue;
                    VoidBagStorage.insert(contents,slots[i]);
                    slots[i]=Item.empty();
                    moved=true;
                }
            }
            if (!moved) return false;
            VoidBagStorage.write(bag,contents);
            player.getInventory().setItem(hand,ItemStackUtils.getBukkitStack(bag));
            return true;
        });
        if (changed) {
            swingHand(player,hand);
            VoidLunchBagEating.playBundleSound(player,deposit ? Sound.ITEM_BUNDLE_REMOVE_ONE : Sound.ITEM_BUNDLE_DROP_CONTENTS);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player owner) || !Bukkit.isOwnedByCurrentRegion(owner)) {
            return;
        }
        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();

        if (VoidBagStorage.isEatingForm(current) || VoidBagStorage.isEatingForm(cursor)) {
            event.setCancelled(true);
            this.eating.restore(owner);
            return;
        }

        boolean bagInSlot = VoidBagStorage.isBag(current);
        boolean bagOnCursor = VoidBagStorage.isBag(cursor);
        if (!bagInSlot && !bagOnCursor) {
            return;
        }
        if (event.getClick() != ClickType.RIGHT) {
            return;
        }
        InventoryType.SlotType slotType = event.getSlotType();
        if (event.getClickedInventory() == null
                || (slotType != InventoryType.SlotType.CONTAINER && slotType != InventoryType.SlotType.QUICKBAR)) {
            return;
        }
        if (!com.dirges.kaleidoscope.cookery.lunchbag.LunchBagSlots.allow(event,owner)) {
            event.setCancelled(true);
            return;
        }
        Item bag = VoidBagStorage.wrap((bagInSlot ? current : cursor).clone());
        if (bag.count() != 1) {
            return;
        }
        event.setCancelled(true);

        Item other = VoidBagStorage.wrap(bagInSlot ? cursor : current);
        List<Item> contents = VoidBagStorage.read(bag);
        if (ItemUtils.isEmpty(other)) {
            Item taken = VoidBagStorage.extractGroup(contents);
            if (ItemUtils.isEmpty(taken)) {
                return;
            }
            VoidBagStorage.write(bag, contents);
            ItemStack bagStack = ItemStackUtils.getBukkitStack(bag);
            ItemStack takenStack = ItemStackUtils.getBukkitStack(taken);
            if (bagInSlot) {
                event.setCurrentItem(bagStack);
                event.getView().setCursor(takenStack);
            } else {
                event.getView().setCursor(bagStack);
                event.setCurrentItem(takenStack);
            }
            VoidLunchBagEating.playBundleSound(owner, Sound.ITEM_BUNDLE_REMOVE_ONE);
        } else if (VoidBagStorage.canAdd(other, this.platform)) {
            VoidBagStorage.insert(contents, other);
            VoidBagStorage.write(bag, contents);
            ItemStack bagStack = ItemStackUtils.getBukkitStack(bag);
            if (bagInSlot) {
                event.setCurrentItem(bagStack);
                event.getView().setCursor(null);
            } else {
                event.getView().setCursor(bagStack);
                event.setCurrentItem(null);
            }
            VoidLunchBagEating.playBundleSound(owner, Sound.ITEM_BUNDLE_INSERT);
        }
    }

    @EventHandler
    public void onSneakLeftClick(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_AIR && action != Action.LEFT_CLICK_BLOCK) {
            return;
        }
        if (action == Action.LEFT_CLICK_BLOCK && event.useInteractedBlock() == Event.Result.DENY) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.isSneaking() || !Bukkit.isOwnedByCurrentRegion(player)) {
            return;
        }
        EquipmentSlot hand = event.getHand();
        if (hand != EquipmentSlot.HAND && hand != EquipmentSlot.OFF_HAND) {
            return;
        }
        ItemStack held = event.getItem();
        if (!VoidBagStorage.isBag(held)) {
            return;
        }
        Item bag = VoidBagStorage.wrap(held);
        if (!VoidBagStorage.isEmpty(bag)) {
            this.eating.dropContents(player, hand, bag);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onStopUsing(PlayerStopUsingItemEvent event) {
        if (VoidBagStorage.isEatingForm(event.getItem())) {
            this.eating.restore(event.getPlayer());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onHeldChange(PlayerItemHeldEvent event) {
        ItemStack previous = event.getPlayer().getInventory().getItem(event.getPreviousSlot());
        if (VoidBagStorage.isEatingForm(previous)) {
            this.eating.restore(event.getPlayer());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (VoidBagStorage.isEatingForm(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
            this.eating.restore(event.getPlayer());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        this.eating.restore(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareSmithing(PrepareSmithingEvent event) {
        ItemStack result = event.getResult();
        if (!VoidBagStorage.isBag(result)) {
            return;
        }
        Item wrapped = VoidBagStorage.wrap(result.clone());
        VoidBagStorage.migrateLegacyBundleContents(wrapped, this.platform);
        event.setResult(ItemStackUtils.getBukkitStack(wrapped));
    }

    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGHEST)
    public void finish(org.bukkit.event.player.PlayerItemConsumeEvent event) {
        if(!VoidBagStorage.isEatingForm(event.getItem())) return;
        event.setCancelled(true);
        var player=event.getPlayer();
        var hand=event.getHand();
        if (event.getItem().getAmount()!=1 || !event.getItem().equals(player.getInventory().getItem(hand))
                || player.getActiveItemHand()!=hand) return;
        var result=this.eating.consume(player,event.getItem().clone());
        if (result!=null && VoidBagStorage.isEatingForm(player.getInventory().getItem(hand))) {
            player.getInventory().setItem(hand,result);
        }
    }

    @EventHandler(priority=EventPriority.MONITOR)
    public void restoreDeniedMeal(org.bukkit.event.player.PlayerItemConsumeEvent event) {
        if (event.isCancelled() && VoidBagStorage.isEatingForm(event.getItem())
                && VoidBagStorage.isEatingForm(event.getPlayer().getInventory().getItem(event.getHand())))
            eating.restoreAfterDenial(event.getPlayer());
    }

    private static void swingHand(Player player, EquipmentSlot hand) {
        if (hand == EquipmentSlot.HAND) {
            player.swingMainHand();
        } else {
            player.swingOffHand();
        }
    }
}
