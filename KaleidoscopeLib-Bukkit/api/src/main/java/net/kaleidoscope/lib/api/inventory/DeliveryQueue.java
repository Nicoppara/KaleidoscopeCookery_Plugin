package net.kaleidoscope.lib.api.inventory;

import java.io.IOException;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public interface DeliveryQueue extends AutoCloseable {
    /** Saves a stable ticket without delivering yet. On I/O failure it remains queued in memory and throws. */
    void remember(UUID ticket,UUID player,ItemStack item) throws IOException;
    /** Persists a return then attempts delivery on the next player tick. */
    void defer(Player player,ItemStack item);
    void retry(Player player);
    @Override void close();
}
