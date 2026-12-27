package com.dirges.kaleidoscope.cookery.ingredients;

import net.kaleidoscope.lib.api.client.ClientProtocol;

import java.util.*;
import com.dirges.kaleidoscope.cookery.interaction.RecipeUtils;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.core.item.Item;
import org.bukkit.NamespacedKey;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;

public final class RecipeBinder implements Listener, org.bukkit.plugin.messaging.PluginMessageListener {
    private static final String CHANNEL = "kaleidoscope:binder";
    private final org.bukkit.plugin.Plugin owner;
    private record Session(long token, long expiry, int slot, ItemStack held) {}
    private final Map<UUID, Session> sessions = new java.util.concurrent.ConcurrentHashMap<>();

    public RecipeBinder(org.bukkit.plugin.Plugin owner) {
        this.owner = owner;
        var messenger = owner.getServer().getMessenger();
        for (String wire : java.util.List.of(ClientProtocol.BASIC, ClientProtocol.FULL))
                messenger.registerIncomingPluginChannel(owner, wire, this);
    }
    public void close() {
        var messenger = owner.getServer().getMessenger();
        for (String wire : java.util.List.of(ClientProtocol.BASIC, ClientProtocol.FULL))
                messenger.unregisterIncomingPluginChannel(owner, wire, this);
        sessions.clear();
    }
    @EventHandler public void quit(org.bukkit.event.player.PlayerQuitEvent event) {
        sessions.remove(event.getPlayer().getUniqueId());
    }
    @Override public void onPluginMessageReceived(String channel, org.bukkit.entity.Player player, byte[] frame) {
            byte[] bytes = ClientProtocol.request(channel, CHANNEL, frame);
        if (bytes == null || !org.bukkit.Bukkit.isOwnedByCurrentRegion(player)) return;
        var data = java.nio.ByteBuffer.wrap(bytes);
        var session = sessions.get(player.getUniqueId());
        if (session == null || data.getLong() != session.token || System.nanoTime() > session.expiry
                || player.getInventory().getHeldItemSlot() != session.slot
                || !session.held.equals(player.getInventory().getItemInMainHand())) return;
        int selected = Byte.toUnsignedInt(data.get());
        var list = pages(session.held);
        if (list == null || selected >= list.size() || !sessions.remove(player.getUniqueId(), session)) return;
        var result = update(session.held, list, selected);
        if (result != null) player.getInventory().setItemInMainHand(result);
    }
    private void open(org.bukkit.entity.Player player, ItemStack held, List<ItemStack> list) {
        long token = java.util.concurrent.ThreadLocalRandom.current().nextLong();
        var data = java.nio.ByteBuffer.allocate(8192);
        data.putLong(token).put((byte)index(held, list.size())).put((byte)list.size());
        for (var page : list) {
            String name = page.getItemMeta().getPersistentDataContainer().getOrDefault(RecipeUtils.RECIPE_ID_KEY, PersistentDataType.STRING, "菜谱");
            var meta = page.getItemMeta();
            if (meta.hasDisplayName()) {
                var label=title(page);
                if (label instanceof net.kyori.adventure.text.TranslatableComponent translated && !translated.arguments().isEmpty()
                        && translated.arguments().getFirst().value() instanceof Component result) label=result;
                String plain = label instanceof net.kyori.adventure.text.TranslatableComponent translated
                        ? "@"+translated.key() : net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(label);
                if (!plain.isBlank()) name = plain;
            }
            byte[] text = name.substring(0, Math.min(name.length(), 72)).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            data.put((byte)text.length).put(text);
        }
        // Trailing preview data keeps the old page-name decoder compatible.
        for(var page:list) {
            var key=page.getItemMeta().getPersistentDataContainer().get(RecipeUtils.RECIPE_ID_KEY,PersistentDataType.STRING);
            var registry=com.dirges.kaleidoscope.cookery.cooking.FoodRecipeRegistry.instance();
            if(key==null || key.isBlank()){data.put((byte)0);continue;}
            var accurate=registry.findAccurateById(key);
            var flex=registry.findFlexById(key);
            var result=com.dirges.kaleidoscope.cookery.interaction.InventoryUtils.createOrEmpty(accurate!=null?accurate.primaryResult():flex!=null?flex.result():null);
            String icon=result.isEmpty()?"minecraft:book":result.vanillaId().asString()+"|"+com.dirges.kaleidoscope.cookery.stations.KitchenPreview.clientModel(result);
            byte[] bytes=icon.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            if(bytes.length>240 || data.remaining()<bytes.length+1)break;
            data.put((byte)bytes.length).put(bytes);
        }
        sessions.put(player.getUniqueId(), new Session(token, System.nanoTime()+60_000_000_000L,
                player.getInventory().getHeldItemSlot(), held.clone()));
        net.kaleidoscope.lib.api.client.ClientPayloads.send(owner, player,
                    new net.kaleidoscope.lib.api.client.ClientPayload(CHANNEL, Arrays.copyOf(data.array(), data.position())));
    }

