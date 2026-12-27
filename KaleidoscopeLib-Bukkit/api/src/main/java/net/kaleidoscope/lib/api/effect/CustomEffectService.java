package net.kaleidoscope.lib.api.effect;

import java.util.Map;
import java.util.Set;
import org.bukkit.entity.LivingEntity;

/** Registered through Bukkit's ServicesManager by KaleidoscopeLib. */
public interface CustomEffectService {
    interface Provider {
        boolean apply(LivingEntity target, String id, int ticks, int amplifier);
        boolean has(LivingEntity target, String id);
        default boolean clear(LivingEntity target, String id) { return false; }
        default Map<String, Integer> durations(LivingEntity target) { return Map.of(); }
        default void boostNew(LivingEntity target, Map<String, Integer> before) {}
    }

    default boolean clear(LivingEntity target, String id) { return false; }
    Set<String> ids();
    boolean registered(String id);

    /** True when a provider accepts the application, including queued applications on Folia. */
    boolean apply(LivingEntity target, String id, int ticks, int amplifier);

    boolean has(LivingEntity target, String id);

    /** Snapshot remaining ticks on the entity's owning region, before a hot meal. */
    default Map<String, Integer> durations(LivingEntity target) { return Map.of(); }

    /** Apply the hot-food bonus once per active provider after consumption completes. */
    default void boostNew(LivingEntity target, Map<String, Integer> before) {}
}
