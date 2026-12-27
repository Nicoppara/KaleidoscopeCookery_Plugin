package com.dirges.kaleidoscope.worldliquor.consumption;

import com.dirges.kaleidoscope.runtime.scheduler.SafeScheduler;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.util.BoundingBox;
import com.dirges.kaleidoscope.runtime.util.Attributes;
import org.bukkit.World;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.entity.Player;

/** Per-viewer collision for clients which don't predict the native water-walk hook. */
final class WaterSurface implements AutoCloseable {
    private static final NamespacedKey SUPPORT = new NamespacedKey("kaleidoscope_world_liquor", "water_support");
    private static final org.bukkit.attribute.Attribute GRAVITY = Attributes.get("gravity");
    private static final org.bukkit.attribute.Attribute REACH = Attributes.get("block_interaction_range");

    private record Cell(int x, int y, int z) {
        boolean under(BoundingBox feet) {
            return feet.getMaxX() > x && feet.getMinX() < x+1
                    && feet.getMaxZ() > z && feet.getMinZ() < z+1;
        }
        boolean supports(BoundingBox feet) {
            return under(feet) && Math.abs(feet.getMinY() - (y+1)) < .025;
        }
    }
    private static final class View {
        final World world;
        final Set<Cell> sent = new HashSet<>();
        final Set<Cell> candidates = new HashSet<>();
        boolean suspended;
        int x, y, z;
        long refresh;
        View(World world) { this.world = world; }
    }

    private final ConcurrentHashMap<Player, View> views = new ConcurrentHashMap<>();
    private final Waterlogged surface = (Waterlogged) Material.BARRIER.createBlockData();

    WaterSurface() { surface.setWaterlogged(true); }

    void update(Player player) {
        if (!player.isOnline() || player.isDead() || player.isSneaking() || player.isFlying()
                || player.isGliding() || player.isInsideVehicle() || player.isSwimming()
                || player.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
            clear(player);
            return;
        }
        var at = player.getLocation();
        World world = player.getWorld();
        int x = at.getBlockX(), z = at.getBlockZ();
        int y = (int)Math.floor(at.getY() + 1e-5) - 1;
        var view = views.get(player);
        if (view != null && view.world != world) {
            suspend(player, view, false);
            views.remove(player, view);
            view = null;
        }
        // Never put collision through a player's body. Help a surfaced swimmer clear the lip.
        // Only lift a player who is still below the surface and falling.
        // Once the feet reach the surface, leave vanilla buoyancy in control.
        if (player.isInWater() && at.getY() < y + 1.35 && openWater(world, x, y + 1, z)) {
            var velocity = player.getVelocity();
            if (velocity.getY() < 0) player.setVelocity(velocity.setY(.22));
        }
        long now = world.getGameTime();
        if (view == null) {
            view = new View(world);
            views.put(player, view);
        }
        boolean refresh = now >= view.refresh;
        if (refresh || view.x != x || view.y != y || view.z != z) {
            view.x = x;
            view.y = y;
            view.z = z;
            if (refresh) view.refresh = now + 20;
            scan(view.candidates, world, x, y, z);
        }
        if (view.candidates.isEmpty() && view.sent.isEmpty() && !view.suspended) return;

        // The client must target the real block for both mining and placement. Never replay
        // clicks server-side: reach, break progress, tools and claim checks stay vanilla.
        var eye = player.getEyeLocation();
        var origin = eye.toVector();
        var direction = eye.getDirection();
        var reach = player.getAttribute(REACH);
        double range = reach == null ? 4.5 : reach.getValue();
        var feet = player.getBoundingBox();
        boolean aimingUnderfoot = false, supported = false;
        var next = new HashSet<Cell>();
        for (var cell : view.candidates) {
            boolean below = cell.supports(feet);
            boolean aimed = direction.getY() < 0 && new BoundingBox(cell.x, cell.y, cell.z,
                    cell.x + 1, cell.y + 1, cell.z + 1).rayTrace(origin, direction, range) != null;
            // Keep the landing pad while airborne; suppress gravity only once at the surface.
            if (aimed) {
                if (cell.under(feet)) aimingUnderfoot = true;
                continue;
            }
            if (below) {
                if (!owned(world, cell.x, cell.z) || !openWater(world, cell.x, cell.y, cell.z)) {
                    view.refresh = 0;
                    continue;
                }
                if (aimed) {
                    aimingUnderfoot = true;
                    continue;
                }
                supported = true;
            }
            next.add(cell);
        }
        // Send the gravity attribute one tick before removing the last support. This avoids
        // dropping into water while looking straight down in the middle of a block.
        boolean needSupport = aimingUnderfoot && !supported;
        if (needSupport && !view.suspended) {
            for (var old : view.sent) if (old.supports(feet)) next.add(old);
        }
        if (needSupport) suspend(player, view, true);
        for (var old : view.sent) if (!next.contains(old)) restore(player, world, old);
        for (var cell : next) {
            if (refresh || !view.sent.contains(cell)) {
                player.sendBlockChange(new org.bukkit.Location(world, cell.x, cell.y, cell.z), surface);
            }
        }
        if (!needSupport) suspend(player, view, false);
        view.sent.clear();
        view.sent.addAll(next);
    }

