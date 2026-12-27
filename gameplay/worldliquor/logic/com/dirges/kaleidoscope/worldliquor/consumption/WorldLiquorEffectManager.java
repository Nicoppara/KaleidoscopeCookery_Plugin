package com.dirges.kaleidoscope.worldliquor.consumption;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import com.dirges.kaleidoscope.runtime.compat.GameRegistryAccess;
import com.dirges.kaleidoscope.runtime.effect.EffectDisposition;
import com.dirges.kaleidoscope.runtime.effect.EffectTooltipText;
import com.dirges.kaleidoscope.runtime.effect.LivingEffects;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/**
 * Standalone LivingEffects manager owning all World Liquor and optional fallback status effects.
 * Registers all effects into {@link com.dirges.kaleidoscope.runtime.effect.EffectService} automatically.
 */
public final class WorldLiquorEffectManager extends LivingEffects implements AutoCloseable {
    public static final double ELBOW_KNOCKBACK = 1.0;
    private static final Attribute ATTACK_KNOCKBACK = Objects.requireNonNull(
            GameRegistryAccess.attribute("attack_knockback", "generic.attack_knockback"),
            "Cannot resolve Bukkit attribute: attack_knockback");

    private static final Set<String> IDS = WorldLiquorEffects.IDS;
    private static final Set<String> INSTANT_IDS = Set.of(
            WorldLiquorEffects.LEVEL_BOOST,
            WorldLiquorEffects.CRAZY,
            WorldLiquorEffects.EXPLODE,
            WorldLiquorEffects.RESPAWN);
    private static final Set<String> FULL_IDS = IDS.stream()
            .filter(id -> !id.equals(ReverseGravity.EFFECT))
            .collect(Collectors.toUnmodifiableSet());

    private final CocktailRespawn cocktailRespawn;
    private final WorldLiquorMotion motion;
    private final ThreatTracker hostile;
    private final TreasureSense treasure;
    private final WorldLiquorEffects liquorEffects;
    private final CaptainGift captain;
    private final ReverseGravity reverse;
    private final CreativeFlight creativeFlight;
    private final FriendsDrinkSync friends;

    public WorldLiquorEffectManager(AddonPlugin plugin) {
        super(plugin);
        List<AutoCloseable> created = new ArrayList<>();
        try {
            this.cocktailRespawn = new CocktailRespawn(plugin);
            created.add(this.cocktailRespawn);
            this.motion = new WorldLiquorMotion(plugin, this);
            created.add(this.motion);
            this.hostile = new ThreatTracker(plugin, this);
            created.add(this.hostile);
            this.treasure = new TreasureSense(plugin, this);
            created.add(this.treasure);
            this.liquorEffects = new WorldLiquorEffects(plugin, this);
            created.add(this.liquorEffects);
            this.captain = new CaptainGift(plugin, this);
            created.add(this.captain);
            this.reverse = new ReverseGravity(plugin, this);
            created.add(this.reverse);
            this.creativeFlight = new CreativeFlight(plugin, this);
            created.add(this.creativeFlight);
            this.friends = new FriendsDrinkSync(plugin);
        } catch (RuntimeException | Error failure) {
            for (AutoCloseable resource : created.reversed()) {
                try {
                    resource.close();
                } catch (Exception | LinkageError cleanup) {
                    failure.addSuppressed(cleanup);
                }
            }
            throw failure;
        }
    }

    public EffectDisposition effectCategory(String id) {
        return switch (id) {
            case WorldLiquorEffects.CRAZY -> EffectDisposition.HARMFUL;
            case WorldLiquorEffects.EXPLODE, ReverseGravity.EFFECT -> EffectDisposition.NEUTRAL;
            default -> EffectDisposition.BENEFICIAL;
        };
    }

    @Override
    public Set<String> fullySupportedIds() {
        return FULL_IDS;
    }

    public boolean captainGiftReady() {
        return this.captain.ready();
    }

    boolean predictsLiquorMotion(Player player) {
        return this.reverse.predicts(player);
    }

    public boolean reverseGravityReady() {
        return this.reverse.ready();
    }

    private volatile int healInterval = 20;
    private volatile double maxHeal = 2;

    @Override
    protected Runnable prepareEffects(org.bukkit.configuration.ConfigurationSection config) {
        double speed = limit(config, CreativeFlight.EFFECT, "speed-multiplier", .1, .0001, 1);
        double interval = limit(config, WorldLiquorEffects.CONTINUOUS_HEAL, "heal-interval-ticks", 20, 1, Integer.MAX_VALUE);
        if (interval != Math.rint(interval)) throw new IllegalArgumentException("heal-interval-ticks must be an integer");
        double healing = limit(config, WorldLiquorEffects.CONTINUOUS_HEAL, "max-heal", 2, 0, 256);
        double chance = limit(config, WorldLiquorEffects.DOUBLE_DAMAGE, "max-proc-chance", .15, 0, 1);
        double floor = limit(config, WorldLiquorEffects.PREFIX + "tequila", "min-cap-fraction", .6, 0, 1);
        return () -> {
            creativeFlight.configure(speed);
            healInterval = (int)interval;
            maxHeal = healing;
            liquorEffects.configure(chance, floor);
        };
    }

    public boolean creativeFlightEnabled() {
        return this.creativeFlight.enabled();
    }

