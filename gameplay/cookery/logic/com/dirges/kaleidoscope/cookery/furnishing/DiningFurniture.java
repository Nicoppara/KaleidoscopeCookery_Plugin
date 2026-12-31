package com.dirges.kaleidoscope.cookery.furnishing;

import com.dirges.kaleidoscope.runtime.block.RegionBlockAccess;
import com.dirges.kaleidoscope.runtime.block.ExtensionShapes;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityRemoveEvent;

public final class DiningFurniture implements Listener, AutoCloseable {
    private static final String NS = "kaleidoscopecookery:";
    private final Set<ItemDisplay> seats = ConcurrentHashMap.newKeySet();
    private final ModulePlugin plugin;
    private volatile boolean closed;

    public static void register(ModulePlugin plugin) {
        var context = plugin.context();
        var furniture = context.own(new DiningFurniture(plugin));
        var shapes = context.own(new ExtensionShapes());
        var benches = context.own(new BambooBenches(plugin, furniture));
        net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviors.register(
                Key.of(NS + "bamboo_bench"), (definition, config) -> benches.template(definition));
        context.registerListener(furniture);
        context.registerListener(shapes);
        BlockBehaviors.register(Key.of(NS + "long_bench"), (block, section) -> new BenchBehavior(block, furniture));
        BlockBehaviors.register(Key.of(NS + "eight_immortals_table"), (block, section) -> new SquareDiningTable(block, plugin));
        for (String prefix : new String[]{"", "stripped_bamboo_"}) {
            shapes.registerFullOutline(NS + prefix + "eight_immortals_table", s -> new double[][]{{0,12,0,16,16,16}});
        }
        shapes.register(NS + "long_bench", BenchBehavior::shape, true);
        shapes.register(NS + "stripped_bamboo_bench", BenchBehavior::shape, true);
    }

    private DiningFurniture(ModulePlugin plugin) { this.plugin = plugin; }

    ItemDisplay sit(Location at, ImmutableBlockState state, Direction facing, Player player) {
        return sit(at, facing, player, () -> CraftEngineBlocks.getCustomBlockState(at.getBlock()) == state);
    }

    ItemDisplay sit(Location at, Direction facing, Player player, java.util.function.BooleanSupplier valid) {
        if (closed || !plugin.isEnabled() || player.isInsideVehicle()
                || !RegionBlockAccess.owned(at) || !Bukkit.isOwnedByCurrentRegion(player)
                || !plugin.context().protection().allowed(player, net.kaleidoscope.lib.api.protection.ProtectionService.Action.SIT, at))
            return null;
        var origin = at.clone().add(.5, .5, .5);
        origin.setYaw(switch (facing) {
            case NORTH -> 180;
            case EAST -> -90;
            case WEST -> 90;
            default -> 0;
        });
        var seat = at.getWorld().spawn(origin, ItemDisplay.class, body -> {
            body.setPersistent(false);
            body.setGravity(false);
            body.setInvulnerable(true);
            body.setSilent(true);
        });
        if (!seat.isValid()) return null;
        seats.add(seat);
        if (!closed && plugin.isEnabled() && valid.getAsBoolean()
                && seat.addPassenger(player)) return seat;
        release(seat);
        return null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void breakTable(org.bukkit.event.block.BlockBreakEvent event) {
        var block = event.getBlock();
        var state = CraftEngineBlocks.getCustomBlockState(block);
        if (state == null) return;
        var table = state.behavior().getFirst(SquareDiningTable.class);
        if (table != null && !table.mayBreak(event.getPlayer(), block, state)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void dismount(EntityDismountEvent event) {
        if (event.getDismounted() instanceof ItemDisplay seat && seats.contains(seat))
            ModuleTasks.entity(seat).run(plugin, task -> {
                if (seat.getPassengers().isEmpty()) release(seat);
            }, () -> seats.remove(seat));
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void removed(EntityRemoveEvent event) {
        if (event.getEntity() instanceof ItemDisplay seat) seats.remove(seat);
    }
    void release(ItemDisplay seat) {
        if (seat == null || !seats.remove(seat)) return;
        if (Bukkit.isOwnedByCurrentRegion(seat)) seat.remove();
        else {
            var engine = ModulePlugin.find("CraftEngine");
            if (engine != null && engine.isEnabled()) ModuleTasks.entity(seat).run(engine, task -> seat.remove(), null);
        }
    }
    @Override public void close() {
        closed = true;
        for (var seat : seats) release(seat);
    }
}
