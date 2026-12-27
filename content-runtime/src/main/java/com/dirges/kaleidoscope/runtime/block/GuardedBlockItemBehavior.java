package com.dirges.kaleidoscope.runtime.block;

import java.util.List;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.item.behavior.BlockItemBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Anti-grief and Folia-region-guarded BlockItemBehavior with atomic revert on placement failure.
 */
public class GuardedBlockItemBehavior extends BlockItemBehavior {
    private record Placement(BlockPlaceContext context, ItemStack held) { }

    private static final class Rejected extends RuntimeException { }

    private static final ThreadLocal<Placement> active = new ThreadLocal<>();
    private final String itemId;

    // Only reconcile a successful placement if CE debited a detached stack.
    // Never refund, touch the other hand, or overwrite a replacement stack.
    static boolean needsDebit(boolean success, boolean creative, int before, int after, boolean sameItem) {
        return success && !creative && before > 0 && after == before && sameItem;
    }

    public GuardedBlockItemBehavior(Key item, Key block) {
        super(block);
        this.itemId = item.asString();
    }

    private static boolean known(Location at) {
        return at.getWorld() != null
                && at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)
                && Bukkit.isOwnedByCurrentRegion(at);
    }

    private boolean known(UseOnContext context, BlockPos pos) {
        return known(new Location((World) context.getLevel().platformWorld(), pos.x(), pos.y(), pos.z()));
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context) {
        if (!known(context, context.getClickedPos())
                || !known(context, context.getClickedPos().relative(context.getClickedFace()))) {
            return InteractionResult.FAIL;
        }
        return super.useOnBlock(context);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        if (!known(context, context.getClickedPos())
                || !known(context, context.getAgainstPos())
                || context.getPlayer() == null) {
            return InteractionResult.FAIL;
        }
        Player actor = (Player) context.getPlayer().platformPlayer();
        BlockPos pos = context.getClickedPos();
        Location at = new Location((World) context.getLevel().platformWorld(), pos.x(), pos.y(), pos.z());
        if (!Bukkit.isOwnedByCurrentRegion(actor)
                || actor.getWorld() != at.getWorld()
                || !actor.isValid()
                || actor.isDead()
                || actor.getGameMode() == GameMode.SPECTATOR
                || !context.getItem().id().asString().equals(this.itemId)
                || !BukkitCraftEngine.instance().antiGriefProvider().test(actor, Flag.PLACE, at)) {
            return InteractionResult.FAIL;
        }
        Placement previous = active.get();
        if (previous != null) return InteractionResult.FAIL;
        var inventory = actor.getInventory();
        int slot = context.getHand() == InteractionHand.MAIN_HAND ? inventory.getHeldItemSlot() : 40;
        var held = ItemStackUtils.getBukkitStack(context.getItem()).clone();
        if (held.isEmpty() || !held.equals(inventory.getItem(slot))) return InteractionResult.FAIL;
        boolean creative = context.getPlayer().isCreativeMode();
        active.set(new Placement(context, held));
        try {
            var result = super.place(context);
            var current = inventory.getItem(slot);
            if (current != null && needsDebit(result.success(), creative, held.getAmount(),
                    current.getAmount(), held.isSimilar(current))) {
                inventory.setItem(slot, current.getAmount() == 1 ? null : current.asQuantity(current.getAmount()-1));
            }
            return result;
        } catch (Rejected rejected) {
            return InteractionResult.FAIL;
        } finally {
            if (previous == null) {
                active.remove();
            } else {
                active.set(previous);
            }
        }
    }

    @Override
    protected boolean placeBlock(Location at, ImmutableBlockState state, List<BlockState> revert) {
        Placement placement = active.get();
        if (placement == null) {
            throw new IllegalStateException("Placement context missing");
        }
        BlockPlaceContext context = placement.context();
        Player actor = (Player) context.getPlayer().platformPlayer();
        EquipmentSlot slot = context.getHand() == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
        if (!Bukkit.isOwnedByCurrentRegion(actor)
                || !known(at)
                || actor.getWorld() != at.getWorld()
                || !actor.isValid()
                || actor.isDead()
                || actor.getGameMode() == GameMode.SPECTATOR
                || !context.getLevel().getBlock(context.getClickedPos()).canBeReplaced(context)
                || !BukkitCraftEngine.instance().antiGriefProvider().test(actor, Flag.PLACE, at)
                || !Bukkit.isOwnedByCurrentRegion(actor)
                || !known(at)
                || !actor.getInventory().getItem(slot).equals(placement.held())) {
            throw new Rejected();
        }
        try {
            if (!super.placeBlock(at, state, revert)) {
                throw new Rejected();
            }
            return true;
        } catch (RuntimeException failure) {
            if (known(at) && CraftEngineBlocks.getCustomBlockState(at.getBlock()) == state) {
                for (BlockState old : revert) {
                    old.update(true, false);
                }
            }
            throw failure;
        }
    }
}
