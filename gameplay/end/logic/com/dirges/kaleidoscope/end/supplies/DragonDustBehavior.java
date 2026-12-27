package com.dirges.kaleidoscope.end.supplies;

import com.dirges.kaleidoscope.end.platform.EndPlatform;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.block.behavior.CropBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.DirectionUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.behavior.ItemBehavior;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.proxy.minecraft.world.InteractionHandProxy;
import net.momirealms.craftengine.proxy.minecraft.world.InteractionResultProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.context.UseOnContextProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BonemealableBlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.BlockHitResultProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;

/** Reuses the native attributed bone-meal transaction; only its disposable stack is consumed. */
public final class DragonDustBehavior extends ItemBehavior implements Listener {
    public static final String ID = "kaleidoscope_end:dragon_dust";

    private final ModulePlugin plugin;
    private final EndPlatform platform;
    private final ThreadLocal<Use> active = new ThreadLocal<>();

    private static final class Use {
        final Player player;
        final Location at;
        final EquipmentSlot slot;
        final ItemStack held;
        boolean cancelled;

        Use(Player player, Location at, EquipmentSlot slot, ItemStack held) {
            this.player = player;
            this.at = at;
            this.slot = slot;
            this.held = held.clone();
        }
    }

    public DragonDustBehavior(ModulePlugin plugin, EndPlatform platform) {
        this.plugin = plugin;
        this.platform = platform;
    }

    private static boolean known(Location at) {
        return at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)
                && Bukkit.isOwnedByCurrentRegion(at);
    }

    private boolean ready(Use use) {
        return this.plugin.isEnabled()
                && Bukkit.isOwnedByCurrentRegion(use.player)
                && use.player.isValid()
                && !use.player.isDead()
                && use.player.getWorld() == use.at.getWorld()
                && use.player.getGameMode() != GameMode.SPECTATOR
                && use.player.getGameMode() != GameMode.ADVENTURE
                && known(use.at)
                && use.player.getInventory().getItem(use.slot).equals(use.held);
    }

    private boolean allowed(Use use, Location at) {
        return known(at)
                && at.getWorld() == use.at.getWorld()
                && BukkitCraftEngine.instance().antiGriefProvider().test(use.player, Flag.INTERACT, at)
                && BukkitCraftEngine.instance().antiGriefProvider().test(use.player, Flag.PLACE, at)
                && ready(use);
    }

    private static boolean area(Location at, int radius) {
        for (int x = (at.getBlockX() - radius) >> 4; x <= ((at.getBlockX() + radius) >> 4); x++) {
            for (int z = (at.getBlockZ() - radius) >> 4; z <= ((at.getBlockZ() + radius) >> 4); z++) {
                if (!at.getWorld().isChunkLoaded(x, z)
                        || !Bukkit.isOwnedByCurrentRegion(new Location(at.getWorld(), x * 16, at.getY(), z * 16))) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context) {
        if (context.getPlayer() == null || this.active.get() != null) {
            return InteractionResult.FAIL;
        }
        Player actor = (Player) context.getPlayer().platformPlayer();
        if (!Bukkit.isOwnedByCurrentRegion(actor)) {
            return InteractionResult.FAIL;
        }
        BlockPos pos = context.getClickedPos();
        Location at = new Location((World) context.getLevel().platformWorld(), pos.x(), pos.y(), pos.z());
        EquipmentSlot slot = context.getHand() == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
        ItemStack held = actor.getInventory().getItem(slot);
        if (!Items.id(held).equals(ID)) {
            return InteractionResult.PASS;
        }
        Use use = new Use(actor, at, slot, held);
        if (!ready(use) || actor.hasCooldown(held) || !allowed(use, at)) {
            return InteractionResult.FAIL;
        }
        BlockData data = at.getBlock().getBlockData();
        Object state = BlockStateUtils.blockDataToBlockState(data);
        Object block = BlockStateUtils.getBlockOwner(state);
        int radius;
        if (BonemealableBlockProxy.CLASS.isInstance(block)) {
            ImmutableBlockState custom = CraftEngineBlocks.getCustomBlockState(at.getBlock());
            boolean crop = data instanceof Ageable
                    || (custom != null
                    && (custom.behavior().getFirst(CropBlockBehavior.class) != null || custom.getProperty("age") != null));
            radius = crop ? 1 : 32;
        } else {
            Location side = at.clone().add(context.getClickedFace().stepX(), context.getClickedFace().stepY(), context.getClickedFace().stepZ());
            if (!known(side)) {
                return InteractionResult.FAIL;
            }
            if (side.getBlock().getType() != Material.WATER || !(side.getBlock().getBlockData() instanceof Levelled water) || water.getLevel() != 0) {
                return InteractionResult.PASS;
            }
            radius = 8;
        }
        if (!area(at, radius) || !ready(use)) {
            return InteractionResult.FAIL;
        }
        Object level = context.getLevel().minecraftWorld();
        if (!this.platform.boneMealTransactionAvailable(level)) {
            return InteractionResult.FAIL;
        }
        Item dummy = Item.byId(Key.of("minecraft:bone_meal")).copyWithCount(1);
        Vec3d hit = context.getClickedLocation();
        Object nativeHit = BlockHitResultProxy.INSTANCE.newInstance(
                Vec3Proxy.INSTANCE.newInstance(hit.x(), hit.y(), hit.z()),
                DirectionUtils.toNMSDirection(context.getClickedFace()),
                LocationUtils.toBlockPos(pos),
                context.isInside()
        );
        Object nativeContext = UseOnContextProxy.INSTANCE.newInstance(
                level,
                context.getPlayer().minecraftPlayer(),
                context.getHand() == InteractionHand.MAIN_HAND ? InteractionHandProxy.MAIN_HAND : InteractionHandProxy.OFF_HAND,
                dummy.minecraftItem(),
                nativeHit
        );
        this.active.set(use);
        boolean success;
        try {
            success = InteractionResultProxy.INSTANCE.consumesAction(this.platform.useItemOn(dummy.minecraftItem(), nativeContext));
        } finally {
            this.active.remove();
        }
        if (!success) {
            return InteractionResult.PASS;
        }
        if (!use.cancelled && ready(use)) {
            actor.setCooldown(held, 100);
            if (context.getHand() == InteractionHand.MAIN_HAND) {
                actor.swingMainHand();
            } else {
                actor.swingOffHand();
            }
        }
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void fertilize(BlockFertilizeEvent event) {
        Use use = this.active.get();
        if (use == null || event.getPlayer() != use.player) {
            return;
        }
        if (!ready(use)) {
            event.setCancelled(true);
            return;
        }
        for (BlockState state : event.getBlocks()) {
            if (!allowed(use, state.getLocation())) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void fertilized(BlockFertilizeEvent event) {
        Use use = this.active.get();
        if (use != null && event.getPlayer() == use.player && event.isCancelled()) {
            use.cancelled = true;
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void grow(BlockGrowEvent event) {
        Use use = this.active.get();
        if (use != null && !allowed(use, event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void grew(BlockGrowEvent event) {
        Use use = this.active.get();
        if (use != null && event.isCancelled()) {
            use.cancelled = true;
        }
    }
}
