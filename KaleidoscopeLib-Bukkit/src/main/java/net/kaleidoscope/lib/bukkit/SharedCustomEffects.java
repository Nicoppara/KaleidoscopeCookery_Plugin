package net.kaleidoscope.lib.bukkit;

import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import net.kaleidoscope.lib.api.effect.CustomEffectService;
import org.bukkit.entity.LivingEntity;

final class SharedCustomEffects implements CustomEffectService {
    private record Registration(Provider provider, BooleanSupplier active) {}
    private volatile Map<String, Registration> registrations = Map.of();

    synchronized AutoCloseable register(Set<String> ids, Provider provider, BooleanSupplier active) {
        var keys = Set.copyOf(ids);
        var registration = new Registration(Objects.requireNonNull(provider), active);
        var next = new HashMap<>(registrations);
        for (String id : keys) {
            if (!id.matches("[a-z0-9_.-]+:[a-z0-9/._-]+") || next.putIfAbsent(id, registration) != null)
                throw new IllegalArgumentException("Invalid or duplicate custom effect: " + id);
        }
        registrations = Map.copyOf(next);
        return () -> unregister(keys, registration);
    }

    private synchronized void unregister(Set<String> keys, Registration registration) {
        var next = new HashMap<>(registrations);
        for (String id : keys) next.remove(id, registration);
        registrations = Map.copyOf(next);
    }

    @Override public Set<String> ids() {
        return registrations.entrySet().stream().filter(entry -> entry.getValue().active().getAsBoolean())
                .map(Map.Entry::getKey).collect(Collectors.toUnmodifiableSet());
    }

    @Override public boolean apply(LivingEntity target, String id, int ticks, int amplifier) {
        if (target == null || id == null || ticks <= 0 || amplifier < 0) return false;
        var registration = registrations.get(id);
        return registration != null && registration.active().getAsBoolean()
                && registration.provider().apply(target, id, ticks, amplifier);
    }

    @Override public boolean has(LivingEntity target, String id) {
        if (target == null || id == null) return false;
        var registration = registrations.get(id);
        return registration != null && registration.active().getAsBoolean()
                && registration.provider().has(target, id);
    }

    @Override public boolean clear(LivingEntity target, String id) {
        if (target == null || id == null) return false;
        var registration = registrations.get(id);
        return registration != null && registration.active().getAsBoolean()
                && registration.provider().clear(target, id);
    }

    @Override public Map<String, Integer> durations(LivingEntity target) {
        if (target == null) return Map.of();
        var snapshots = new IdentityHashMap<Provider, Map<String, Integer>>();
        var ticks = new HashMap<String, Integer>();
        registrations.forEach((id, entry) -> {
            if (!entry.active().getAsBoolean()) return;
            var snapshot = snapshots.computeIfAbsent(entry.provider(), provider -> provider.durations(target));
            Integer remaining = snapshot.get(id);
            if (remaining != null) ticks.put(id, remaining);
        });
        return Map.copyOf(ticks);
    }

    @Override public void boostNew(LivingEntity target, Map<String, Integer> before) {
        if (target == null) return;
        var snapshot = Map.copyOf(before);
        var seen = Collections.newSetFromMap(new IdentityHashMap<Provider, Boolean>());
        for (var entry : registrations.values()) {
            if (entry.active().getAsBoolean() && seen.add(entry.provider())) {
                entry.provider().boostNew(target, snapshot);
            }
        }
    }

    @Override public boolean registered(String id) {
        return id != null && registrations.containsKey(id);
    }
}
