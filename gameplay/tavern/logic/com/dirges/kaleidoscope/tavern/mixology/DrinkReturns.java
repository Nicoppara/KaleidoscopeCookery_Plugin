package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.kaleidoscope.lib.api.inventory.*;
import java.util.UUID;
import java.util.logging.Level;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Glassware keeps its stable consumption ticket and one-at-a-time delivery policy. */
public final class DrinkReturns {
    private final KaleidoscopeTavernPlugin plugin;
    private final DeliveryQueue queue;
    public DrinkReturns(KaleidoscopeTavernPlugin plugin){this.plugin=plugin;queue=plugin.context().inventories().deliveryQueue("pending-glassware-v1.tsv",InventoryService.DeliveryMode.ONE_AT_A_TIME);}
    public void remember(UUID ticket,UUID player,byte[] item){
        try{queue.remember(ticket,player,ItemStack.deserializeBytes(item));}
        catch(java.io.IOException error){plugin.getLogger().log(Level.SEVERE,"Glassware return retained in memory; persistence failed for "+player,error);}
    }
    public void retry(Player player){queue.retry(player);}
}
