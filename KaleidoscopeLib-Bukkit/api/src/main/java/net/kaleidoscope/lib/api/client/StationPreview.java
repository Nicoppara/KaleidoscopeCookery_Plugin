package net.kaleidoscope.lib.api.client;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Optional view of an already loaded block controller. Called only on its owning region after an access check. */
public interface StationPreview {
    /** Return an empty title when the view is not available. Additional positions need their own permission checks. */
    String preview(Player viewer, Output output);

    interface Output {
        void item(ItemStack stack, int progress);
        default void item(ItemStack stack) { item(stack, -1); }
        void detail(Material icon, String text, int progress);

        static int percent(long amount, long total) {
            if (amount <= 0 || total <= 0) return 0;
            return amount >= total ? 100 : Math.min(99, (int) (amount * 100.0 / total));
        }
    }
}
