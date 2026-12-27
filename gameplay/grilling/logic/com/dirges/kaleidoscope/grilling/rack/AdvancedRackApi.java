package com.dirges.kaleidoscope.grilling.rack;

import com.dirges.kaleidoscope.grilling.pantry.OilPressApi;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;
import java.util.*;
import java.util.function.Predicate;

/** Source automation contract. Call on the rack's Folia region; these methods never load chunks. */
public final class AdvancedRackApi {
    public record BorrowReceipt(UUID world, BlockPos pos, int slot) {
        public BorrowReceipt {
            Objects.requireNonNull(world);
            pos = new BlockPos(pos.x(), pos.y(), pos.z());
        }

        private AdvancedRackController resolve(World destination) {
            if (!world.equals(destination.getUID())) return null;
            return OilPressApi.controller(destination, pos, AdvancedRackController.class);
        }
    }

    public record BorrowResult(ItemStack stack, BorrowReceipt receipt) {
        public boolean success() { return receipt != null && !stack.isEmpty(); }
    }
    public record ReturnResult(boolean success, ItemStack remainder) {}

    private AdvancedRackApi() {}

    public static BorrowResult borrow(Location at, Predicate<ItemStack> predicate, boolean simulate) {
        Objects.requireNonNull(predicate);
        if (at != null && at.isWorldLoaded()) {
            // Capture the source before the caller's predicate can mutate the supplied location.
            World world = at.getWorld();
            var pos = new BlockPos(at.getBlockX(), at.getBlockY(), at.getBlockZ());
            var rack = OilPressApi.controller(world, pos, AdvancedRackController.class);
            if (rack != null) {
                var loan = AdvancedRackTransactions.borrow(rack, predicate, simulate);
                if (loan != null) return new BorrowResult(loan.item(), new BorrowReceipt(world.getUID(), pos, loan.slot()));
            }
        }
        return new BorrowResult(ItemStack.empty(), null);
    }

    public static ReturnResult returnBorrowed(World world, BorrowReceipt receipt, ItemStack returned, boolean simulate) {
        Objects.requireNonNull(world);
        ItemStack copy = returned.clone();
        if (receipt != null && !copy.isEmpty()) {
            var rack = receipt.resolve(world);
            if (rack != null && AdvancedRackTransactions.returnBorrowed(rack, receipt.slot(), copy, simulate))
                return new ReturnResult(true, ItemStack.empty());
        }
        return new ReturnResult(false, copy);
    }
}