    public void reloadConfig() {
        this.creativeFlight.reloadConfig();
    }

    @Override
    public void start() {
        this.reverse.start();
        this.captain.start();
        super.start();
        this.hostile.start();
        friends.start();
    }

    public int effectLevel(LivingEntity entity, String id) {
        return amplifier(entity, id);
    }

    public int luckAmplifier(LivingEntity entity) {
        return amplifier(entity, "kaleidoscope_world_liquor:luck");
    }

    public static void addTooltipBonuses(String id, int amplifier, List<EffectTooltipText.Bonus> bonuses) {
        if ("smc:elbow_strike".equals(id)) {
            bonuses.add(new EffectTooltipText.Bonus("attribute.name.attack_knockback", ELBOW_KNOCKBACK * (amplifier + 1), 0));
        }
    }

    @Override
    protected int effectColor(String id) {
        return color(id);
    }

    public static int color(String id) {
        return switch (id) {
            case "kaleidoscope_world_liquor:tequila" -> 16766720;
            case "kaleidoscope_world_liquor:ground_crit" -> 16737095;
            case "kaleidoscope_world_liquor:treasure_guide" -> 16766720;
            case "kaleidoscope_world_liquor:luck" -> 3978097;
            case "kaleidoscope_world_liquor:captain_gift" -> 2003199;
            case "kaleidoscope_world_liquor:frost_walker" -> 8900331;
            case "kaleidoscope_world_liquor:multi_jump", "kaleidoscope_world_liquor:boating_master" -> 52945;
            case "kaleidoscope_world_liquor:reverse_gravity" -> 65535;
            case "kaleidoscope_world_liquor:beheading" -> 9109504;
            case "kaleidoscope_world_liquor:treasure_sense" -> 16753920;
            case "kaleidoscope_world_liquor:hostile_detection" -> 16729344;
            case WorldLiquorEffects.CONTINUOUS_HEAL -> 16711680;
            case WorldLiquorEffects.DOUBLE_DAMAGE -> 16729344;
            case CreativeFlight.EFFECT -> CreativeFlight.COLOR;
            case "smc:elbow_strike" -> 16762624;
            case WorldLiquorEffects.OHH_YE_YE -> 0x65534F;
            default -> 0x385DC6;
        };
    }

    @Override
    protected Set<String> supported() {
        return IDS;
    }

    @Override
    public boolean instant(String id) {
        return INSTANT_IDS.contains(id);
    }

    @Override
    protected void departed(LivingEntity entity) {
        friends.remove(entity);
        this.motion.departed(entity.getUniqueId());
        this.hostile.departed(entity);
        this.treasure.clear(entity);
        this.captain.departed(entity);
        this.reverse.departed(entity);
        this.creativeFlight.departed(entity);
    }

    @Override
    protected void changed(LivingEntity entity) {
        if (!(entity instanceof Player)) friends.update(entity, remaining(entity,WorldLiquorEffects.OHH_YE_YE));
        this.motion.changed(entity);
        this.hostile.changed(entity);
        this.treasure.changed(entity);
        this.captain.changed(entity);
        this.reverse.changed(entity);
        this.creativeFlight.changed(entity);
        attribute(entity, ATTACK_KNOCKBACK, "world_liquor_elbow_strike",
                ELBOW_KNOCKBACK * (amplifier(entity, "smc:elbow_strike") + 1));
    }

    @Override
    protected void tick(LivingEntity entity, int tick) {
        if (!(entity instanceof Player) && tick % 20 == 0 && has(entity,WorldLiquorEffects.OHH_YE_YE))
            friends.update(entity, remaining(entity,WorldLiquorEffects.OHH_YE_YE));
        if (entity instanceof Player player && has(entity, CaptainGift.EFFECT)) captain.tick(player);
        this.motion.tick(entity);
        this.creativeFlight.tick(entity);
        this.hostile.tick(entity);
        this.treasure.tick(entity, tick);
        if (tick % healInterval == 0 && maxHeal > 0) {
            WorldLiquorEffects.continuousHeal(entity, amplifier(entity, WorldLiquorEffects.CONTINUOUS_HEAL), maxHeal);
        }
    }

    @Override
    protected void performInstant(LivingEntity entity, String id, int amplifier) {
        switch (id) {
            case WorldLiquorEffects.LEVEL_BOOST -> WorldLiquorEffects.levelBoost(entity, amplifier);
            case WorldLiquorEffects.CRAZY -> WorldLiquorEffects.crazy(entity, amplifier,
                    plugin.getConfig().getBoolean("world_liquor.enable_modded_effects", false));
            case WorldLiquorEffects.EXPLODE -> liquorEffects.explode(entity, amplifier);
            case WorldLiquorEffects.RESPAWN -> this.cocktailRespawn.apply(entity);
            default -> throw new IllegalArgumentException("Unknown instant World Liquor effect: " + id);
        }
    }

    @Override
    public void close() {
        try (var group = this.friends;
             var flight = this.creativeFlight;
             var movement = this.motion;
             var enemies = this.hostile;
             var containers = this.treasure;
             var liquor = this.liquorEffects;
             var water = this.captain;
             var gravity = this.reverse;
             var returnHome = this.cocktailRespawn) {
            // Preserve shutdown order while attempting every cleanup after any failure.
        } finally {
            super.close();
        }
    }
}
