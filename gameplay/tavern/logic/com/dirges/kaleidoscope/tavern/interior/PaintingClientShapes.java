package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.block.BukkitBlockManager;
import net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.util.Direction;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Locale;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Publishes exact painting geometry only for separately audited, exclusive projection groups. */
public final class PaintingClientShapes implements Listener, AutoCloseable {
    private static final String STATUS = "dirges_kaleidoscope:painting_shapes/v1";
    private static final EnumSet<Direction> HORIZONTAL = EnumSet.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);

    // Wire bits are fixed, not enum ordinals. A group includes all four rotations of each of the 22 definitions.
    private enum Group {
        FLOOR_WET("floor", true, 1), FLOOR_DRY("floor", false, 2),
        CEILING_WET("ceiling", true, 4), CEILING_DRY("ceiling", false, 8),
        WALL_WET("wall", true, 16), WALL_DRY("wall", false, 32);

        final String mount;
        final boolean wet;
        final int bit;
        Group(String mount, boolean wet, int bit) { this.mount = mount; this.wet = wet; this.bit = bit; }

        boolean wall() { return mount.equals("wall"); }
        String carrier(Direction direction, boolean powered) {
            return "minecraft:iron_trapdoor[facing=" + direction.name().toLowerCase(Locale.ROOT)
                    + ",half=" + (mount.equals("floor") ? "bottom" : "top") + ",open=" + wall()
                    + ",powered=" + powered + ",waterlogged=" + wet + "]";
        }

        static Group of(String mount, Boolean wet) {
            if (mount == null || wet == null) return null;
            return switch (mount) {
                case "floor" -> wet ? FLOOR_WET : FLOOR_DRY;
                case "ceiling" -> wet ? CEILING_WET : CEILING_DRY;
                case "wall" -> wet ? WALL_WET : WALL_DRY;
                default -> null;
            };
        }
    }

    private record Carrier(Group group, Direction direction) {}
    private final net.kaleidoscope.lib.api.runtime.ModulePlugin plugin;
    private final Map<UUID, net.kaleidoscope.lib.api.client.ClientViewService.Connection> enabled = new HashMap<>();
    private int reserved;
    private boolean closed;

    public PaintingClientShapes(net.kaleidoscope.lib.api.runtime.ModulePlugin plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.MONITOR)
    public void reload(CraftEngineReloadEvent event) {
        var manager = event.plugin().blockManager();
        var network = event.plugin().networkManager();
        int safe;
        try { safe = exclusiveGroups(manager, network); }
        catch (RuntimeException failure) {
            safe = 0;
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Cannot check CraftEngine's outgoing painting carriers", failure);
        }
        synchronized (this) {
            if (closed) return;
            reserved = safe;
        }

        for (var player : plugin.getServer().getOnlinePlayers()) {
            net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin, task -> publish(player), null);
        }
    }

    static int exclusiveGroups(BukkitBlockManager blocks, BukkitNetworkManager network) {
        int vanillaCount = blocks.vanillaBlockStateCount();
        var carriers = new HashMap<Integer, Carrier>();
        int invalid = 0;
        for (var group : Group.values()) {
            for (var direction : group.wall() ? HORIZONTAL : EnumSet.of(Direction.EAST)) {
                int carrier = blocks.createVanillaBlockState(group.carrier(direction, true)).registryId();
                int ordinary = blocks.createVanillaBlockState(group.carrier(direction, false)).registryId();
                if (carrier < 0 || carrier >= vanillaCount || ordinary < 0 || ordinary >= vanillaCount
                        || ordinary == carrier || network.remapBlockState(carrier, false) != ordinary) invalid |= group.bit;
                var prior = carriers.putIfAbsent(carrier, new Carrier(group, group.wall() ? direction : null));
                if (prior != null) invalid |= prior.group().bit | group.bit;
            }
        }
        for (int id = 0; id < vanillaCount; id++) {
            var used = carriers.get(network.remapBlockState(id, false));
            if (used != null) invalid |= used.group().bit;
        }

        int paintings = 0;
        for (var definition : blocks.loadedBlocks().values()) {
            boolean painting = definition.id().asString().startsWith("kaleidoscope_tavern:")
                    && definition.defaultState().behavior().getFirst(PaintingPlacement.class) != null;
            var rotations = painting ? new EnumMap<Group, EnumSet<Direction>>(Group.class) : null;
            for (var state : definition.variantProvider().states()) {
                var projected = carriers.get(network.remapBlockState(state.customBlockState().registryId(), false));
                if (!painting) {
                    if (projected != null) invalid |= projected.group().bit;
                    continue;
                }
                var group = Group.of(value(state, "face"), value(state, "waterlogged"));
                Direction facing = value(state, "facing");
                if (group == null || facing == null || !HORIZONTAL.contains(facing)) return 0;
                if (projected == null || projected.group() != group || (group.wall() && projected.direction() != facing)) {
                    invalid |= group.bit;
                    if (projected != null) invalid |= projected.group().bit;
                }
                if (!rotations.computeIfAbsent(group, unused -> EnumSet.noneOf(Direction.class)).add(facing)
                        || state.settings().hardness() != 0.8F || state.settings().requireCorrectTool()
                        || !state.settings().tags().isEmpty()) invalid |= group.bit;
            }
            if (painting) {
                paintings++;
                for (var group : Group.values()) if (!HORIZONTAL.equals(rotations.get(group))) invalid |= group.bit;
            }
        }
        if (paintings != 22) return 0;
        int safe = 0;
        for (var group : Group.values()) if ((invalid & group.bit) == 0) safe |= group.bit;
        return safe;
    }

    private static <T extends Comparable<T>> T value(ImmutableBlockState state, String name) {
        var property = state.<T>getProperty(name);
        return property == null ? null : state.get(property);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void join(PlayerJoinEvent event) { publish(event.getPlayer()); }

    @EventHandler(priority = EventPriority.MONITOR)
    public synchronized void quit(PlayerQuitEvent event) { var connection=enabled.remove(event.getPlayer().getUniqueId());if(connection!=null)connection.close(); }

    private synchronized void publish(Player player) {
        if(closed||!player.isOnline())return;
        var id=player.getUniqueId();var old=enabled.remove(id);if(old!=null)old.close();
        if(reserved==0)return;
        var view=plugin.context().clientViews().open(player,"painting-shapes",connection->send(connection,0));
        enabled.put(id,view);int mask=reserved;view.execute(()->send(view,mask));
    }

    private static void send(net.kaleidoscope.lib.api.client.ClientViewService.Connection connection, int mask) {
        connection.send(new net.kaleidoscope.lib.api.client.ClientPayload(STATUS, new byte[]{(byte) mask}));
    }

    @Override public synchronized void close() {
        closed = true;
        try { enabled.values().forEach(net.kaleidoscope.lib.api.client.ClientViewService.Connection::close); }
        finally { enabled.clear(); }
    }
}
