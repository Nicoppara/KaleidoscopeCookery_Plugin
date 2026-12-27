package com.dirges.kaleidoscope.grilling.consumption;

import com.dirges.kaleidoscope.runtime.effect.LivingEffects;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.damage.DamageType;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Player;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.persistence.PersistentDataType;
import java.util.Set;
import net.kaleidoscope.lib.api.effect.CustomEffectService;

public final class GrillingEffects extends LivingEffects implements AutoCloseable {
    private static final String PREFIX = "kaleidoscope_grilling:";
    private static final String HEAVY_METAL_POISONING = PREFIX + "heavy_metal_poisoning";
    private static final String NUMB = PREFIX + "numb";
    private static final Set<String> IDS = Set.of(PREFIX + "heavy_metal", PREFIX + "heavy_metal_poisoning", PREFIX + "dragon_blood", NUMB, PREFIX + "invincible");
    private static final String DRAGON_BLOOD = PREFIX + "dragon_blood";
    private static final NamespacedKey DRAGON_BONUS = new NamespacedKey("kaleidoscope_grilling", "dragon_blood_health");
    private static final NamespacedKey HEALED = new NamespacedKey("kaleidoscope_grilling", "dragon_healed");
    private static final NamespacedKey HEALTH_ON_QUIT = new NamespacedKey("kaleidoscope_grilling", "dragon_quit_health");
    private static final NamespacedKey INVINCIBLE_FEEDBACK = new NamespacedKey("kaleidoscope_grilling", "invincible_feedback");
    private final NativeDragonHealthSave healthSave;
    private final NumbProjection numb;
    private final AddonPlugin owner;
    private final java.util.concurrent.atomic.AtomicBoolean healthFailure=new java.util.concurrent.atomic.AtomicBoolean();
    private volatile boolean stopping;

    private volatile GrillingBalance balance;
    private volatile double immuneCap = .2, reviveChance = .3;
    @Override protected Runnable prepareEffects(org.bukkit.configuration.ConfigurationSection config) {
        double immuneCap = limit(config, PREFIX + "invincible", "max-block-chance", .2, 0, 1);
        double reviveChance = limit(config, PREFIX + "heavy_metal", "revive-chance", .3, 0, 1);
        return () -> {
            this.immuneCap = immuneCap;
            this.reviveChance = reviveChance;
        };
    }
    public void configure(org.bukkit.configuration.ConfigurationSection config) {
        balance=GrillingBalance.read(config);
    }

    public GrillingEffects(AddonPlugin plugin) { super(plugin);owner=plugin;configure(plugin.getConfig());numb=new NumbProjection(plugin);NativeInvincibleOrbit.validate();healthSave=new NativeDragonHealthSave(entity -> plugin.isEnabled() ? prepareHealthSave(entity) : null); }
    protected Set<String> supported() { return IDS; }
    @Override public Set<String> fullySupportedIds(){return IDS.stream().filter(id->!id.equals(NUMB)).collect(java.util.stream.Collectors.toUnmodifiableSet());}
    @Override protected int effectColor(String id){return switch(id){case PREFIX+"heavy_metal"->0x70757D;case PREFIX+"heavy_metal_poisoning"->0x4F555D;case PREFIX+"dragon_blood"->0x7D1738;case PREFIX+"numb"->0xD8A22A;case PREFIX+"invincible"->0xFFD44A;default->-1;};}
    protected boolean curable(String id) { return !HEAVY_METAL_POISONING.equals(id); }

    @Override public boolean apply(LivingEntity actor, String id, int ticks, int amplifier) {
        // The superclass dispatches foreign applications back through this override on the owner.
        if (HEAVY_METAL_POISONING.equals(id) && Bukkit.isOwnedByCurrentRegion(actor) && starBlessed(actor)) return false;
        return super.apply(actor, id, ticks, amplifier);
    }

