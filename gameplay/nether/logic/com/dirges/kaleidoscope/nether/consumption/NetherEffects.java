package com.dirges.kaleidoscope.nether.consumption;

import com.dirges.kaleidoscope.nether.platform.NetherPlatform;
import com.dirges.kaleidoscope.nether.bootstrap.KaleidoscopeNetherPlugin;
import io.papermc.paper.event.entity.EntityKnockbackEvent;
import com.dirges.kaleidoscope.runtime.combat.ArmorDamageHooks;
import com.dirges.kaleidoscope.runtime.combat.ProjectileAttribution;
import com.dirges.kaleidoscope.runtime.effect.EffectDisposition;
import com.dirges.kaleidoscope.runtime.effect.LivingEffects;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.scheduler.SafeScheduler;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.advancement.Advancement;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public final class NetherEffects extends LivingEffects implements AutoCloseable {
    private volatile double blessingReduction = .35, crimsonCap = 1.35;
    @Override protected Runnable prepareEffects(org.bukkit.configuration.ConfigurationSection config) {
        double blessingReduction = limit(config, STAR_BLESSING, "damage-reduction", .35, 0, 1);
        double crimsonCap = limit(config, CRIMSON, "max-damage-multiplier", 1.35, 1, 129);
        return () -> {
            this.blessingReduction = blessingReduction;
            this.crimsonCap = crimsonCap;
        };
    }

    private static final String CRIMSON = "kaleidoscope_nether:crimson";
    private static final String WARPED = "kaleidoscope_nether:warped";
    private static final String STAR_BLESSING = "kaleidoscope_nether:star_blessing";
    private static final String GHOST = "kaleidoscope_nether:ghost";
    private static final String GHOST_CHANNEL = "ghost_prediction/self_v1";
    private static final String TROPICAL = "kaleidoscope_nether:tropical_strider";
    private static final String POISON = "kaleidoscope_nether:mysterious_poison";
    private static final Set<String> IDS = Set.of(CRIMSON, WARPED, STAR_BLESSING, GHOST, TROPICAL, POISON);

    private static final Attribute MAX_HEALTH = com.dirges.kaleidoscope.runtime.compat.GameRegistryAccess.maxHealth();
    private static final Attribute MOVEMENT_EFFICIENCY = com.dirges.kaleidoscope.runtime.compat.GameRegistryAccess.attribute(
            "movement_efficiency", "generic.movement_efficiency");

    private static final java.util.List<String> DEFAULT_WARPED_MOBS = java.util.List.of(
            "minecraft:piglin", "minecraft:piglin_brute", "minecraft:zombified_piglin", "minecraft:hoglin",
            "minecraft:zoglin", "minecraft:ghast", "minecraft:magma_cube", "minecraft:blaze",
            "minecraft:wither_skeleton", "minecraft:wither");
    private volatile Set<String> warpedMobs;
    private final NetherPlatform platform;
    private final Set<UUID> crimsonUsers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> striderUsers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> ghostSynced = ConcurrentHashMap.newKeySet();
    private volatile Runnable speedSync;

    public NetherEffects(KaleidoscopeNetherPlugin plugin, NetherPlatform platform) {
        super(plugin);
        this.platform = platform;
        reloadWarped(plugin);
    }

    public void reloadWarped(KaleidoscopeNetherPlugin plugin) {
        var config = plugin.getConfig();
        String key = "warped_buff.affectedMobs";
        warpedMobs = Set.copyOf(config.isList(key) ? config.getStringList(key) : DEFAULT_WARPED_MOBS);
    }

    private boolean affected(Mob mob) {
        return warpedMobs.contains(mob.getType().getKey().toString());
    }

    public void arrowPoison(LivingEntity actor) {
        if (!Bukkit.isOwnedByCurrentRegion(actor)) {
            return;
        }
        int level = amplifier(actor, POISON);
        apply(actor, POISON, level < 0 ? 1500 : 187, level < 0 ? 0 : Math.min(255, level + 1));
    }

    public void plantPoison(Player actor) {
        if (!Bukkit.isOwnedByCurrentRegion(actor)) {
            return;
        }
        int level = amplifier(actor, POISON);
        if (level >= 0 && remaining(actor, POISON) > 140) {
            return;
        }
        PlayerInventory inventory = actor.getInventory();
        if (Items.id(inventory.getBoots()).equals("kaleidoscopecookery:farmer_boots")
                && Items.id(inventory.getLeggings()).equals("kaleidoscopecookery:farmer_leggings")
                && Items.id(inventory.getChestplate()).equals("kaleidoscopecookery:farmer_chest_plate")) {
            return;
        }
        apply(actor, POISON, 180, level < 0 ? 0 : Math.min(255, level + 1));
    }

    @Override
    protected Set<String> supported() {
        return IDS;
    }

    public EffectDisposition effectCategory(String id) {
        if (!IDS.contains(id)) {
            return EffectDisposition.NEUTRAL;
        }
        return POISON.equals(id) ? EffectDisposition.HARMFUL : EffectDisposition.BENEFICIAL;
    }

    @Override
    protected int effectColor(String id) {
        return switch (id) {
            case CRIMSON -> 16711680;
            case WARPED -> 65442;
            case STAR_BLESSING -> 8900331;
            case GHOST -> 4886754;
            case TROPICAL -> 13382400;
            case POISON -> 9055202;
            default -> -1;
        };
    }

    @Override
    public void start() {
        super.start();

    }

    public void onSpeedUsersChanged(Runnable sync) {
        this.speedSync = sync;
        if (sync != null) {
            sync.run();
        }
    }

    private void syncSpeedHook() {
        Runnable sync = this.speedSync;
        if (sync != null) {
            sync.run();
        }
    }

    @Override
    public void close() {
        this.crimsonUsers.clear();
        ArmorDamageHooks.instance().setActive(this.plugin, ArmorDamageHooks.Stage.ARMOR, false);
        this.striderUsers.clear();
        syncSpeedHook();
        this.speedSync = null;
        try {
        } finally {
            super.close();
        }
    }

    @Override
    protected void changed(LivingEntity actor) {
        if (has(actor, CRIMSON)) {
            this.crimsonUsers.add(actor.getUniqueId());
        } else {
            this.crimsonUsers.remove(actor.getUniqueId());
        }
        ArmorDamageHooks.instance().setActive(this.plugin, ArmorDamageHooks.Stage.ARMOR, !this.crimsonUsers.isEmpty());
        boolean tropical = has(actor, TROPICAL);
        if (tropical) {
            this.striderUsers.add(actor.getUniqueId());
        } else {
            this.striderUsers.remove(actor.getUniqueId());
        }
        syncSpeedHook();
        if (actor instanceof Player player && Bukkit.isOwnedByCurrentRegion(player)) {
            if (has(actor, STAR_BLESSING)) {
                var api = plugin.context().advancements();
                if (api.available()) api.awardCriterion(player, "minecraft:kaleidoscope_nether/star_blessing_buff", "star_blessing_buff");
            }
        }
    }

    @Override
    protected void departed(LivingEntity actor) {
        this.crimsonUsers.remove(actor.getUniqueId());
        ArmorDamageHooks.instance().setActive(this.plugin, ArmorDamageHooks.Stage.ARMOR, !this.crimsonUsers.isEmpty());
        this.striderUsers.remove(actor.getUniqueId());
        this.ghostSynced.remove(actor.getUniqueId());
        syncSpeedHook();
    }

    public boolean armorNeeded() {
        return !this.crimsonUsers.isEmpty();
    }

    public boolean speedNeeded() {
        return !this.striderUsers.isEmpty();
    }

    @Override
    protected void added(LivingEntity actor, String id, boolean first) {
        if (STAR_BLESSING.equals(id)) {
            for (PotionEffect effect : List.copyOf(actor.getActivePotionEffects())) {
                if (effect.getType().getEffectCategory() == PotionEffectType.Category.HARMFUL) {
                    actor.removePotionEffect(effect.getType());
                }
            }
        }
        if (first && WARPED.equals(id) && actor instanceof Player player) {
            UUID caster = player.getUniqueId();
            BoundingBox bounds = player.getBoundingBox().expand(40);
            nearby(player.getLocation(), 64, 64, Mob.class, mob -> {
                if (!affected(mob) || !has(caster, id) || mob.isInvulnerable() || mob.isDead() || !mob.getBoundingBox().overlaps(bounds)) {
                    return;
                }
                LivingEntity target = mob.getTarget();
                if (target != null && target.getUniqueId().equals(caster)) {
                    this.platform.stopTargeting(mob);
                }
            });
        }
    }

    public boolean starBlessed(LivingEntity actor) {
        return Bukkit.isOwnedByCurrentRegion(actor) && actor.isValid() && has(actor, STAR_BLESSING);
    }

    @Override
    protected void restored(LivingEntity actor) {
        if (starBlessed(actor)) {
        }
    }

    @Override
    protected void tick(LivingEntity actor, int tick) {
        if (has(actor, GHOST)) {
            if (this.platform.horizontal(actor)) {
                Vector velocity = actor.getVelocity();
                actor.setFallDistance(0);
                actor.setVelocity(new Vector(
                        Math.clamp(velocity.getX(), -0.15f, 0.15f),
                        this.platform.suppressSliding(actor) ? 0.0 : 0.2,
                        Math.clamp(velocity.getZ(), -0.15f, 0.15f)
                ));
            }
            if (this.platform.nativeTickCount(actor) % 10 == 0) {
                ThreadLocalRandom random = ThreadLocalRandom.current();
                for (int index = 0; index <= amplifier(actor, GHOST); index++) {
                    Location point = actor.getLocation().add(
                            (random.nextDouble() - 0.5) * actor.getWidth(),
                            random.nextDouble() * actor.getHeight(),
                            (random.nextDouble() - 0.5) * actor.getWidth()
                    );
                    actor.getWorld().spawnParticle(
                            Particle.SOUL, point, 1,
                            (random.nextDouble() - 0.5) * 0.01,
                            random.nextDouble() * 0.03 + 0.01,
                            (random.nextDouble() - 0.5) * 0.01,
                            0
                    );
                }
            }
        }
        if (has(actor, STAR_BLESSING) && actor instanceof Player player) {
            this.platform.tickStarBlessingHealing(player);
        }
        if (has(actor, TROPICAL) && this.platform.inNether(actor)
                && remaining(actor, TROPICAL) % 20 == 0 && actor.getFireTicks() > 0) {
            Block below = this.platform.below(actor, false);
            if (below != null && below.getType() == Material.MAGMA_BLOCK) {
                actor.setFireTicks(0);
            }
        }
        int poison = amplifier(actor, POISON);
        if (poison >= 0 && remaining(actor, POISON) % NetherEffectRules.poisonInterval(poison) == 0) {
            AttributeInstance maxHealth = MAX_HEALTH == null ? null : actor.getAttribute(MAX_HEALTH);
            float max = maxHealth == null ? 20f : (float) maxHealth.getValue();
            actor.damage(NetherEffectRules.poisonDamage(max, poison), DamageSource.builder(DamageType.MAGIC).build());
        }
    }

    public Float armor(Object nativeTarget, Object nativeDamageSource, float damage) {
        if (!armorNeeded()) {
            return null;
        }
        LivingEntity attacker = nativeDamageSource instanceof LivingEntity living
                ? living
                : this.platform.attacker(nativeDamageSource);
        if (attacker == null) {
            return null;
        }
        int level = amplifier(attacker, CRIMSON);
        return level < 0 ? null : NetherEffectRules.crimsonArmor(damage, this.platform.armor(nativeTarget), level);
    }

    public Float speed(LivingEntity actor) {
        if (!Bukkit.isOwnedByCurrentRegion(actor) || !has(actor, TROPICAL) || !this.platform.inNether(actor)) {
            return null;
        }
        Block below = this.platform.below(actor, true);
        if (below == null) {
            return null;
        }
        AttributeInstance efficiency = MOVEMENT_EFFICIENCY == null ? null : actor.getAttribute(MOVEMENT_EFFICIENCY);
        return NetherEffectRules.striderSpeed(this.platform.friction(below), efficiency == null ? 0f : (float) efficiency.getValue());
    }

    public Float nativeSpeed(Object actor) {
        if (!speedNeeded()) {
            return null;
        }
        if (!this.striderUsers.contains(EntityProxy.INSTANCE.getUUID(actor))) {
            return null;
        }
        return EntityProxy.INSTANCE.getBukkitEntity(actor) instanceof LivingEntity living ? speed(living) : null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void immune(EntityPotionEffectEvent event) {
        if (event.getNewEffect() != null
                && event.getNewEffect().getType().getEffectCategory() == PotionEffectType.Category.HARMFUL
                && has(event.getEntity().getUniqueId(), STAR_BLESSING)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void knockback(EntityKnockbackEvent event) {
        if (has(event.getEntity().getUniqueId(), STAR_BLESSING)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void target(EntityTargetLivingEntityEvent event) {
        if (event.getEntity() instanceof Mob mob && event.getTarget() instanceof Player player && has(player.getUniqueId(), WARPED) && affected(mob)) {
            event.setTarget(null);
        }
    }

    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void damage(EntityDamageEvent event) {
        var type = event.getDamageSource().getDamageType();
        if (type.equals(DamageType.GENERIC_KILL) || type.equals(DamageType.OUT_OF_WORLD)) return;
        if (!(event.getEntity() instanceof LivingEntity target)) {
            return;
        }
        if (has(target, TROPICAL) && this.platform.isFireDamage(event.getDamageSource())) {
            event.setCancelled(true);
            target.setFireTicks(0);
            return;
        }
        DamageSource source = event.getDamageSource();
        LivingEntity attacker = ProjectileAttribution.attacker(source);
        if (attacker != null && has(attacker.getUniqueId(), WARPED)) {
            if (Bukkit.isOwnedByCurrentRegion(attacker)) {
                remove(attacker, WARPED);
            } else {
                SafeScheduler.runEntity(this.plugin, attacker, () -> remove(attacker, WARPED));
            }
        }
        boolean blessing = has(target, STAR_BLESSING);
        int crimsonLevel = attacker != null ? amplifier(attacker, CRIMSON) : -1;
        if (!blessing && crimsonLevel < 0) {
            return;
        }
        boolean hasAbsorption = event.isApplicable(EntityDamageEvent.DamageModifier.ABSORPTION);
        double before = event.getFinalDamage() - (hasAbsorption ? event.getDamage(EntityDamageEvent.DamageModifier.ABSORPTION) : 0.0);
        if (!Double.isFinite(before) || before < 0.0) {
            return;
        }
        NetherEffectRules.PreDamage after = NetherEffectRules.preDamage(before, target.getAbsorptionAmount(), crimsonLevel, blessing, blessingReduction, crimsonCap);
        // Native Pre modifies the post-reduction amount without recalculating armor, then absorption consumes it.
        EntityDamageEvent.DamageModifier modifier = event.isApplicable(EntityDamageEvent.DamageModifier.MAGIC)
                ? EntityDamageEvent.DamageModifier.MAGIC
                : EntityDamageEvent.DamageModifier.BASE;
        event.setDamage(modifier, event.getDamage(modifier) + after.reduced() - before);
        if (hasAbsorption) {
            event.setDamage(EntityDamageEvent.DamageModifier.ABSORPTION, -after.absorbed());
        }
    }
}
