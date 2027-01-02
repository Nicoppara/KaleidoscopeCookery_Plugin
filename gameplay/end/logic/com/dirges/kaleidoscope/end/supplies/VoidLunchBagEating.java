package com.dirges.kaleidoscope.end.supplies;

import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.cookery.lunchbag.LunchBagConsumptionEngine;
import com.dirges.kaleidoscope.cookery.lunchbag.LunchBagConsumptionEngine.Serving;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import com.dirges.kaleidoscope.end.platform.EndPlatform;
import com.dirges.kaleidoscope.end.consumption.EndEffects;
import com.dirges.kaleidoscope.end.bootstrap.KaleidoscopeEndPlugin;
import com.dirges.kaleidoscope.cookery.cooking.DishCarriers;
import com.dirges.kaleidoscope.runtime.scheduler.SafeScheduler;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.ItemUtils;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Handles Void Lunch Bag eating/drinking lifecycle, 25% non-consumption roll,
 * container remainders, and Void Erosion stacking (strictly Folia region-safe).
 */
public final class VoidLunchBagEating {
    private static final float KEEP_FOOD_CHANCE = 0.25f;
    private static final float TICKS_PER_NUTRITION = 0.2f;
    private static final float TICKS_PER_SATURATION = 0.3f;
    private static final int START_GRACE_TICKS = 20;

    private final KaleidoscopeEndPlugin plugin;
    private final EndPlatform platform;
    private final ThreadLocal<HashSet<UUID>> active = ThreadLocal.withInitial(HashSet::new);

    public VoidLunchBagEating(KaleidoscopeEndPlugin plugin, EndPlatform platform) {
        this.plugin = plugin;
        this.platform = platform;
        
    }

    public boolean begin(Player player, InteractionHand hand, Item bag) {
        List<Item> contents = VoidBagStorage.read(bag);
        org.bukkit.entity.Player bukkitPlayer = (org.bukkit.entity.Player) player.platformPlayer();
        boolean full = bukkitPlayer.getFoodLevel() >= 20;
        VoidBagStorage.UseMode mode = VoidBagStorage.UseMode.NONE;
        for (Item stored : contents) {
            Serving serving = classify(stored, foodStats(stored), full);
            if (serving == Serving.SKIP) continue;
            mode = serving == Serving.POTION ? VoidBagStorage.UseMode.DRINK : VoidBagStorage.UseMode.EAT;
            break;
        }
        if (mode == VoidBagStorage.UseMode.NONE) {
            return false;
        }
        Item eating = VoidBagStorage.toEatingForm(bag, mode);
        if (ItemUtils.isEmpty(eating)) {
            return false;
        }
        player.setItemInHand(hand, eating);
        SafeScheduler.runEntityDelayed(this.plugin, bukkitPlayer, () -> cancelIfNotEating(bukkitPlayer), START_GRACE_TICKS);
        return true;
    }

    public boolean isConsuming(org.bukkit.entity.Player player) {
        HashSet<UUID> actors = this.active.get();
        boolean result = actors.contains(player.getUniqueId());
        if (actors.isEmpty()) {
            this.active.remove();
        }
        return result;
    }

    void restoreAfterDenial(org.bukkit.entity.Player player) {
        SafeScheduler.runEntityDelayed(plugin, player, () -> restore(player), 1L);
    }

    ItemStack consume(LivingEntity entity, ItemStack stack) {
        Item bag = VoidBagStorage.wrap(stack);
        if (!VoidBagStorage.isEatingForm(bag)) {
            return null;
        }
        if (!(entity instanceof org.bukkit.entity.Player player) || !Bukkit.isOwnedByCurrentRegion(player)
                || !player.isValid() || player.isDead()) {
            return stack;
        }
        HashSet<UUID> executing = this.active.get();
        if (!executing.add(player.getUniqueId())) {
            return stack;
        }
        EquipmentSlot hand = player.getActiveItemHand();
        try {
            List<Item> contents = VoidBagStorage.read(bag);
            if (contents.isEmpty()) {
                return ItemStackUtils.getBukkitStack(VoidBagStorage.toBagForm(bag, contents));
            }

            var engine = new LunchBagConsumptionEngine<Item>() {
                private EndPlatform.FoodStats stats;
                private boolean changedHand;

                @Override protected boolean full() { return player.getFoodLevel() >= 20; }
                @Override protected boolean remaining(Item stack) { return !ItemUtils.isEmpty(stack); }
                @Override protected Serving select(Item stack, boolean full) {
                    stats = foodStats(stack);
                    return classify(stack, stats, full);
                }
                @Override protected boolean consumeOne(Item stored) {
                    if (!Bukkit.isOwnedByCurrentRegion(player) || !player.isValid() || player.isDead()) return false;
                    ConsumeOutcome outcome = VoidLunchBagEating.this.consumeOne(player, hand, bag, contents, stored, stats != null);
                    changedHand = outcome == ConsumeOutcome.SLOT_CHANGED;
                    if (outcome != ConsumeOutcome.CONSUMED) return false;
                    if (stats != null) addVoidErosion(player, stats);
                    return Bukkit.isOwnedByCurrentRegion(player) && player.isValid() && !player.isDead();
                }
            };
            engine.consume(contents, LunchBagConsumptionEngine.Bag.VOID);
            if (engine.changedHand) return player.getInventory().getItem(hand);
            return ItemStackUtils.getBukkitStack(VoidBagStorage.toBagForm(bag, contents));
        } finally {
            executing.remove(player.getUniqueId());
            if (executing.isEmpty()) {
                this.active.remove();
            }
        }
    }