    /** Source MobEffect removal bypasses the list of item cures, unlike milk. */
    public void clearHeavyMetalPoisoning(LivingEntity actor) {
        if (Bukkit.isOwnedByCurrentRegion(actor)) remove(actor, HEAVY_METAL_POISONING);
    }

    private static boolean starBlessed(LivingEntity actor) {
        var service = Bukkit.getServicesManager().load(CustomEffectService.class);
        String id = "kaleidoscope_nether:star_blessing";
        return service != null && service.registered(id) && service.has(actor, id);
    }

    public boolean cursedSkewerSupported() { return Registry.DAMAGE_TYPE.get(new NamespacedKey("kaleidoscope_grilling", "ordinary_skewer")) != null; }
    public void cursedSkewer(LivingEntity eater) {
        DamageType type = Registry.DAMAGE_TYPE.get(new NamespacedKey("kaleidoscope_grilling", "ordinary_skewer"));
        if (type == null) throw new IllegalStateException("The Grilling server datapack is not loaded: ordinary_skewer damage type is missing");
        boolean challenged = has(eater, PREFIX + "invincible");
        if (challenged) remove(eater, PREFIX + "invincible");
        var world = eater.getWorld();
        var sound=eater.getLocation().toBlockLocation().add(.5,.5,.5);
        var position = eater.getLocation().add(0, 1, 0);
        if (challenged && java.util.concurrent.ThreadLocalRandom.current().nextBoolean()) {
            world.playSound(sound, "minecraft:item.shield.block", SoundCategory.PLAYERS, 1, 0.8f);
            world.playSound(sound, "minecraft:block.amethyst_block.chime", SoundCategory.PLAYERS, 0.8f, 1.35f);
            world.spawnParticle(Particle.ELECTRIC_SPARK, position, 28, 0.55, 0.7, 0.55, 0.12);
            if(plugin instanceof com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin grilling)grilling.advancements().award(eater,"strongest_shield");
            return;
        }
        world.playSound(sound, "minecraft:entity.item.break", SoundCategory.PLAYERS, 1, 0.65f);
        world.playSound(sound, "minecraft:entity.lightning_bolt.impact", SoundCategory.PLAYERS, 0.7f, 0.55f);
        world.spawnParticle(Particle.DAMAGE_INDICATOR, position, 24, 0.45, 0.65, 0.45, 0.12);
        world.spawnParticle(Particle.LARGE_SMOKE, position.clone().subtract(0, 0.2, 0), 18, 0.4, 0.6, 0.4, 0.04);
        if(challenged&&plugin instanceof com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin grilling)grilling.advancements().award(eater,"strongest_spear");
        eater.damage(Float.MAX_VALUE, DamageSource.builder(type).build());
    }

