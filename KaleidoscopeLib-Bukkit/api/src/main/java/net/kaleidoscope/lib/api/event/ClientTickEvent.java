package net.kaleidoscope.lib.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/** At most once per server tick, always on the player's owning thread. */
public final class ClientTickEvent extends PlayerEvent {
    private static final HandlerList HANDLERS=new HandlerList();
    public ClientTickEvent(Player player){super(player);}
    @Override public HandlerList getHandlers(){return HANDLERS;}
    public static HandlerList getHandlerList(){return HANDLERS;}
}
