package com.dirges.kaleidoscope.runtime.plugin;

import com.dirges.kaleidoscope.runtime.util.Items;
import com.google.gson.*;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import java.util.*;
import net.kaleidoscope.lib.api.advancement.AdvancementService;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.ItemStack;

/** Index the single-item predicates used by the imported advancement trees. */
final class ItemAdvancements implements Listener {
    private record Criterion(String id, String name) {}
    private final Map<String,List<Criterion>> inventory = new HashMap<>();
    private final Map<String,List<Criterion>> consumed = new HashMap<>();
    private final AdvancementService api;

    ItemAdvancements(AdvancementService api, Map<String,String> definitions) {
        this.api = api;
        definitions.forEach((path, json) -> {
            String id = path.substring(0, path.length()-5).replace("/advancement/", ":");
            JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("criteria").entrySet().forEach(entry -> {
                var criterion = entry.getValue().getAsJsonObject();
                var conditions = criterion.getAsJsonObject("conditions");
                if (conditions == null) return;
                var key = new Criterion(id, entry.getKey());
                switch (criterion.get("trigger").getAsString()) {
                    case "minecraft:inventory_changed" -> index(inventory, conditions.getAsJsonArray("items").get(0).getAsJsonObject(), key);
                    case "minecraft:consume_item" -> index(consumed, conditions.getAsJsonObject("item"), key);
                }
            });
        });
    }

    private static void index(Map<String,List<Criterion>> map, JsonObject predicate, Criterion key) {
        var predicates = predicate.getAsJsonObject("predicates");
        var data = predicates == null ? null : predicates.getAsJsonObject("minecraft:custom_data");
        var ids = data != null ? data.get("craftengine:id") : predicate.get("items");
        if (ids == null) return;
        if (ids.isJsonArray()) {
            for (var id : ids.getAsJsonArray()) map.computeIfAbsent(id.getAsString(), k -> new ArrayList<>()).add(key);
        } else map.computeIfAbsent(ids.getAsString(), k -> new ArrayList<>()).add(key);
    }

    private void check(Player player, ItemStack item, Map<String,List<Criterion>> index) {
        if (index.isEmpty() || item == null || item.isEmpty()) return;
        for (var criterion : index.getOrDefault(Items.id(item), List.of()))
            api.awardCriterion(player, criterion.id(), criterion.name());
    }

    void ready(Player player) {
        for (var item : player.getInventory().getContents()) check(player, item, inventory);
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void changed(PlayerInventorySlotChangeEvent event) {
        check(event.getPlayer(), event.getNewItemStack(), inventory);
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void consumed(PlayerItemConsumeEvent event) {
        check(event.getPlayer(), event.getItem(), consumed);
    }
}
