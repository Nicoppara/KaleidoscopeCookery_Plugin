package com.dirges.kaleidoscope.grilling.pantry;

import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import java.util.*;

/** Registered handlers must probe without mutation and insert the complete batch atomically. */
public final class OilPressContainerApi {
    public static final String CANOLA = "kaleidoscope_grilling:canola_oil";
    public enum Probe { NOT_CONTAINER, READY, FULL, INCOMPATIBLE }
    public enum Status { SUCCESS, NO_CONTAINER, FULL, INCOMPATIBLE, REGION_UNAVAILABLE }
    public record TransferResult(Status status,BlockPos containerPos,NamespacedKey handlerId){public boolean success(){return status==Status.SUCCESS;}}
    public interface Handler { Probe probe(Location location, int buckets); boolean insert(Location location, int buckets); }
    private static final NamespacedKey VAT = new NamespacedKey("kaleidoscope_grilling", "big_vat");
    private record Binding(NamespacedKey id, Handler handler) {}
    private static volatile List<Binding> extensions = List.of();
    private static final Binding BUILTIN = new Binding(VAT, new Handler() {
            @Override public Probe probe(Location location, int buckets) {
                VatController vat = OilPressApi.controller(location, VatController.class);
                if (vat == null || !vat.owned()) return Probe.NOT_CONTAINER;
                if (vat.amount() > 0 && !vat.fluid().equals(CANOLA)) return Probe.INCOMPATIBLE;
                return vat.fill(CANOLA, buckets * 1000, true) == buckets * 1000 ? Probe.READY : Probe.FULL;
            }
            @Override public boolean insert(Location location, int buckets) {
                VatController vat = OilPressApi.controller(location, VatController.class); return vat != null && vat.insertExact(CANOLA, buckets * 1000);
            }
    });
    private static final TransferResult UNAVAILABLE = new TransferResult(Status.REGION_UNAVAILABLE, null, null);
    private static final TransferResult NONE = new TransferResult(Status.NO_CONTAINER, null, null);

    private OilPressContainerApi() {}

    public static synchronized void register(NamespacedKey key, Handler handler) {
        Objects.requireNonNull(key);
        Objects.requireNonNull(handler);
        if (VAT.equals(key) || extensions.stream().anyMatch(binding -> key.equals(binding.id)))
            throw new IllegalArgumentException("Duplicate oil container handler: " + key);
        var next = new ArrayList<>(extensions);
        next.add(new Binding(key, handler));
        extensions = List.copyOf(next);
    }

    public static synchronized void unregister(NamespacedKey key) {
        extensions = extensions.stream().filter(binding -> !binding.id.equals(key)).toList();
    }

    public static Status insertNearby(Location press, int buckets) { return scan(press, buckets, true).status(); }
    public static Status probeNearby(Location press, int buckets) { return inspectNearby(press, buckets).status(); }
    public static TransferResult inspectNearby(Location press, int buckets) { return scan(press, buckets, false); }

    private static TransferResult scan(Location press, int buckets, boolean insert) {
        var world = press.getWorld();
        if (world == null || buckets < 1 || buckets > 8 || !Bukkit.isOwnedByCurrentRegion(press)) return UNAVAILABLE;
        int x = press.getBlockX(), y = press.getBlockY(), z = press.getBlockZ();
        int west = x - 4, north = z - 4;
        // Each of the nine rows has a nine-bit mask of readable columns.
        int[] rows = new int[9];
        for (int cx = west >> 4; cx <= (x + 4) >> 4; cx++) {
            int columns = columns(west, cx);
            for (int cz = north >> 4; cz <= (z + 4) >> 4; cz++) {
                if (!world.isChunkLoaded(cx, cz)) continue;
                if (!Bukkit.isOwnedByCurrentRegion(world, cx, cz)) return UNAVAILABLE;
                int first = Math.max(0, (cz << 4) - north);
                int limit = Math.min(9, (cz << 4) + 16 - north);
                for (int row = first; row < limit; row++) rows[row] |= columns;
            }
        }
        var area = new Search(world, west, north, Math.max(y - 2, world.getMinHeight()),
                Math.min(y + 2, world.getMaxHeight() - 1), rows, buckets, insert);
        var others = extensions;
        var primary = area.visit(DEFAULT_HANDLERS);
        if (primary.success() || others.isEmpty()) return primary;
        var secondary = area.visit(others);
        return secondary.success() || primary.status == Status.NO_CONTAINER ? secondary : primary;
    }

    static int columns(int west, int chunk) {
        int start = Math.max(0, (chunk << 4) - west);
        int end = Math.min(9, (chunk << 4) + 16 - west);
        return end <= start ? 0 : (1 << end) - (1 << start);
    }

    private static final List<Binding> DEFAULT_HANDLERS = List.of(BUILTIN);

    private record Search(org.bukkit.World world, int west, int north, int bottom, int top,
                          int[] rows, int buckets, boolean insert) {
        TransferResult visit(List<Binding> bindings) {
            TransferResult failure = NONE;
            // Match betweenClosed order, x fastest. Never reuse a Location exposed to an extension.
            for (int row = 0; row < rows.length; row++) {
                if (rows[row] == 0) continue;
                int z = north + row;
                for (int y = bottom; y <= top; y++) {
                    for (int bits = rows[row]; bits != 0; bits &= bits - 1) {
                        int x = west + Integer.numberOfTrailingZeros(bits);
                        for (int i = 0; i < bindings.size(); i++) {
                            Binding binding = bindings.get(i);
                            Probe probe = binding.handler.probe(new Location(world, x, y, z), buckets);
                            if (probe == Probe.NOT_CONTAINER) continue;
                            if (probe == Probe.READY && (!insert || binding.handler.insert(new Location(world, x, y, z), buckets)))
                                return new TransferResult(Status.SUCCESS, new BlockPos(x, y, z), binding.id);
                            if (probe == Probe.INCOMPATIBLE && failure != NONE) continue;
                            Status status = probe == Probe.INCOMPATIBLE ? Status.INCOMPATIBLE : Status.FULL;
                            failure = new TransferResult(status, new BlockPos(x, y, z), binding.id);
                        }
                    }
                }
            }
            return failure;
        }
    }
}