    private EndPlatform.FoodStats foodStats(Item stack) {
        return ItemUtils.isEmpty(stack) ? null : platform.foodStats(ItemStackUtils.getBukkitStack(stack));
    }

    private static Serving classify(Item stack, EndPlatform.FoodStats stats, boolean full) {
        if (ItemUtils.isEmpty(stack) || !stack.hasComponent(DataComponentKeys.CONSUMABLE)) return Serving.SKIP;
        if (stats == null) return VoidBagStorage.POTION_KEY.equals(stack.vanillaId()) ? Serving.POTION : Serving.SKIP;
        if (full && !stats.alwaysEdible()) return Serving.SKIP;
        return stats.nutrition() == 0 ? Serving.SINGLE : Serving.FOOD;
    }

    private enum ConsumeOutcome {
        CONSUMED,
        CANCELLED,
        SLOT_CHANGED
    }

    private ConsumeOutcome consumeOne(org.bukkit.entity.Player player, EquipmentSlot hand,
                                      Item bag, List<Item> contents, Item stored, boolean food) {
        Item one = stored.copyWithCount(1);
        var held = player.getInventory().getItem(hand);
        if (held==null || held.getAmount()!=1 || !held.equals(ItemStackUtils.getBukkitStack(bag))) return ConsumeOutcome.SLOT_CHANGED;
        ItemStack before = held.clone();
        PlayerItemConsumeEvent event = new PlayerItemConsumeEvent(player, ItemStackUtils.getBukkitStack(one), hand);
        Bukkit.getPluginManager().callEvent(event);
        if (!Bukkit.isOwnedByCurrentRegion(player) || !player.isValid() || player.isDead()) {
            return ConsumeOutcome.CANCELLED;
        }
        if (!before.equals(player.getInventory().getItem(hand))) {
            return ConsumeOutcome.SLOT_CHANGED;
        }
        if (event.isCancelled()) {
            return ConsumeOutcome.CANCELLED;
        }

        boolean keepFood = player.getGameMode() == GameMode.CREATIVE
                || (food && ThreadLocalRandom.current().nextFloat() < KEEP_FOOD_CHANCE);
        if (!keepFood) {
            stored.shrink(1);
            VoidBagStorage.write(bag, contents);
            player.getInventory().setItem(hand, ItemStackUtils.getBukkitStack(bag));
        }

        ItemStack eaten = event.getItem().asOne();
        ItemStack result = this.platform.finishUsingItem(player, eaten);
        if (!Bukkit.isOwnedByCurrentRegion(player) || !player.isValid()) {
            return ConsumeOutcome.CONSUMED;
        }

        // A retained meal still applies its effects but did not spend its container.
        if (keepFood) return ConsumeOutcome.CONSUMED;
        ItemStack remainder = event.getReplacement() != null ? event.getReplacement() : result;
        if ((remainder == null || remainder.isEmpty()) && event.getReplacement() == null) {
            Key carrier = DishCarriers.of(Items.key(eaten));
            if (carrier != null) {
                Item built = Item.byId(carrier);
                if (!ItemUtils.isEmpty(built)) {
                    remainder = ItemStackUtils.getBukkitStack(built.copyWithCount(1));
                }
            }
        }
        if (remainder != null && !remainder.isEmpty() && player.getGameMode() != GameMode.CREATIVE) {
            give(player, remainder, hand);
        }
        return ConsumeOutcome.CONSUMED;
    }

