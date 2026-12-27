package com.dirges.kaleidoscope.end.excavation;

import io.papermc.paper.event.block.DragonEggFormEvent;
import com.dirges.kaleidoscope.runtime.combat.ProjectileAttribution;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;

import java.util.Objects;

/** Paper's egg-formation event replaces the source Mixin; inventory work follows the killer's region. */
public final class ArchaeologyAcquisition implements Listener {
    public static final String EGG = "kaleidoscope_end:suspicious_dragon_egg";
    private final ModulePlugin plugin;

    public ArchaeologyAcquisition(ModulePlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void egg(DragonEggFormEvent event) {
        if (!this.plugin.isEnabled()
                || event.getNewState().getType() != Material.DRAGON_EGG
                || !Bukkit.isOwnedByCurrentRegion(event.getBlock().getLocation())) {
            return;
        }
        BlockDefinition block = CraftEngineBlocks.byId(Key.of(EGG));
        if (block != null) {
            event.getNewState().setBlockData(CraftEngineBlocks.getBukkitBlockData(block.defaultState()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void dragon(EntityDeathEvent event) {
        if (!this.plugin.isEnabled()
                || event.getEntityType() != EntityType.ENDER_DRAGON
                || !(ProjectileAttribution.attacker(event.getDamageSource()) instanceof Player actor)) {
            return;
        }
        Runnable convert = () -> {
            if (!this.plugin.isEnabled() || !Bukkit.isOwnedByCurrentRegion(actor) || !actor.isValid() || actor.isDead()) {
                return;
            }
            PlayerInventory inventory = actor.getInventory();
            int size = inventory.getStorageContents().length;
            for (int slot = 0; slot < size; slot++) {
                if (!Bukkit.isOwnedByCurrentRegion(actor)) {
                    return;
                }
                ItemStack original = inventory.getItem(slot);
                if (original == null
                        || original.getType() != Material.DRAGON_EGG
                        || !Items.key(original).equals(Key.of("minecraft:dragon_egg"))) {
                    continue;
                }
                ItemStack replacement = Items.create(EGG, original.getAmount());
                if (replacement != null
                        && Bukkit.isOwnedByCurrentRegion(actor)
                        && Objects.equals(inventory.getItem(slot), original)) {
                    inventory.setItem(slot, replacement);
                }
            }
        };
        if (Bukkit.isOwnedByCurrentRegion(actor)) {
            convert.run();
        } else {
            net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(actor).run(this.plugin, task -> convert.run(), null);
        }
    }
}
