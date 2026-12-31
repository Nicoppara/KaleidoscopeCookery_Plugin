package com.dirges.kaleidoscope.cookery.dining;

import com.dirges.kaleidoscope.cookery.interaction.InteractGuard;
import com.dirges.kaleidoscope.runtime.util.Items;
import java.util.Map;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.api.event.FurnitureInteractEvent;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Persist the count in the CE variant. Break loot reads that same variant. */
public final class ServingController implements Listener {
    private static final String K = "kaleidoscopecookery:", C = "kaleidoscope_chinesefood:";
    private record Serving(String food, int capacity, boolean stack) {}

    private static final Map<String, Serving> TYPES = Map.ofEntries(
        plate(K+"apple_platter", "minecraft:apple", 4),
        plate(K+"berry_platter", "minecraft:sweet_berries", 4),
        plate(K+"chorus_fruit_platter", "minecraft:chorus_fruit", 5),
        plate(K+"watermelon_platter", "minecraft:melon_slice", 3),
        plate(K+"tomato_platter", K+"tomato", 5),
        plate(K+"baozi_plate", K+"baozi", 5),
        plate(K+"qingtuan_plate", K+"qingtuan", 4),
        plate(K+"shengjian_mantou_plate", K+"shengjian_mantou", 5),
        plate(K+"sticky_candy_plate", K+"sticky_candy", 4),
        plate(K+"sticky_rice_cake_plate", K+"sticky_rice_cake", 5),
        plate(K+"zongzi_plate", K+"zongzi", 4),
        plate(C+"golden_apple_platter", "minecraft:golden_apple", 4),
        plate(C+"enchanted_golden_apple_platter", "minecraft:enchanted_golden_apple", 4),
        stack(K+"bamboo_tube_rice", 4), stack(C+"bamboo_steamed_egg", 4), stack(C+"mooncake", 5));

    private static Map.Entry<String, Serving> plate(String id, String food, int capacity) {
        return Map.entry(id, new Serving(food, capacity, false));
    }
    private static Map.Entry<String, Serving> stack(String id, int capacity) {
        return Map.entry(id, new Serving(id, capacity, true));
    }

    static int stage(String variant, int max) {
        if ("ground".equals(variant)) return 0;
        if (variant.length() != 7 || !variant.startsWith("stage_")) return -1;
        int n = variant.charAt(6) - '0';
        return n > 0 && n <= max ? n : -1;
    }

    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void interact(FurnitureInteractEvent event) {
        var furniture = event.furniture();
        String id = furniture.id().asString();
        var kind = TYPES.get(id);
        if (kind == null) return;
        event.setCancelled(true);
        var player = event.player();
        var at = event.location();
        if (event.hand() != InteractionHand.MAIN_HAND || player.getGameMode() == GameMode.SPECTATOR
                || !Bukkit.isOwnedByCurrentRegion(player) || !Bukkit.isOwnedByCurrentRegion(at)
                || !furniture.isValid() || !InteractGuard.canInteract(player, at)) return;
        int stage = stage(furniture.currentVariant().name(), kind.capacity - (kind.stack ? 1 : 0));
        if (stage < 0) return;
        ItemStack held = player.getInventory().getItem(EquipmentSlot.HAND);
        boolean mixed = id.equals(K+"berry_platter");
        boolean add = !mixed && kind.food.equals(Items.id(held));
        if (add && (stage == (kind.stack ? kind.capacity - 1 : 0) || !InteractGuard.canPlace(player, at))) return;
        if (kind.stack && !add && !held.isEmpty()) return;
        boolean remove = !add && (kind.stack ? stage == 0 : stage == kind.capacity);
        ItemStack first = Items.create(remove && !kind.stack ? "minecraft:bowl" : kind.food, 1);
        ItemStack second = mixed && !remove ? Items.create("minecraft:glow_berries", 1) : null;
        if (first == null || (mixed && !remove && second == null)) return;
        if (remove) {
            if (!InteractGuard.canRemoveServing(player, at)) return;
            CraftEngineFurniture.remove(furniture, player, false, false);
            if (furniture.isValid()) return;
        } else {
            int next = stage + (kind.stack == add ? 1 : -1);
            if (!furniture.setVariant(next == 0 ? "ground" : "stage_" + next, true)) return;
            furniture.setUnsaved();
        }
        if (add) {
            Items.consume(player, held);
            player.getInventory().setItem(EquipmentSlot.HAND, held);
        } else if (held.isEmpty()) {
            Items.give(player, first);
            if (second != null) Items.give(player, second);
        } else {
            at.getWorld().dropItemNaturally(at, first);
            if (second != null) at.getWorld().dropItemNaturally(at, second);
        }
        player.swingMainHand();
    }
}
