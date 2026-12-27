package net.momirealms.craftengine.bukkit.api.event;
import org.bukkit.event.*;
public final class CraftEngineReloadEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
