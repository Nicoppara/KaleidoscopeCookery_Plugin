package com.dirges.kaleidoscope.grilling.orchard;

import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.loot.LootContext;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.world.WorldPosition;
import org.bukkit.GameRule;
import org.bukkit.Material;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** CE evaluates at HIGH; defer just the grass seeds until protection listeners have finished. */
public final class GrassSeedDrops implements Listener, AutoCloseable {
    private record Drop(Item item, WorldPosition position) { }
    private record Break(BlockBreakEvent event, List<Drop> drops) { }
    private static volatile GrassSeedDrops installed;
    private final Map<Thread, Deque<Break>> pending = new ConcurrentHashMap<>();
    private volatile boolean closed;

    public GrassSeedDrops() { installed = this; }

    @EventHandler(priority = EventPriority.LOWEST)
    public void begin(BlockBreakEvent event) {
        if (!closed && event.getBlock().getType() == Material.SHORT_GRASS) {
            var thread = Thread.currentThread();
            var stack = pending.computeIfAbsent(thread, ignored -> new ArrayDeque<>());
            stack.addLast(new Break(event, new ArrayList<>()));
            if (closed) pending.remove(thread, stack);
        }
    }

    static void defer(Item item, LootContext context) {
        var owner = installed;
        if (owner == null || owner.closed || item.count() <= 0) return;
        var stack = owner.pending.get(Thread.currentThread());
        var current = stack == null ? null : stack.peekLast();
        if (current == null || context.player() == null || context.player().platformPlayer() != current.event.getPlayer()) return;
        var block = context.getOptionalParameter(DirectContextParameters.BLOCK).orElse(null);
        var actual = current.event.getBlock();
        if (block == null || context.world().platformWorld() != actual.getWorld()
                || block.x() != actual.getX() || block.y() != actual.getY() || block.z() != actual.getZ()) return;
        var position = context.getOptionalParameter(DirectContextParameters.POSITION).orElse(null);
        if (position == null) return;
        current.drops.add(new Drop(item.copy(), position));
        item.count(0);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void finish(BlockBreakEvent event) {
        var thread = Thread.currentThread(); var stack = pending.get(thread);
        if (stack == null) return;
        Break current = null;
        for (var iterator = stack.iterator(); iterator.hasNext();) {
            var candidate = iterator.next();
            if (candidate.event == event) { current = candidate; iterator.remove(); break; }
        }
        if (stack.isEmpty()) pending.remove(thread, stack);
        if (current == null || closed || event.isCancelled() || !event.isDropItems()
                || !Boolean.TRUE.equals(event.getBlock().getWorld().getGameRuleValue(GameRule.DO_TILE_DROPS))) return;
        for (var drop : current.drops) {
            if (closed || event.isCancelled() || !event.isDropItems()
                    || !Boolean.TRUE.equals(event.getBlock().getWorld().getGameRuleValue(GameRule.DO_TILE_DROPS))) break;
            drop.position.world.dropItemNaturally(drop.position, drop.item);
        }
    }

    @Override public void close() {
        closed = true;
        if (installed == this) installed = null;
        pending.clear();
        HandlerList.unregisterAll(this);
    }
}
