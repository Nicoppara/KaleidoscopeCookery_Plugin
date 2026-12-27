package com.dirges.kaleidoscope.grilling.rack;

import net.momirealms.craftengine.bukkit.plugin.gui.BukkitInventory;
import org.bukkit.inventory.Inventory;
import java.lang.invoke.*;

/** Use Bukkit's cancellable open path while retaining CE's persistent read-only GUI click guards. */
public final class RackInventoryAccess {
    private static final MethodHandle INVENTORY = getter();

    private RackInventoryAccess() {}

    private static MethodHandle getter() {
        try {
            var lookup = MethodHandles.privateLookupIn(BukkitInventory.class, MethodHandles.lookup());
            return lookup.findGetter(BukkitInventory.class, "inventory", Inventory.class);
        } catch (ReflectiveOperationException error) {
            throw new ExceptionInInitializerError(error);
        }
    }

    public static Inventory inventory(net.momirealms.craftengine.core.plugin.gui.Inventory value) {
        if (!(value instanceof BukkitInventory bukkit)) throw new IllegalStateException("Expected a Bukkit GUI inventory");
        try {
            return (Inventory) INVENTORY.invokeExact(bukkit);
        } catch (Error fatal) {
            throw fatal;
        } catch (Throwable error) {
            throw new IllegalStateException("Cannot access the provided CE GUI inventory", error);
        }
    }
}
