package com.dirges.kaleidoscope.grilling.rack;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.PlayerProxy;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryView;
import java.util.concurrent.atomic.AtomicBoolean;
import static com.dirges.kaleidoscope.grilling.rack.AdvancedRackFeedbackBridge.guards;
import static com.dirges.kaleidoscope.grilling.rack.AdvancedRackFeedbackBridge.menus;

public final class AdvancedRackFeedback {
    private AdvancedRackFeedback(){ }
    public static Object menu(Player player,InventoryView expected){return player.getOpenInventory()==expected?PlayerProxy.INSTANCE.getContainerMenu(BukkitAdaptor.adapt(player).minecraftPlayer()):null;}
    public static void track(Object menu,AdvancedRackController rack,Player player,KaleidoscopeGrillingPlugin plugin){
        var reported=new AtomicBoolean();
        java.util.function.Consumer<RuntimeException> error=failed->{if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Advanced rack click sound failed",failed);};
        guards.put(menu,()->{try{return rack.accessible(player);}catch(RuntimeException failed){error.accept(failed);return false;}});menus.put(menu,()->{
            try{if(!rack.valid())return null;int before=rack.itemCount();return ()->{try{if(rack.valid())rack.feedback(before);}catch(RuntimeException failed){error.accept(failed);}};}
            catch(RuntimeException failed){error.accept(failed);return null;}
        });
    }
    public static void forget(Object menu) {
        if (menu != null) { menus.remove(menu); guards.remove(menu); }
    }
    public static void clear() { menus.clear(); guards.clear(); }
}
