package com.dirges.kaleidoscope.worldliquor.brewing;

import com.dirges.kaleidoscope.worldliquor.bootstrap.KaleidoscopeWorldLiquorPlugin;
import com.dirges.kaleidoscope.tavern.cellar.BarrelController;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;

import org.bukkit.persistence.PersistentDataType;

/** Store the deadline on the book so swapping books or owners preserves each cooldown. */
public final class BrewAccelerator implements Listener {
    public static final String ID="kaleidoscope_world_liquor:brew_accelerator";
    private static final NamespacedKey DEADLINE = new NamespacedKey("kaleidoscope_world_liquor", "brew_accelerator_cooldown");
    static final long COOLDOWN_TICKS = 2400;
    private final KaleidoscopeWorldLiquorPlugin plugin;
    private volatile Enchantment enchantment;
    public BrewAccelerator(KaleidoscopeWorldLiquorPlugin plugin) {this.plugin=plugin;bind();net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin, this);}
    private void bind() {enchantment=RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT).get(Key.key(ID));}
    @EventHandler(priority=EventPriority.MONITOR) public void reload(ServerResourcesReloadedEvent event) {bind();}
    public boolean ready() {return enchantment!=null;}
    public boolean matches(ItemStack item) {
        Enchantment current=enchantment;
        return current != null && item != null && (item.getEnchantmentLevel(current) > 0
                || item.getType() == Material.ENCHANTED_BOOK && item.getItemMeta() instanceof EnchantmentStorageMeta meta
                   && meta.getStoredEnchantLevel(current) > 0);
    }
    static long remaining(long now, long until) {
        return until > now ? until - now : 0;
    }
    public boolean use(Player player,BarrelController barrel,Location clicked) {
        if(!plugin.isEnabled() || !Bukkit.isOwnedByCurrentRegion(player)) return false;
        ItemStack book=player.getInventory().getItemInMainHand();if(!matches(book)) return false;
        var actor=BukkitAdaptor.adapt(player);if(actor==null || actor.isFakePlayer()) return false;
        long now = player.getWorld().getGameTime();
        long left = remaining(now, book.getPersistentDataContainer().getOrDefault(DEADLINE, PersistentDataType.LONG, 0L));
        if (left > 0) {
            player.sendActionBar(Component.translatable("message.kaleidoscope_world_liquor.brew_accelerator.cooldown",
                    Component.text(left / 20)));
            return true;
        }
        var result=barrel.accelerate();
        if(result!=BarrelController.Acceleration.APPLIED) {
            player.sendActionBar(Component.translatable("message.kaleidoscope_world_liquor.brew_accelerator."+(result==BarrelController.Acceleration.MAXIMUM?"max_level":"not_brewing")));return true;
        }
        book.editMeta(meta -> meta.getPersistentDataContainer().set(DEADLINE, PersistentDataType.LONG, now + COOLDOWN_TICKS));
        player.getInventory().setItemInMainHand(book);
        player.getWorld().playSound(clicked,Sound.BLOCK_ENCHANTMENT_TABLE_USE,SoundCategory.BLOCKS,1,1.2f);
        player.sendActionBar(Component.translatable("message.kaleidoscope_world_liquor.brew_accelerator.success",Component.text(barrel.quality())));return true;
    }
    private boolean blocked(ItemStack left,ItemStack right) {return matches(right) && (left==null || left.getType()!=Material.ENCHANTED_BOOK);}
    @EventHandler(priority=EventPriority.HIGHEST)
    public void anvil(PrepareAnvilEvent event) {if(blocked(event.getInventory().getItem(0),event.getInventory().getItem(1))) event.setResult(null);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void take(InventoryClickEvent event) {
        if(event.getRawSlot()==2 && event.getInventory() instanceof AnvilInventory anvil && blocked(anvil.getItem(0),anvil.getItem(1))) {event.setCancelled(true);anvil.setItem(2,null);}
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void drag(InventoryDragEvent event) {
        if(event.getInventory() instanceof AnvilInventory anvil && event.getRawSlots().contains(2)
                && blocked(anvil.getItem(0),anvil.getItem(1))) {event.setCancelled(true);anvil.setItem(2,null);}
    }
}