    private static void suspend(Player player, View view, boolean enabled) {
        if (view.suspended == enabled) return;
        var gravity = player.getAttribute(GRAVITY);
        if (gravity == null) return;
        var previous = gravity.getModifier(SUPPORT);
        if (previous != null) gravity.removeModifier(previous);
        view.suspended = enabled;
        if (enabled) {
            gravity.addTransientModifier(new AttributeModifier(SUPPORT, -1, AttributeModifier.Operation.MULTIPLY_SCALAR_1));
            var velocity = player.getVelocity();
            if (velocity.getY() <= 0) player.setVelocity(velocity.setY(0));
        }
    }

    private static void scan(Set<Cell> next, World world, int x, int y, int z) {
        next.clear();
        // Include the next landing surface during jumps and falls.
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!owned(world, x + dx, z + dz)) continue;
                for (int dy = 0; dy <= 2; dy++) {
                    if (!openWater(world, x + dx, y - dy, z + dz)) continue;
                    next.add(new Cell(x + dx, y - dy, z + dz));
                    break;
                }
            }
        }
    }

    private static boolean owned(World world, int x, int z) {
        return Bukkit.isOwnedByCurrentRegion(world, x >> 4, z >> 4) && world.isChunkLoaded(x >> 4, z >> 4);
    }

    private static boolean openWater(World world, int x, int y, int z) {
        return y >= world.getMinHeight() && y + 1 < world.getMaxHeight()
                && world.getBlockAt(x, y, z).getType() == Material.WATER && world.getBlockAt(x, y + 1, z).getType().isAir();
    }

    private static void restore(Player player, World world, Cell cell) {
        if (!owned(world, cell.x, cell.z)) return;
        var block = world.getBlockAt(cell.x, cell.y, cell.z);
        player.sendBlockChange(block.getLocation(), block.getBlockData());
    }

    void clear(Player player) {
        var view = views.remove(player);
        if (view != null) suspend(player, view, false);
        if (view != null && player.isOnline() && view.world == player.getWorld()) {
            for (var cell : view.sent) restore(player, view.world, cell);
        }
    }

    @Override public void close() {
        var owner = Bukkit.getPluginManager().getPlugin("CraftEngine");
        for (var player : views.keySet()) {
            if (Bukkit.isOwnedByCurrentRegion(player)) clear(player);
            else if (Bukkit.isStopping()) clear(player);
            else if (owner != null && owner.isEnabled() && !Bukkit.isStopping()) {
                SafeScheduler.runEntity(owner, player, () -> clear(player));
            } else views.remove(player);
        }
    }
}