    public void goldenSkewer(LivingEntity eater) {
        eater.getWorld().playSound(eater.getLocation().toBlockLocation().add(.5,.5,.5), "minecraft:block.beacon.power_select", SoundCategory.PLAYERS, 0.8f, 1.15f);
        for (int i = 0; i < 18; i++) {
            double angle = Math.PI * 2 * i / 18;
            eater.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, eater.getLocation().add(Math.cos(angle) * 0.65, 0.25 + i * 0.06, Math.sin(angle) * 0.65), 1, 0, 0.02, 0, 0.02);
        }
    }

    @Override
    protected void changed(LivingEntity player) {
        updateDragonHealth(player, false);
        if (player instanceof Player human) numb.update(human, has(human, NUMB), false);
    }

    @Override protected void departed(LivingEntity player) {
        if (player instanceof Player human) numb.departed(human);
    }

    @EventHandler(priority = EventPriority.MONITOR) public void numbChangedWorld(PlayerChangedWorldEvent event) {
        rebindNumb(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR) public void numbRespawned(PlayerPostRespawnEvent event) {
        rebindNumb(event.getPlayer());
    }

    private void rebindNumb(Player actor) {
        net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(actor).run(owner, task -> numb.update(actor, has(actor, NUMB), true), null);
    }

    private void updateDragonHealth(LivingEntity player, boolean sourceTick) {
        int amplifier = amplifier(player, DRAGON_BLOOD);
        if (sourceTick && amplifier < 0) return;
        var maximum = player.getAttribute(com.dirges.kaleidoscope.runtime.util.Attributes.get("max_health"));
        if (maximum == null) return;
        double amount = balance.bonus(amplifier);
        double healed = player.getPersistentDataContainer().getOrDefault(HEALED, PersistentDataType.DOUBLE, 0.0);
        if(stopping&&amount==0&&healed>0&&!player.isDead())rememberHealth(player);
        Double saved=player.getPersistentDataContainer().get(HEALTH_ON_QUIT,PersistentDataType.DOUBLE);
        if (sourceTick) {
            // The original post-tick replaces its modifier, including a same-valued
            // persistent modifier inserted by another system, with a transient one.
            var old = maximum.getModifier(DRAGON_BONUS);
            if (old != null) maximum.removeModifier(old);
            if(amount>0)maximum.addTransientModifier(new AttributeModifier(DRAGON_BONUS, amount, AttributeModifier.Operation.ADD_NUMBER));
        } else {
            attribute(player, com.dirges.kaleidoscope.runtime.util.Attributes.get("max_health"), DRAGON_BONUS.getKey(), amount);
        }
        if (amount > 0) {
            if (!player.isDead()&&player.getHealth()>0&&amount>healed&&(saved==null||!Double.isFinite(saved)||saved<=0)) {
                // CraftLivingEntity delegates to the server's heal(float, CUSTOM), including
                // its event amount semantics and virtual player health update.
                player.heal((float)(amount-healed), EntityRegainHealthEvent.RegainReason.CUSTOM);
            }
            if(!Bukkit.isOwnedByCurrentRegion(player)||!player.isValid())return;
            if(!stopping&&amplifier(player,DRAGON_BLOOD)==amplifier)player.getPersistentDataContainer().set(HEALED,PersistentDataType.DOUBLE,amount);
        } else player.getPersistentDataContainer().remove(HEALED);
        if (!player.isDead() && player.getHealth() > maximum.getValue()) player.setHealth(maximum.getValue());
    }

    @Override
    protected void tick(LivingEntity player, int tick) {
        updateDragonHealth(player, true);
        if(player instanceof Player viewer && has(player,NUMB)) numb.tick(viewer,tick);
        if (!(player instanceof Player human) || !has(human, PREFIX + "invincible")) return;
        var offset = NativeInvincibleOrbit.sample(human);
        if (offset != null) human.getWorld().spawnParticle(Particle.ELECTRIC_SPARK,
                human.getLocation().add(offset.x(), offset.y(), offset.z()), 1, 0, 0, 0, 0);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void damage(EntityDamageEvent event) {
        if (event.getEntity() instanceof LivingEntity player && Bukkit.isOwnedByCurrentRegion(player) && has(player, PREFIX + "invincible")
                && !forcedDamage(event.getDamageSource().getDamageType())
                && balance.immune(amplifier(player,PREFIX+"invincible"),java.util.concurrent.ThreadLocalRandom.current().nextDouble(), immuneCap)) {
            event.setCancelled(true);
            long now=player.getWorld().getGameTime();
            var data=player.getPersistentDataContainer();
            long previous=data.getOrDefault(INVINCIBLE_FEEDBACK,PersistentDataType.LONG,0L);
            if(!InvincibilityParticles.due(now,previous))return;
            data.set(INVINCIBLE_FEEDBACK,PersistentDataType.LONG,now);
            var point=player.getLocation().add(0,player.getHeight()*.55,0);
            var world=player.getWorld();
            world.playSound(player.getLocation().toBlockLocation().add(.5,.5,.5),"minecraft:item.shield.block",SoundCategory.PLAYERS,.7f,1.25f);
            world.spawnParticle(Particle.ELECTRIC_SPARK,point,8,.35,.45,.35,.08);
            world.spawnParticle(Particle.END_ROD,point,4,.25,.35,.25,.03);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void resurrect(EntityDeathEvent event) {
        if (forcedDamage(event.getDamageSource().getDamageType())) return;
        LivingEntity player = event.getEntity();
        if (!has(player, PREFIX + "heavy_metal") || has(player, PREFIX + "heavy_metal_poisoning")
                || java.util.concurrent.ThreadLocalRandom.current().nextDouble() >= reviveChance) return;
        event.setCancelled(true);
        event.setReviveHealth(1);
        remove(player, PREFIX + "heavy_metal");
        // Bukkit rejects new effects at zero health; restore life before adding the source cooldown.
        player.setHealth(1);
        apply(player, PREFIX + "heavy_metal_poisoning", 12000, 0);
        player.playEffect(EntityEffect.TOTEM_RESURRECT);
    }

    private static boolean forcedDamage(DamageType type) {
        return type.equals(DamageType.GENERIC_KILL) || type.equals(DamageType.OUT_OF_WORLD);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void saveHealth(PlayerQuitEvent event) {
        rememberHealth(event.getPlayer());
    }
    private static void rememberHealth(LivingEntity entity){if(!entity.isDead()&&entity.getHealth()>0&&entity.getPersistentDataContainer().has(HEALED))entity.getPersistentDataContainer().set(HEALTH_ON_QUIT,PersistentDataType.DOUBLE,entity.getHealth());}
    public Runnable prepareHealthSave(LivingEntity entity){
        if(stopping||!Bukkit.isOwnedByCurrentRegion(entity)||!entity.isValid()||entity.isDead()||entity.getHealth()<=0)return null;
        try{
            var data=entity.getPersistentDataContainer();
            if(data.getOrDefault(HEALED,PersistentDataType.DOUBLE,0d)<=0||data.has(HEALTH_ON_QUIT))return null;
            double health=entity.getHealth();data.set(HEALTH_ON_QUIT,PersistentDataType.DOUBLE,health);
            return ()->{try{if(Bukkit.isOwnedByCurrentRegion(entity)&&java.util.Objects.equals(data.get(HEALTH_ON_QUIT,PersistentDataType.DOUBLE),health))data.remove(HEALTH_ON_QUIT);}catch(RuntimeException error){healthFailure(error);}};
        }catch(RuntimeException error){healthFailure(error);return null;}
    }
    private void healthFailure(RuntimeException error){if(healthFailure.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.WARNING,"Dragon health snapshot failed; native entity saving continues",error);}

    @Override
    protected void restored(LivingEntity entity) {
        if (has(entity, HEAVY_METAL_POISONING) && starBlessed(entity)) clearHeavyMetalPoisoning(entity);
        LivingEntity player=entity;
        Double saved = player.getPersistentDataContainer().get(HEALTH_ON_QUIT, PersistentDataType.DOUBLE);
        player.getPersistentDataContainer().remove(HEALTH_ON_QUIT);
        if (saved == null || !Double.isFinite(saved) || saved <= 0) return;
        AttributeInstance attribute = player.getAttribute(com.dirges.kaleidoscope.runtime.util.Attributes.get("max_health"));
        AttributeModifier bonus = attribute.getModifier(DRAGON_BONUS);
        if (bonus == null) return;
        double withBonus = attribute.getValue();
        attribute.removeModifier(bonus);
        double withoutBonus = attribute.getValue();
        attribute.addTransientModifier(bonus);
        if (Math.abs(player.getHealth() - Math.min(saved, withoutBonus)) < 0.001) player.setHealth(Math.min(saved, withBonus));
    }
    @Override public void close(){if(stopping)return;stopping=true;try{numb.close();}finally{try{super.close();}finally{healthSave.close();}}}
}
