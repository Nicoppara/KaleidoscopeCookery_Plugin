package com.dirges.kaleidoscope.cookery.kitchen;

import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registers custom blocks that heat Kaleidoscope cookware even when they do not expose the built-in
 * {@code lit} boolean property. A rule either declares the whole block hot or names one boolean state
 * property and the value that makes it hot.
 *
 * <p>Rules are replaced per block id. Unregistered blocks keep the built-in detection (vanilla heat
 * sources and custom blocks whose {@code lit} property is true). Register during another plugin's enable
 * phase; reads happen on the server thread.
 */
@SuppressWarnings("unused")
public final class HeatSourceRegistry {

    /** One registered block: no property means always hot, otherwise the property/value pair to test. */
    public record Rule(@Nullable String property, boolean expected) {
        public Rule {
            if (property != null) {
                property = property.trim();
                if (property.isEmpty()) {
                    property = null;
                }
            }
        }
    }

    private static final HeatSourceRegistry INSTANCE = new HeatSourceRegistry();

    private final ConcurrentHashMap<Key, Rule> rules = new ConcurrentHashMap<>();

    private HeatSourceRegistry() {
    }

    public static HeatSourceRegistry instance() {
        return INSTANCE;
    }

    /**
     * Declares the block hot in every state.
     *
     * @param blockId the CraftEngine block id
     */
    public void register(Key blockId) {
        rules.put(Objects.requireNonNull(blockId, "blockId"), new Rule(null, true));
    }

    /**
     * Declares the block hot when one of its boolean state properties has the expected value.
     *
     * @param blockId the CraftEngine block id
     * @param property the CraftEngine block-state property name
     * @param expected the boolean value that makes the block hot
     */
    public void register(Key blockId, String property, boolean expected) {
        rules.put(Objects.requireNonNull(blockId, "blockId"), new Rule(property, expected));
    }

    /**
     * Drops the rule for a block id, returning it to the built-in detection.
     *
     * @param blockId the CraftEngine block id
     */
    public void unregister(Key blockId) {
        if (blockId != null) {
            rules.remove(blockId);
        }
    }

    /** Drops every rule, for example when the registering plugin disables. */
    public void clear() {
        rules.clear();
    }

    /**
     * @param blockId the CraftEngine block id
     * @return the registered rule, or null when the block uses the built-in detection
     */
    @ApiStatus.Internal
    public @Nullable Rule rule(Key blockId) {
        return blockId == null ? null : rules.get(blockId);
    }
}
