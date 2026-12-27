package com.dirges.kaleidoscope.runtime.effect;

import com.dirges.kaleidoscope.runtime.plugin.RetainingSectionParser;

import com.dirges.kaleidoscope.runtime.plugin.EffectModule;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.entity.Player;
import org.bukkit.entity.LivingEntity;
import org.bukkit.NamespacedKey;
import org.bukkit.potion.PotionEffectType;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

public final class EffectProfiles extends RetainingSectionParser {
    public record Effect(String id, int ticks, int amplifier, double probability) { }
    /** Recognize a shipped seconds profile that an older addon erroneously marked as ticks. */
    @FunctionalInterface public interface LegacySecondProfile {
        boolean matches(Path path, Key item, ConfigSection profile);
    }
    private final EffectModule plugin;
    private final LegacySecondProfile legacySeconds;
    private final LoadingStage stage;
    private final Map<String, Map<Integer, List<Effect>>> pending = new LinkedHashMap<>();
    private volatile Map<String, Map<Integer, List<Effect>>> profiles = Map.of();
    private boolean failed;

    public EffectProfiles(EffectModule plugin) { this(plugin, (path, item, profile) -> false); }

    public EffectProfiles(EffectModule plugin, LegacySecondProfile legacySeconds) {
        this.plugin = plugin; this.legacySeconds = Objects.requireNonNull(legacySeconds);
        stage = new LoadingStage(plugin.namespace() + " food effects");
    }

    @Override public Key type() { return Key.of(plugin.namespace() + ":effects"); }
    @Override public String[] sectionId() { return new String[]{plugin.namespace() + ":effects"}; }
    @Override public LoadingStage loadingStage() { return stage; }
    @Override public List<LoadingStage> dependencies() { return List.of(LoadingStages.ITEM); }
    @Override public int count() { return pending.size(); }
    @Override public void preProcess() { pending.clear(); clearIdToPath(); failed = false; }
    @Override public void setErrorHandler(Consumer<ResourceException> handler) {
        super.setErrorHandler(error -> { failed = true; handler.accept(error); });
    }

    @Override
    protected void parseSection(Pack pack, Path path, Key id, ConfigSection section) {

        String unit = section.getString("duration-unit");
        boolean inTicks;
        if (unit == null && !section.containsKey("duration-unit")) inTicks = false;
        else if ("ticks".equals(unit)) inTicks = !legacySeconds.matches(path, id, section);
        else if ("seconds".equals(unit)) inTicks = false;
        else throw new IllegalArgumentException("duration-unit must be ticks or seconds");
        ConfigSection levels = section.getNonNullSection("levels");
        Map<Integer, List<Effect>> parsed = new HashMap<>();
        for (String level : levels.keySet()) {
            int quality = Integer.parseInt(level);
            if (quality < 1 || quality > 6) throw new IllegalArgumentException("Effect quality must be 1..6");
            List<Effect> effects = levels.getList(level, value -> {
                ConfigSection data = value.getAsSection();
                int duration = data.getInt("duration", inTicks ? 600 : 30);
                int multiplier = inTicks ? 1 : 20;
                int amplifier = data.getInt("amplifier", 0);
                double probability = data.getDouble("probability", 1);
                String effectId = data.getNonNullIdentifier("effect").asString();
                boolean infinite = duration == -1 && effectId.startsWith("minecraft:");
                if ((!infinite && duration < 0) || duration > EffectClock.MAX_TICKS / multiplier || amplifier < 0 || amplifier > 255 || !Double.isFinite(probability) || probability < 0 || probability > 1) {
                    throw new IllegalArgumentException("Invalid effect duration, amplifier or probability");
                }
                return new Effect(effectId, infinite ? -1 : Math.max(1, duration * multiplier), amplifier, probability);
            });
            parsed.put(quality, List.copyOf(effects));
        }
        pending.put(id.asString(), Map.copyOf(parsed));
    }

    @Override public void postProcess() {
        if (!failed) profiles = Map.copyOf(pending);
        else plugin.getLogger().warning("CE effect profile reload failed; retaining previous profiles.");
    }

    public List<Effect> effects(String item, int quality) {
        Map<Integer, List<Effect>> levels = profiles.getOrDefault(item, Map.of());
        if (quality < 1 || levels.isEmpty()) return List.of();
        return levels.getOrDefault(Math.min(quality, Collections.max(levels.keySet())), levels.getOrDefault(1, List.of()));
    }
    public boolean contains(String item) { return profiles.containsKey(item); }
    public Set<String> items() { return profiles.keySet(); }

    public Set<String> unimplemented(Set<String> supported) {
        return unimplemented(supported,Set.of());
    }
    public Set<String> unimplemented(Set<String> supported,Set<String> partial) {
        Set<String> used=new HashSet<>();
        for(Map<Integer,List<Effect>> levels:profiles.values())for(List<Effect> effects:levels.values())for(Effect effect:effects)used.add(effect.id);
        return unimplementedIds(used,supported,partial,CEEffectFunctions::registered);
    }
    static Set<String> unimplementedIds(Iterable<String> ids,Set<String> supported,Set<String> partial,java.util.function.Predicate<String> registered) {
        Set<String> result = new TreeSet<>();
        for(String id:ids)if(!id.startsWith("minecraft:")&&!supported.contains(id)&&(partial.contains(id)||!registered.test(id)))result.add(id);
        return Set.copyOf(result);
    }

    public void apply(LivingEntity player, String item, int quality, LivingEffects custom) {
        applyEffects(player, effects(item, quality), custom);
    }
    public void applyEffects(LivingEntity player, List<Effect> effects, LivingEffects custom) {
        for (Effect effect : effects) {
            if (ThreadLocalRandom.current().nextDouble() >= effect.probability) continue;
            if (effect.id.startsWith("minecraft:")) {
                PotionEffectType type = PotionEffectType.getByKey(NamespacedKey.fromString(effect.id));
                if (type != null && type.isInstant()) InstantEffects.apply(player, type, effect.amplifier);
                else ((net.momirealms.craftengine.core.entity.LivingEntity) BukkitAdaptor.adapt(player)).addPotionEffect(Key.of(effect.id), effect.ticks, effect.amplifier, false, true, true);
            }
            else if (!CEEffectFunctions.apply(player, effect)) custom.apply(player, effect.id, effect.ticks, effect.amplifier);
        }
    }
}
