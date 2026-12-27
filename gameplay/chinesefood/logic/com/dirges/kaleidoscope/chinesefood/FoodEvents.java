package com.dirges.kaleidoscope.chinesefood;

import com.dirges.kaleidoscope.runtime.util.Items;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.entity.Item;

final class FoodEvents implements Listener {
    private final net.kaleidoscope.lib.api.inventory.InventoryService inventories;

    FoodEvents(net.kaleidoscope.lib.api.inventory.InventoryService inventories) {
        this.inventories = inventories;
    }

    private static final String NS="kaleidoscope_chinesefood:";

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void press(PlayerItemConsumeEvent event){
        if(!Items.id(event.getItem()).equals(NS+"mooncake_mold"))return;
        event.setCancelled(true);
        var player=event.getPlayer();
        if (!org.bukkit.Bukkit.isOwnedByCurrentRegion(player)) return;
        var hand=event.getHand();
        var inventory=player.getInventory();
        var other=hand==EquipmentSlot.HAND?EquipmentSlot.OFF_HAND:EquipmentSlot.HAND;
        var dough=inventory.getItem(other);
        if(!event.getItem().isSimilar(inventory.getItem(hand)) || dough==null || dough.isEmpty()
                || !"kaleidoscopecookery:stuffed_dough_food".equals(Items.id(dough)))return;
        var cake=Items.create(NS+"raw_mooncake",1);
        if(cake==null||cake.isEmpty())return;
        var expected = dough.clone();
        var mold = inventory.getItem(hand).clone();
        var left = player.getGameMode() == org.bukkit.GameMode.CREATIVE
                ? expected : expected.asQuantity(expected.getAmount() - 1);
        inventories.replaceHand(player, other, expected, left, java.util.List.of(cake),
                () -> org.bukkit.Bukkit.isOwnedByCurrentRegion(player) && mold.equals(inventory.getItem(hand)),
                () -> true);
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void seeds(org.bukkit.event.block.BlockDropItemEvent event){
        var type=event.getBlockState().getType();
        if(type!=org.bukkit.Material.SHORT_GRASS && type!=org.bukkit.Material.TALL_GRASS)return;
        var equipment=event.getPlayer().getInventory();
        var tool=equipment.getItemInMainHand();
        var hat=equipment.getHelmet();
        if(hat==null || tool.getType()==org.bukkit.Material.SHEARS ||
                !java.util.Set.of("kaleidoscopecookery:straw_hat","kaleidoscopecookery:straw_hat_flower",
                        "kaleidoscopecookery:straw_hat_grass_seeds").contains(Items.id(hat)))return;
        var random=java.util.concurrent.ThreadLocalRandom.current();
        if(random.nextFloat()>=0.15f)return;
        int count=1+random.nextInt(1+2*Math.min(31,tool.getEnchantmentLevel(org.bukkit.enchantments.Enchantment.FORTUNE)));
        var seeds=Items.create(NS+"eggplant_seed",count);
        if(seeds!=null && !seeds.isEmpty())event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(),seeds);
    }

    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true)
    public void fish(PlayerFishEvent event){
        if(event.getState()!=PlayerFishEvent.State.CAUGHT_FISH || !(event.getCaught() instanceof Item catchItem)
                || !Items.id(catchItem.getItemStack()).startsWith("minecraft:")
                || !org.bukkit.Tag.ITEMS_FISHES.isTagged(catchItem.getItemStack().getType())
                || java.util.concurrent.ThreadLocalRandom.current().nextInt(5)!=0)return;
        var fish=Items.create(NS+"yellow_croaker",1);
        if(fish!=null&&!fish.isEmpty())catchItem.setItemStack(fish);
    }
}
