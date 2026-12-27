package com.dirges.kaleidoscope.chinesefood;

import com.dirges.kaleidoscope.runtime.block.RegionBlockAccess;
import com.dirges.kaleidoscope.runtime.util.Items;
import java.util.concurrent.ThreadLocalRandom;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerBedLeaveEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import com.destroystokyo.paper.event.player.PlayerSetSpawnEvent;
import org.bukkit.persistence.PersistentDataType;

/** Use the native two-part bed so vanilla still checks monsters, distance, obstruction and time. */
final class StrawBeds implements Listener {
    private static final String ID = "kaleidoscope_chinesefood:straw_bed";
    private static final NamespacedKey WAKES = new NamespacedKey("kaleidoscope_chinesefood", "sleep_in_straw_bed");
    private final ModulePlugin plugin;

    StrawBeds(ModulePlugin plugin) { this.plugin = plugin; }

    // Beds have no native block entity on 26.2. Each chunk stores only its own marked bed cells.
    private static NamespacedKey key(Block block) {
        return new NamespacedKey("kaleidoscope_chinesefood", "straw_bed/" + (block.getX() & 15)
                + "/" + block.getY() + "/" + (block.getZ() & 15));
    }
    private static Long stamp(Block block) {
        return block.getChunk().getPersistentDataContainer().get(key(block), PersistentDataType.LONG);
    }
    private static void tag(Block block, Long token) {
        var data = block.getChunk().getPersistentDataContainer();
        if (token == null) data.remove(key(block));
        else data.set(key(block), PersistentDataType.LONG, token);
    }

