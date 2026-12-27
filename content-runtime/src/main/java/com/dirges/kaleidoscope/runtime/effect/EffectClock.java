package com.dirges.kaleidoscope.runtime.effect;

import java.util.*;
import java.util.regex.Pattern;

/** Remaining game ticks, including weaker effects hidden under a stronger dose. */
public final class EffectClock {
    // Heat can double merged cocktails beyond 31 days; match native signed-int duration storage.
    public static final int MAX_TICKS = Integer.MAX_VALUE;
    private static final Pattern EFFECT_ID = Pattern.compile("[a-z0-9_]+:[a-z0-9_/]+");
    private static final int MAX_LAYERS = 128;
    private int layerCount;
    private final Map<String, List<Layer>> layers = new TreeMap<>();

    private Map<String,Integer> activeSnapshot;

    private static final class Layer {
        final int amplifier;
        int ticks;
        Layer(int amplifier, int ticks) { this.amplifier = amplifier; this.ticks = ticks; }
    }

    public void add(String id, int ticks, int amplifier) {
        validate(id, ticks, amplifier);
        addValidated(id, ticks, amplifier);
    }

    // LivingEffects validates before restoring or deferring an update.
    void addValidated(String id, int ticks, int amplifier) {
        List<Layer> entries = layers.get(id);
        if (entries != null) {
            for (int i = 0; i < entries.size(); i++) {
                Layer entry = entries.get(i);
                if (entry.amplifier == amplifier) {
                    entry.ticks = Math.max(entry.ticks, ticks);
                    return;
                }
            }
        }
        if (layerCount >= MAX_LAYERS) throw new IllegalArgumentException("Too many effect layers");
        if (entries == null) {
            entries = new ArrayList<>(1);
            layers.put(id, entries);
        }
        entries.add(new Layer(amplifier, ticks));
        layerCount++;
        activeSnapshot = null;
    }

    public static void validate(String id,int ticks,int amplifier){
        if (!EFFECT_ID.matcher(id).matches() || ticks < 1 || ticks > MAX_TICKS || amplifier < 0 || amplifier > 255) {
            throw new IllegalArgumentException("Invalid custom effect: " + id);
        }
    }

    public Set<String> tick() {
        Set<String> expired = null;
        for (Iterator<Map.Entry<String, List<Layer>>> iterator = layers.entrySet().iterator(); iterator.hasNext();) {
            Map.Entry<String, List<Layer>> entry = iterator.next();
            var entries = entry.getValue();
            for (int i = entries.size() - 1; i >= 0; i--) {
                if (--entries.get(i).ticks <= 0) {
                    entries.remove(i);
                    layerCount--;
                    activeSnapshot = null;
                }
            }
            if (entry.getValue().isEmpty()) { if(expired==null)expired=new HashSet<>(); expired.add(entry.getKey()); iterator.remove(); }
        }
        return expired==null?Set.of():expired;
    }

    private static Layer strongest(List<Layer> entries) {
        Layer top = entries.get(0);
        for (int i = 1; i < entries.size(); i++) {
            Layer layer = entries.get(i);
            if (layer.amplifier > top.amplifier) top = layer;
        }
        return top;
    }

    public Map<String, Integer> active() {
        if(activeSnapshot!=null)return activeSnapshot;
        Map<String, Integer> result = new HashMap<>();
        layers.forEach((id, entries) -> result.put(id, strongest(entries).amplifier));
        return activeSnapshot=Map.copyOf(result);
    }
    public Map<String, Integer> durations() {
        Map<String, Integer> result = new HashMap<>();
        layers.forEach((id, entries) -> result.put(id, strongest(entries).ticks));
        return Map.copyOf(result);
    }
    public int remaining(String id) {
        var entries = layers.get(id);
        return entries == null ? 0 : strongest(entries).ticks;
    }
    public boolean boostNew(Map<String, Integer> before) {
        boolean changed = false;
        for (var entry : layers.entrySet()) {
            if (entry.getKey().equals("kaleidoscope_grilling:invincible")) continue;
            Layer active = strongest(entry.getValue());
            int duration = HotFoodRules.duration(before.getOrDefault(entry.getKey(), 0), active.ticks);
            if (duration == active.ticks) continue;
            active.ticks = duration;
            // Source removes/re-adds the visible effect, dropping hidden weaker instances.
            layerCount -= entry.getValue().size() - 1;
            entry.getValue().clear(); entry.getValue().add(active); changed = true;
        }
        return changed;
    }

    // Equal-level doses merge using the longest remaining duration, including hidden layers.
    void forceLevel(String id, int amplifier) {
        var entries = layers.get(id);
        if (entries == null) return;
        int ticks = 0;
        for (var entry : entries) ticks = Math.max(ticks, entry.ticks);
        remove(id);
        add(id, ticks, amplifier);
    }

    public void remove(String id) {
        List<Layer> removed = layers.remove(id);
        if (removed != null) {
            layerCount -= removed.size();
            activeSnapshot = null;
        }
    }

    public void clear() {
        layers.clear();
        layerCount = 0;
        activeSnapshot = null;
    }

    public void spend(String id, int ticks) {
        List<Layer> entries = layers.get(id);
        if (entries == null) return;
        Layer active = strongest(entries);
        if ((active.ticks -= ticks) <= 0) {
            entries.remove(active);
            layerCount--;
            activeSnapshot = null;
            if (entries.isEmpty()) layers.remove(id);
        }
    }

    public boolean isEmpty() { return layers.isEmpty(); }

    public String encode() {
        StringBuilder result = new StringBuilder(layerCount * 32);
        layers.forEach((id, entries) -> {
            for (int i = 0; i < entries.size(); i++) {
                Layer layer = entries.get(i);
                if (!result.isEmpty()) result.append(';');
                result.append(id).append(',').append(layer.amplifier).append(',').append(layer.ticks);
            }
        });
        return result.toString();
    }

    public static EffectClock decode(String text) {
        EffectClock clock = new EffectClock();
        if (text.isEmpty()) return clock;
        String[] rows = text.split(";", -1);
        if (rows.length > MAX_LAYERS) throw new IllegalArgumentException("Too many saved effects");
        for (String row : rows) {
            String[] values = row.split(",", -1);
            if (values.length != 3) throw new IllegalArgumentException("Invalid saved effect");
            clock.add(values[0], Integer.parseInt(values[2]), Integer.parseInt(values[1]));
        }
        return clock;
    }
}
