package com.dirges.kaleidoscope.grilling.pantry;

import com.dirges.kaleidoscope.runtime.plugin.ItemSectionIndex;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.util.Key;
import java.nio.file.Path;
import java.util.*;

public final class VatFluids extends ItemSectionIndex<String, VatFluids.Container, VatFluids.Index> {
    public record Container(String filled, String empty, String fluid, int amount, OilPotState.Type oil, String surface, boolean glowing, boolean lavaSound) { }
    record Index(Map<String, Container> filled, Map<String, Container> fluids, List<Container> ordered) {}
    private final AddonPlugin plugin;
    public VatFluids(AddonPlugin plugin) {
        super("kaleidoscope_grilling:vat_fluids", "grilling vat fluid containers", new Index(Map.of(), Map.of(), List.of()));
        this.plugin = plugin;
    }

    @Override protected void parseSection(Pack pack, Path path, Key id, ConfigSection data) {

        int amount = data.getInt("amount", 1000);
        if (amount < 1 || amount > PantryFluidTank.CAPACITY) throw new IllegalArgumentException("Invalid vat container volume");
        pending.put(id.asString(), new Container(id.asString(), data.getNonNullIdentifier("empty").asString(), data.getNonNullIdentifier("fluid").asString(), amount,
                OilPotState.Type.of(data.getString("oil_type", "")), data.getNonNullIdentifier("surface").asString(), data.getBoolean("glowing", false), data.getBoolean("lava_sound", false)));
    }
    @Override protected Index compileIndex() {
        var fluids = new HashMap<String, Container>();
        var items = new LinkedHashSet<String>();
        for (var value : pending.values()) {
            fluids.putIfAbsent(value.fluid, value);
            items.add(value.filled);
            items.add(value.empty);
            items.add(value.surface);
        }
        for (String id : items) {
            if (com.dirges.kaleidoscope.runtime.util.Items.create(id, 1) != null) continue;
            plugin.getLogger().warning("Unknown vat item " + id + ". Retaining previous definitions.");
            return null;
        }
        return new Index(Map.copyOf(pending), Map.copyOf(fluids), List.copyOf(pending.values()));
    }

    public Container filled(String id) { return id == null ? null : index().filled.get(id); }
    public Container empty(String id, String fluid, int amount) {
        for (var value : index().ordered)
            if (value.amount <= amount && value.empty.equals(id) && value.fluid.equals(fluid)) return value;
        return null;
    }
    public Container fluid(String fluid) { return fluid == null ? null : index().fluids.get(fluid); }
}
