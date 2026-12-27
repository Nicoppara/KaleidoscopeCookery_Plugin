package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.runtime.plugin.ItemSectionIndex;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.util.Key;
import java.nio.file.Path;
import java.util.*;

/** Source type drives its stateful rule; bottle output and particle choice remain CE content data. */
public final class TapSources extends ItemSectionIndex<String, TapSources.Source, Map<String, TapSources.Source>> {
    public record Source(TapActivation.Kind kind, String block, String item, boolean lavaDrip) { }
    public TapSources(AddonPlugin plugin) {
        super("kaleidoscope_tavern:tap_sources", "tavern tap sources", Map.of());
    }

    @Override protected void parseSection(Pack pack, Path path, Key id, ConfigSection data) {

        pending.put(id.asString(), new Source(TapActivation.Kind.valueOf(data.getString("kind", "").toUpperCase(Locale.ROOT)),
                data.getNonNullIdentifier("bottle_block").asString(), data.getNonNullIdentifier("bottle_item").asString(), data.getBoolean("lava_drip", false)));
    }
    @Override protected Map<String, Source> compileIndex() { return Map.copyOf(pending); }

    public Source get(String block, boolean waterlogged) {
        var sources = index();
        var source = sources.get(block);
        return source != null || !waterlogged ? source : sources.get("kaleidoscope_tavern:waterlogged");
    }
}
