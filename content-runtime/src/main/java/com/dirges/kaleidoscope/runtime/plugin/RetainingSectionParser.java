package com.dirges.kaleidoscope.runtime.plugin;

import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.pack.CachedConfigSection;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.yaml.DoubleSensitiveSchema;
import net.momirealms.craftengine.core.plugin.config.yaml.StringKeyConstructor;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.snakeyaml.engine.v2.api.Load;
import net.momirealms.craftengine.libraries.snakeyaml.engine.v2.api.LoadSettings;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

/** CE omits malformed files before section parsing; route failures from prior sources to our snapshot guards. */
public abstract class RetainingSectionParser extends IdSectionConfigParser {
    private Set<Path> acceptedSources = Set.of();
    private final Set<Path> currentSources = new HashSet<>();
    private Map<Key, Path> acceptedIds = Map.of();
    private volatile boolean loadFailed;
    protected boolean loadFailed(){ return loadFailed; }
    protected void validateSnapshot() {}

    @Override public void setErrorHandler(Consumer<ResourceException> handler) {
        super.setErrorHandler(error -> { loadFailed = true; handler.accept(error); });
    }

    @Override public void clearConfigs() { super.clearConfigs(); currentSources.clear(); }
    @Override public void addConfig(CachedConfigSection section) { super.addConfig(section); currentSources.add(section.path().toAbsolutePath().normalize()); }

    @Override public void loadAll() {
        loadFailed = false;
        Set<Path> current = Set.copyOf(currentSources);
        if (!acceptedSources.isEmpty()) for (ResourceException error : missingSourceErrors(acceptedSources, current, CraftEngine.instance().packManager().loadedPacks())) errorHandler.accept(error);
        super.loadAll();
        if (!loadFailed) validateSnapshot();
        if (loadFailed) {
            clearIdToPath();
            if (!acceptedIds.isEmpty()) idToPath.putAll(acceptedIds);
        } else {
            acceptedSources = Set.copyOf(current);
            acceptedIds = Map.copyOf(idToPath);
        }
    }

    static List<ResourceException> missingSourceErrors(Set<Path> previous, Set<Path> current, Collection<Pack> packs) {
        List<Path> enabled = new ArrayList<>();
        for (Pack pack : packs) if (pack.enabled()) for (Path folder : pack.configurationFolders()) enabled.add(folder.toAbsolutePath().normalize());
        List<ResourceException> errors = new ArrayList<>();
        for (Path source : previous) {
            if (current.contains(source) || enabled.stream().noneMatch(source::startsWith) || Files.notExists(source) || Files.isDirectory(source)) continue;
            try {
                Object data;
                if (source.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json")) {
                    try (Reader reader = Files.newBufferedReader(source)) { data = GsonHelper.parseJsonToMap(reader); }
                } else {
                    LoadSettings settings = LoadSettings.builder().setSchema(DoubleSensitiveSchema.INSTANCE).setLabel(source.toString()).build();
                    data = new Load(settings, new StringKeyConstructor(settings, source)).loadFromString(Files.readString(source));
                }
                if (data != null && !(data instanceof Map<?, ?>)) throw new IllegalArgumentException("CE configuration root must be a mapping");
            } catch (IOException | RuntimeException invalid) {
                errors.add(new UnknownResourceException(source, "", new IOException("Previously loaded CE source is unreadable or malformed; retaining the prior catalogue", invalid)));
            }
        }
        return errors;
    }
}
