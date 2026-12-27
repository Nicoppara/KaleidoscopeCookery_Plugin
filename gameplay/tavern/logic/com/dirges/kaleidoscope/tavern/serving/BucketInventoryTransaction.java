package com.dirges.kaleidoscope.tavern.serving;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.function.BooleanSupplier;

/** Dispenser's native single-slot replacement, ascending-slot insertion, or output ejection. */
final class BucketInventoryTransaction {
    record Change(int slot, ItemStack before, ItemStack after) {}
    record Plan(List<Change> changes, ItemStack overflow) {}

    private BucketInventoryTransaction() {}

    static Plan plan(ItemStack[] storage, int source, ItemStack result, int inventoryLimit) {
        if (source < 0 || source >= storage.length || empty(storage[source]) || empty(result) || result.getAmount() != 1) {
            throw new IllegalArgumentException("Expected an occupied dispenser slot and one result");
        }
        ItemStack input = storage[source].clone();
        if (input.getAmount() == 1) return new Plan(List.of(new Change(source, input, result.clone())), null);
        var debit = new Change(source, input, input.asQuantity(input.getAmount()-1));
        int limit = Math.min(inventoryLimit, result.getMaxStackSize());
        for (int slot=0; slot<storage.length; slot++) {
            if (slot == source) continue;
            ItemStack there = storage[slot];
            if (empty(there) && limit > 0) return new Plan(List.of(debit, new Change(slot, null, result.clone())), null);
            if (!empty(there) && there.isSimilar(result) && there.getAmount() < limit) {
                return new Plan(List.of(debit, new Change(slot, there.clone(), there.asQuantity(there.getAmount()+1))), null);
            }
        }
        return new Plan(List.of(debit), result.clone());
    }

    static boolean unchanged(Inventory inventory, Plan plan) {
        return matches(inventory, plan, false);
    }

    private static boolean matches(Inventory inventory, Plan plan, boolean applied) {
        for (Change change : plan.changes) {
            if (!same(inventory.getItem(change.slot), applied ? change.after : change.before)) return false;
        }
        return true;
    }

    static boolean commit(Inventory inventory, Plan plan, BooleanSupplier valid, BooleanSupplier sourceOwned, BooleanSupplier drain) {
        if (!valid.getAsBoolean() || !unchanged(inventory,plan)) return false;
        int written=0;
        boolean committed=false;
        Throwable failure=null;
        try {
            for (Change change : plan.changes) {
                if (!valid.getAsBoolean() || !same(inventory.getItem(change.slot),change.before)) return false;
                written++;
                inventory.setItem(change.slot,change.after.clone());
            }
            committed=valid.getAsBoolean() && matches(inventory, plan, true) && drain.getAsBoolean();
            return committed;
        } catch (RuntimeException | LinkageError error) {
            failure=error;
            throw error;
        } finally {
            if (!committed) {
                try { rollback(inventory,plan,written,sourceOwned); }
                catch (RuntimeException | LinkageError restore) {
                    if (failure==null) throw restore;
                    failure.addSuppressed(restore);
                }
            }
        }
    }

    private static void rollback(Inventory inventory, Plan plan, int written, BooleanSupplier sourceOwned) {
        RuntimeException error=null;
        while (written>0) {
            var change=plan.changes.get(--written);
            try {
                if (sourceOwned.getAsBoolean() && same(inventory.getItem(change.slot),change.after)) {
                    inventory.setItem(change.slot,change.before==null?null:change.before.clone());
                }
            } catch (RuntimeException failure) { if (error==null) error=failure; else error.addSuppressed(failure); }
        }
        if (error!=null) throw error;
    }

    private static boolean empty(ItemStack stack) { return stack==null || stack.isEmpty(); }
    private static boolean same(ItemStack a, ItemStack b) { return empty(b) ? empty(a) : b.equals(a); }
}
