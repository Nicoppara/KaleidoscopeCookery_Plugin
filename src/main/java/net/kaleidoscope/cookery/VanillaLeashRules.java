package net.kaleidoscope.cookery;

import net.kaleidoscope.cookery.config.MobLists;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;

record VanillaLeashRules(MobLists lists) implements Listener {
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLeash(PlayerLeashEntityEvent event) {
        if (lists.blacklist().contains(event.getEntity().getType())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractAtEntityEvent event) {
        if (!(event.getRightClicked() instanceof LivingEntity living) || !lists.whitelist().contains(living.getType())
                || lists.blacklist().contains(living.getType())) return;
        var player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR || !living.isValid() || living.isDead() || living.isLeashed()) return;
        var inventory = player.getInventory();
        var lead = inventory.getItem(event.getHand());
        if (lead.getType() != Material.LEAD) return;
        Object entity = CraftEntityProxy.INSTANCE.getEntity(living);
        // 原版可拴的个体继续走原版交互，只有白名单额外放行的个体走这里
        if (!NativeLeash.CLASS.isInstance(entity) || NativeLeash.INSTANCE.canBeLeashed(entity)) return;
        if (!new PlayerLeashEntityEvent(living, player, player, event.getHand()).callEvent()
                || !living.isValid() || living.isLeashed() || !living.setLeashHolder(player)) return;
        event.setCancelled(true);
        if (player.getGameMode() != GameMode.CREATIVE) {
            lead.setAmount(lead.getAmount() - 1);
            inventory.setItem(event.getHand(), lead);
        }
        living.getWorld().playSound(living.getLocation(), "minecraft:item.lead.tied", 1, 1);
        player.swingHand(event.getHand());
    }

    @ReflectionProxy(name = "net.minecraft.world.entity.Leashable")
    public interface NativeLeash {
        Class<?> CLASS = SparrowClass.find("net.minecraft.world.entity.Leashable");
        NativeLeash INSTANCE = ASMProxyFactory.create(NativeLeash.class);

        @MethodInvoker(name = "canBeLeashed")
        boolean canBeLeashed(Object entity);
    }
}
