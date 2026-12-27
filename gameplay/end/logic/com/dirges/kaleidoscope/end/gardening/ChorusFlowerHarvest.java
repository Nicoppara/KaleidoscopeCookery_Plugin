package com.dirges.kaleidoscope.end.gardening;

import io.papermc.paper.event.block.PlayerShearBlockEvent;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public final class ChorusFlowerHarvest implements Listener {
    private static final List<BlockFace> FACES = List.of(
            BlockFace.DOWN, BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST);

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void use(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK
                || event.getClickedBlock() == null
                || event.getHand() == null
                || event.getClickedBlock().getType() != Material.CHORUS_FLOWER
                || !Items.id(event.getItem()).equals("minecraft:shears")) {
            return;
        }
        Player actor = event.getPlayer();
        Block block = event.getClickedBlock();
        EquipmentSlot slot = event.getHand();
        if (actor.getGameMode() == GameMode.SPECTATOR
                || actor.isDead()
                || !Bukkit.isOwnedByCurrentRegion(actor)
                || !Bukkit.isOwnedByCurrentRegion(block)
                || actor.getWorld() != block.getWorld()
                || actor.getLocation().distanceSquared(block.getLocation().add(0.5, 0.5, 0.5)) > 64) {
            return;
        }
        BlockData before = block.getBlockData().clone();
        ItemStack held = actor.getInventory().getItem(slot).clone();
        ItemStack petals = Items.create("kaleidoscope_end:chorus_petal", 2);
        if (petals == null) {
            return;
        }
        if (!BukkitCraftEngine.instance().antiGriefProvider().test(actor, Flag.INTERACT, block.getLocation())
                || !BukkitCraftEngine.instance().antiGriefProvider().test(actor, Flag.BREAK, block.getLocation())) {
            return;
        }
        PlayerShearBlockEvent shear = new PlayerShearBlockEvent(actor, block, held.clone(), slot, new ArrayList<>(List.of(petals)));
        shear.callEvent();
        event.setCancelled(true);
        if (shear.isCancelled()
                || !Bukkit.isOwnedByCurrentRegion(actor)
                || !Bukkit.isOwnedByCurrentRegion(block)
                || actor.isDead()
                || actor.getGameMode() == GameMode.SPECTATOR
                || actor.getWorld() != block.getWorld()
                || actor.getLocation().distanceSquared(block.getLocation().add(0.5, 0.5, 0.5)) > 64
                || !before.equals(block.getBlockData())
                || !held.equals(actor.getInventory().getItem(slot))) {
            return;
        }
        MultipleFacing plant = (MultipleFacing) Material.CHORUS_PLANT.createBlockData();
        for (BlockFace face : FACES) {
            Block other = block.getRelative(face);
            if (!other.getWorld().isChunkLoaded(other.getX() >> 4, other.getZ() >> 4) || !Bukkit.isOwnedByCurrentRegion(other)) {
                return;
            }
            plant.setFace(face, other.getType() == Material.CHORUS_FLOWER || other.getType() == Material.CHORUS_PLANT);
        }
        block.setBlockData(plant, true);
        if (actor.getGameMode() != GameMode.CREATIVE) {
            actor.damageItemStack(slot, 1);
        }
        for (ItemStack drop : shear.getDrops()) {
            if (drop != null && !drop.isEmpty()) {
                block.getWorld().dropItem(block.getLocation().add(0.5, 0.5, 0.5), drop);
            }
        }
        block.getWorld().playSound(block.getLocation(), Sound.ENTITY_SHEEP_SHEAR, SoundCategory.PLAYERS, 1, 1);
    }
}
