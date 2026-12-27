package com.dirges.kaleidoscope.cookery.stations.events;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.inventory.ItemStack;

/** One successful kitchen action. A dispenser has no player. */
public abstract class ChoppingBoardCutEvent extends Event {
    private final Player player;
    private final Location location;
    private final ItemStack tool;

    private ChoppingBoardCutEvent(Player player, Location location, ItemStack tool) {
        this.player = player;
        this.location = location.clone();
        this.tool = tool.clone();
    }

    public Player getPlayer() { return player; }
    public Location getLocation() { return location.clone(); }
    public ItemStack getTool() { return tool.clone(); }

    public static final class Pre extends ChoppingBoardCutEvent implements Cancellable {
        private static final HandlerList HANDLERS = new HandlerList();
        private boolean cancelled;
        public Pre(Player player, Location location, ItemStack tool) { super(player, location, tool); }
        public boolean isCancelled() { return cancelled; }
        public void setCancelled(boolean value) { cancelled = value; }
        public HandlerList getHandlers() { return HANDLERS; }
        public static HandlerList getHandlerList() { return HANDLERS; }
    }

    public static final class Post extends ChoppingBoardCutEvent {
        private static final HandlerList HANDLERS = new HandlerList();
        public Post(Player player, Location location, ItemStack tool) { super(player, location, tool); }
        public HandlerList getHandlers() { return HANDLERS; }
        public static HandlerList getHandlerList() { return HANDLERS; }
    }
}
