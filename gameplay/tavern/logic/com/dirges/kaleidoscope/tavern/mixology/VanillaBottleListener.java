package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.item.behavior.BlockItemBehavior;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.Bukkit;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

/** Native bottles keep native item use; only sneaking block placement is delegated to CE. */
public final class VanillaBottleListener implements Listener {
    private final KaleidoscopeTavernPlugin plugin;
    public VanillaBottleListener(KaleidoscopeTavernPlugin plugin) { this.plugin = plugin; }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void place(PlayerInteractEvent event) {
        if (event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null || event.getHand() == null
                || !event.getPlayer().isSneaking() || event.useItemInHand() == Event.Result.DENY || event.useInteractedBlock() == Event.Result.DENY) return;
        var player = event.getPlayer();
        var stack = event.getHand() == EquipmentSlot.HAND ? player.getInventory().getItemInMainHand() : player.getInventory().getItemInOffHand();
        String id = Items.id(stack);
        boolean water = stack.getItemMeta() instanceof PotionMeta potion && (potion.getBasePotionType() == null || potion.getBasePotionType() == PotionType.WATER);
        String block = BottleBlockMapping.block(id, water);
        if (block == null || !plugin.getConfig().getBoolean("vanilla-bottle-placement." + block, true)) return;
        var adapter = BukkitAdaptor.adapt(player);
        if (adapter == null) return;
        var clicked = event.getClickedBlock();
        if (!Bukkit.isOwnedByCurrentRegion(clicked.getLocation()) || !Bukkit.isOwnedByCurrentRegion(clicked.getRelative(event.getBlockFace()).getLocation())) return;
        var point = event.getInteractionPoint();
        if (point == null) point = clicked.getLocation().add(.5, .5, .5);
        var hit = new BlockHitResult(new Vec3d(point.getX(), point.getY(), point.getZ()), Direction.valueOf(event.getBlockFace().name()),
                new BlockPos(clicked.getX(), clicked.getY(), clicked.getZ()), false);
        var context = new UseOnContext(adapter, event.getHand() == EquipmentSlot.HAND ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, ItemStackUtils.wrap(stack), hit);
        if (new BlockItemBehavior(Key.of("kaleidoscope_tavern:" + block)).useOnBlock(context).success()) event.setCancelled(true);
    }
}