    private static final String ID = "kaleidoscopecookery:recipe_binder";
    private static final NamespacedKey PAGES = new NamespacedKey("kaleidoscopecookery", "binder_pages");
    private static final NamespacedKey INDEX = new NamespacedKey("kaleidoscopecookery", "binder_index");

    public static boolean matches(Item item) {
        return item != null && !item.isEmpty() && ID.equals(item.id().asString());
    }

    private static boolean binder(ItemStack stack) {
        return stack != null && stack.getAmount() == 1 && stack.getType() == org.bukkit.Material.PAPER
                && ID.equals(String.valueOf(CraftEngineItems.getCustomItemId(stack)));
    }

    private static boolean written(ItemStack stack) {
        return stack != null && !stack.isEmpty() && RecipeUtils.hasRecipe(stack)
                && ItemKeys.RECIPE_ITEM_HAS_RECIPE.equals(CraftEngineItems.getCustomItemId(stack));
    }

    private static List<ItemStack> pages(ItemStack stack) {
        var data = stack.getItemMeta().getPersistentDataContainer();
        var list = data.get(PAGES, PersistentDataType.LIST.byteArrays());
        var pages = new ArrayList<ItemStack>();
        if (list == null) return pages;
        if (list.size() > 32) return null;
        try {
            for (var bytes : list) {
                var page = ItemStack.deserializeBytes(bytes);
                if (!written(page) || page.getAmount() != 1) return null;
                pages.add(page);
            }
        } catch (IllegalArgumentException badData) { return null; }
        return pages;
    }

    private static int index(ItemStack stack, int size) {
        int value = stack.getItemMeta().getPersistentDataContainer().getOrDefault(INDEX, PersistentDataType.INTEGER, 0);
        return size == 0 ? 0 : Math.floorMod(value, size);
    }

    public static ItemStack selected(ItemStack stack) {
        var pages = pages(stack);
        return pages == null || pages.isEmpty() ? null : pages.get(index(stack, pages.size()));
    }

    private static Component title(ItemStack page) {
        var meta = page.getItemMeta();
        if (meta.hasDisplayName()) return meta.displayName();
        return Component.text(meta.getPersistentDataContainer().getOrDefault(RecipeUtils.RECIPE_ID_KEY, PersistentDataType.STRING, "菜谱"));
    }

    private static ItemStack update(ItemStack binder, List<ItemStack> pages, int index) {
        var copy = binder.clone();
        var meta = copy.getItemMeta();
        var data = meta.getPersistentDataContainer();
        data.set(PAGES, PersistentDataType.LIST.byteArrays(), pages.stream().map(ItemStack::serializeAsBytes).toList());
        data.set(INDEX, PersistentDataType.INTEGER, index);
        var lines = new ArrayList<Component>();
        lines.add(Component.text("背包右键存取已写菜谱，手持左键翻页"));
        if (!pages.isEmpty()) lines.add(Component.text((index+1) + "/" + pages.size() + "  ").append(title(pages.get(index))));
        meta.lore(lines);
        return copy.setItemMeta(meta) ? copy : null;
    }

    @EventHandler(ignoreCancelled=true, priority=EventPriority.HIGHEST)
    public void click(InventoryClickEvent event) {
        if (event.getClick() != ClickType.RIGHT || !(event.getClickedInventory() instanceof PlayerInventory)
                || event.getSlot() < 0 || event.getSlot() >= 36 || !binder(event.getCurrentItem())) return;
        event.setCancelled(true);
        var binder = event.getCurrentItem();
        var list = pages(binder);
        if (list == null) return;
        int i = index(binder, list.size());
        var cursor = event.getCursor();
        ItemStack next;
        if (cursor.isEmpty()) {
            if (list.isEmpty()) return;
            next = list.remove(i);
            i = Math.max(0, Math.min(i, list.size()-1));
        } else {
            if (!written(cursor) || list.size() >= 32) return;
            i = list.size();
            list.add(cursor.asOne());
            next = cursor.getAmount() == 1 ? null : cursor.asQuantity(cursor.getAmount()-1);
        }
        var changed = update(binder, list, i);
        if (changed == null) return;
        event.setCurrentItem(changed);
        event.getView().setCursor(next);
    }

    @EventHandler
    public void flip(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.LEFT_CLICK_AIR
                && event.getAction() != Action.LEFT_CLICK_BLOCK || !binder(event.getItem())) return;
        event.setCancelled(true);
        var player = event.getPlayer();
        var held = player.getInventory().getItemInMainHand();
        if (!held.equals(event.getItem())) return;
        var list = pages(held);
        if (list == null || list.isEmpty()) return;
        if (ClientProtocol.supports(player.getListeningPluginChannels(), CHANNEL)) {
            open(player, held, list);
            return;
        }
        int i = Math.floorMod(index(held, list.size()) + (player.isSneaking() ? -1 : 1), list.size());
        var changed = update(held, list, i);
        if (changed == null) return;
        player.getInventory().setItemInMainHand(changed);
        player.playSound(player.getLocation(), org.bukkit.Sound.ITEM_BOOK_PAGE_TURN, 0.6f, 1f);
    }
}