    private void addVoidErosion(org.bukkit.entity.Player player, EndPlatform.FoodStats foodStats) {
        if (!Bukkit.isOwnedByCurrentRegion(player) || !player.isValid() || player.isDead()) {
            return;
        }
        float saturation = foodStats.nutrition() * foodStats.saturation() * 2.0f;
        int ticks = Math.round(foodStats.nutrition() * TICKS_PER_NUTRITION + saturation * TICKS_PER_SATURATION);
        if (ticks <= 0) {
            return;
        }
        EndEffects effects = this.plugin.effects();
        if (effects == null) {
            return;
        }
        int remaining = effects.remaining(player, EndEffects.VOID);
        int currentAmp = effects.amplifier(player, EndEffects.VOID);
        int amplifier = remaining > 0 && currentAmp >= 0 ? currentAmp : 0;
        int duration = (int) Math.min(Integer.MAX_VALUE, (long) remaining + ticks);
        effects.apply(player, EndEffects.VOID, duration, amplifier);
    }

    public void restore(org.bukkit.entity.Player bukkitPlayer) {
        if (!Bukkit.isOwnedByCurrentRegion(bukkitPlayer)) {
            return;
        }
        PlayerInventory inventory = bukkitPlayer.getInventory();
        ItemStack[] contents = inventory.getContents();
        boolean changed = false;

        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack stack = contents[slot];
            if (stack == null || stack.getType().isAir()) {
                continue;
            }
            Item wrapped = BukkitItemManager.instance().wrap(stack);
            if (!VoidBagStorage.isEatingForm(wrapped)) {
                continue;
            }
            Item bag = VoidBagStorage.toBagForm(wrapped);
            if (ItemUtils.isEmpty(bag)) {
                continue;
            }
            inventory.setItem(slot, ItemStackUtils.getBukkitStack(bag));
            changed = true;
        }

        if (changed) {
            bukkitPlayer.updateInventory();
        }
    }

    private void cancelIfNotEating(org.bukkit.entity.Player bukkitPlayer) {
        if (bukkitPlayer.isOnline() && Bukkit.isOwnedByCurrentRegion(bukkitPlayer) && !bukkitPlayer.isHandRaised()) {
            restore(bukkitPlayer);
        }
    }

    public void dropContents(org.bukkit.entity.Player bukkitPlayer, EquipmentSlot hand, Item bag) {
        var live = bukkitPlayer.getInventory().getItem(hand);
        if (live==null || live.getAmount()!=1 || !live.equals(ItemStackUtils.getBukkitStack(bag))) return;
        bag = VoidBagStorage.wrap(live.clone());
        List<Item> contents = VoidBagStorage.removeAll(bag);
        if (contents.isEmpty()) {
            return;
        }
        bukkitPlayer.getInventory().setItem(hand, ItemStackUtils.getBukkitStack(bag));
        for (Item item : contents) {
            give(bukkitPlayer, ItemStackUtils.getBukkitStack(item), hand);
        }
        playBundleSound(bukkitPlayer, Sound.ITEM_BUNDLE_DROP_CONTENTS);
    }

    public static void playBundleSound(org.bukkit.entity.Player player, Sound sound) {
        float pitch = 0.8f + ThreadLocalRandom.current().nextFloat() * 0.4f;
        player.playSound(player.getLocation(), sound, 0.8f, pitch);
    }

    public static void give(org.bukkit.entity.Player player, ItemStack value, EquipmentSlot reservedHand) {
        if (value == null || value.isEmpty()) {
            return;
        }
        ItemStack remaining = value.clone();
        int reserved = reservedHand == EquipmentSlot.HAND ? player.getInventory().getHeldItemSlot() : -1;
        for (int slot = 0; slot < 36 && remaining.getAmount() > 0; slot++) {
            if (slot == reserved) {
                continue;
            }
            ItemStack current = player.getInventory().getItem(slot);
            if (current != null && current.isSimilar(remaining)) {
                int max = Math.min(current.getMaxStackSize(), player.getInventory().getMaxStackSize());
                int moved = Math.min(remaining.getAmount(), Math.max(0, max - current.getAmount()));
                if (moved > 0) {
                    current.setAmount(current.getAmount() + moved);
                    player.getInventory().setItem(slot, current);
                    remaining.setAmount(remaining.getAmount() - moved);
                }
            }
        }
        for (int slot = 0; slot < 36 && remaining.getAmount() > 0; slot++) {
            if (slot == reserved) {
                continue;
            }
            ItemStack current = player.getInventory().getItem(slot);
            if (current == null || current.isEmpty()) {
                player.getInventory().setItem(slot, remaining);
                return;
            }
        }
        if (remaining.getAmount() > 0) {
            player.getWorld().dropItemNaturally(player.getLocation(), remaining);
        }
    }
}
