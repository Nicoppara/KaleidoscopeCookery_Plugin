package com.dirges.kaleidoscope.grilling.oil;

import com.dirges.kaleidoscope.grilling.pantry.OilPotState;
import com.dirges.kaleidoscope.runtime.plugin.ItemSectionIndex;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.util.Key;
import java.nio.file.Path;
import java.util.*;

public final class OilProfiles extends ItemSectionIndex<OilPotState.Type, OilProfiles.Profile, OilProfiles.Index> {
    public record Profile(OilPotState.Type type, String bucket, int bucketPoints, int heatTicks, String heldModel) { }
    record Index(Map<OilPotState.Type, Profile> types, Map<String, Profile> buckets) {}
    private final AddonPlugin plugin;
    public OilProfiles(AddonPlugin plugin) {
        super("kaleidoscope_grilling:oils", "grilling oil profiles", new Index(Map.of(), Map.of()));
        this.plugin = plugin;
    }

    @Override protected void parseSection(Pack pack, Path path, Key id, ConfigSection data) {

        OilPotState.Type type = OilPotState.Type.of(data.getString("oil_type", ""));
        int points = data.getInt("bucket_points", 8), heat = data.getInt("heat_ticks", 1200);
        if (type == OilPotState.Type.FAT || points < 1 || points > 64 || heat < 1 || heat > 1_728_000 || pending.containsKey(type)) throw new IllegalArgumentException("Invalid or duplicate liquid oil profile");
        pending.put(type, new Profile(type, data.getNonNullIdentifier("bucket").asString(), points, heat,
                data.getNonNullIdentifier("held_model").asString()));
    }
    @Override protected Index compileIndex() {
        var buckets = new HashMap<String, Profile>();
        for (var value : pending.values()) buckets.put(value.bucket(), value);
        if (pending.size() != 3 || buckets.size() != pending.size()) {
            plugin.getLogger().warning("Expected three oils with distinct buckets. Retaining previous profiles.");
            return null;
        }
        return new Index(Map.copyOf(pending), Map.copyOf(buckets));
    }

    public Profile bucket(String item) { return item == null ? null : index().buckets.get(item); }
    public Profile get(OilPotState.Type type) { return index().types.get(type); }
    public int heatTicks(OilPotState.Type type) {
        if (type == OilPotState.Type.FAT) return 1200;
        var profile = get(type);
        if (profile == null) throw new IllegalStateException("Oil profile not loaded: " + type);
        return profile.heatTicks;
    }
}