    private record Pair(Block head, Block foot) {
        static Pair at(Block block) {
            if (block == null || block.getType() != Material.BROWN_BED || !(block.getBlockData() instanceof Bed data)) return null;
            boolean head = data.getPart() == Bed.Part.HEAD;
            var side = head ? data.getFacing().getOppositeFace() : data.getFacing();
            var at = block.getLocation().add(side.getDirection());
            if (!RegionBlockAccess.owned(at)) return null;
            var partner = at.getBlock();
            if (partner.getType() != block.getType() || !(partner.getBlockData() instanceof Bed other)
                    || other.getPart() == data.getPart() || other.getFacing() != data.getFacing()) return null;
            return head ? new Pair(block, partner) : new Pair(partner, block);
        }
        boolean allowed(ModulePlugin plugin, Player actor, Action action) {
            var access = plugin.context().protection();
            return access.allowed(actor, action, head.getLocation()) && access.allowed(actor, action, foot.getLocation());
        }
        Long token() {
            var id = stamp(head);
            return id != null && id.equals(stamp(foot)) ? id : null;
        }
        void mark(Long id) {
            tag(head, id);
            tag(foot, id);
        }
        boolean consume(long expected) {
            if (!RegionBlockAccess.owned(head.getLocation()) || !RegionBlockAccess.owned(foot.getLocation())
                    || !this.equals(at(head)) || !Long.valueOf(expected).equals(token())) return false;
            mark(null);
            head.setType(Material.AIR, false);
            foot.setType(Material.AIR, false);
            head.getWorld().playSound(head.getLocation(),Sound.BLOCK_GRASS_BREAK,SoundCategory.BLOCKS,.9f,1f);
            return true;
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void placed(BlockPlaceEvent event) {
        if (event.getBlockPlaced().getType() != Material.BROWN_BED || !ID.equals(Items.id(event.getItemInHand()))) return;
        var pair = Pair.at(event.getBlockPlaced());
        if (pair == null || !pair.allowed(plugin, event.getPlayer(), Action.PLACE)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void afterPlacement(BlockPlaceEvent event) {
        if (!event.canBuild() || event.getBlockPlaced().getType() != Material.BROWN_BED) return;
        var pair = Pair.at(event.getBlockPlaced());
        if (pair == null) return;
        pair.mark(ID.equals(Items.id(event.getItemInHand())) ? ThreadLocalRandom.current().nextLong() : null);
    }

    private boolean marked(Block block) {
        return block.getType() == Material.BROWN_BED && stamp(block) != null;
    }

    // Delay cleanup through the native drop callback. Never clear markers belonging to a later placement.
    private void removing(Block block) {
        var pair = Pair.at(block);
        if (pair == null) return;
        var token = pair.token();
        if (token == null) return;
        ModuleTasks.region().runDelayed(plugin, pair.head.getLocation(), task -> {
            if (!RegionBlockAccess.owned(pair.head.getLocation()) || !RegionBlockAccess.owned(pair.foot.getLocation())
                    || pair.equals(Pair.at(pair.head))) return;
            if (token.equals(stamp(pair.head))) tag(pair.head, null);
            if (token.equals(stamp(pair.foot))) tag(pair.foot, null);
        }, 1);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void protectHalves(BlockBreakEvent event) {
        var block = event.getBlock();
        if (!marked(block)) return;
        var pair = Pair.at(block);
        if (pair != null && pair.token() != null && !pair.allowed(plugin, event.getPlayer(), Action.BREAK)) {
            event.setCancelled(true);
        } else if (pair == null && block.getBlockData() instanceof Bed data) {
            var side = data.getPart() == Bed.Part.HEAD ? data.getFacing().getOppositeFace() : data.getFacing();
            if (!RegionBlockAccess.owned(block.getLocation().add(side.getDirection()))) event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void broken(BlockBreakEvent event) { removing(event.getBlock()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void burnt(BlockBurnEvent event) { removing(event.getBlock()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void explode(BlockExplodeEvent event) { event.blockList().forEach(this::removing); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void explode(EntityExplodeEvent event) { event.blockList().forEach(this::removing); }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void interact(PlayerInteractEvent event) {
        if (event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK
                || event.useInteractedBlock() == Event.Result.DENY) return;
        var block = event.getClickedBlock();
        if (block == null || !marked(block)) return;
        var actor = event.getPlayer();
        if (actor.isSneaking() && (!actor.getInventory().getItemInMainHand().isEmpty()
                || !actor.getInventory().getItemInOffHand().isEmpty())) return;
        var bed = Pair.at(block);
        var key = bed == null ? null : bed.token();
        if (key == null || actor.getGameMode() == GameMode.SPECTATOR || !bed.allowed(plugin, actor, Action.INTERACT)
                || !bed.allowed(plugin, actor, Action.BREAK)) {
            event.setCancelled(true);
            return;
        }
        if (!block.getWorld().isBedWorks()) {
            event.setCancelled(true);
            bed.consume(key);
        }
    }

    // The server can offer a new spawn even on a daytime or otherwise unsuccessful sleep attempt.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void spawn(PlayerSetSpawnEvent event) {
        if (event.getCause() != PlayerSetSpawnEvent.Cause.BED) return;
        var at = event.getLocation();
        if (RegionBlockAccess.owned(at) && marked(at.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void wake(PlayerBedLeaveEvent event) {
        var bed = Pair.at(event.getBed());
        var key = bed == null ? null : bed.token();
        if (key == null || !event.getPlayer().isSleeping()) return;
        var player = event.getPlayer();
        // Let the native wake-up choose a safe exit before removing the bed. Never consume a replacement.
        ModuleTasks.region().runDelayed(plugin, bed.head.getLocation(), task -> {
            if (!bed.consume(key)) return;
            ModuleTasks.entity(player).run(plugin, ignored -> {
                var data = player.getPersistentDataContainer();
                data.set(WAKES, PersistentDataType.INTEGER, data.getOrDefault(WAKES,PersistentDataType.INTEGER,0) + 1);
            }, null);
        }, 1);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void drop(BlockDropItemEvent event) {
        if (event.getBlockState().getType() != Material.BROWN_BED
                || stamp(event.getBlock()) == null) return;
        for (var drop : event.getItems()) {
            if (drop.getItemStack().getType() != Material.BROWN_BED) continue;
            var replacement = Items.create(ID, 1);
            if (replacement != null) drop.setItemStack(replacement);
            break;
        }
    }
}
