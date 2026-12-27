package com.dirges.kaleidoscope.runtime.plugin;

import java.util.List;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStage;
import net.momirealms.craftengine.core.util.Key;

/** A CE section with a fixed identity and one prerequisite loading stage. */
public abstract class StagedSectionParser extends RetainingSectionParser {
    private final Key type;
    private final LoadingStage stage;
    private final List<LoadingStage> prerequisites;

    protected StagedSectionParser(String id, String label, LoadingStage dependency) {
        type = Key.of(id);
        stage = new LoadingStage(label);
        prerequisites = List.of(dependency);
    }

    @Override public final Key type() { return type; }
    @Override public final String[] sectionId() { return new String[]{type.asString()}; }
    @Override public final LoadingStage loadingStage() { return stage; }
    @Override public final List<LoadingStage> dependencies() { return prerequisites; }
}
