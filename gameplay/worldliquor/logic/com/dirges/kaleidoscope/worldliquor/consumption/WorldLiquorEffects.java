package com.dirges.kaleidoscope.worldliquor.consumption;

import com.dirges.kaleidoscope.worldliquor.platform.WorldLiquorEffectBridge;
import com.dirges.kaleidoscope.tavern.serving.TavernProtection;
import net.kaleidoscope.lib.api.protection.ProtectionService;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import io.papermc.paper.registry.*;
import io.papermc.paper.registry.tag.TagKey;
import org.bukkit.damage.DamageType;
import org.bukkit.block.data.BlockData;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.block.behavior.CropBlockBehavior;
import net.momirealms.craftengine.core.util.Key;

/** Shares Tavern's one effect clock, persistence, milk handling and region ownership. */
final class WorldLiquorEffects implements Listener, AutoCloseable {
    static final String PREFIX="kaleidoscope_world_liquor:";
    static final String CONTINUOUS_HEAL=PREFIX+"continuous_heal", LEVEL_BOOST=PREFIX+"level_boost",
            CRAZY=PREFIX+"crazy", EXPLODE=PREFIX+"explosion", DOUBLE_DAMAGE=PREFIX+"double_damage", RESPAWN=PREFIX+"respawn",
            OHH_YE_YE="smc:ohh_ye_ye";
    static final Set<String> IDS=Set.of(CONTINUOUS_HEAL,LEVEL_BOOST,CRAZY,EXPLODE,DOUBLE_DAMAGE,RESPAWN,PREFIX+"tequila",PREFIX+"ground_crit",PREFIX+"treasure_guide",PREFIX+"luck","smc:elbow_strike",OHH_YE_YE,
            WorldLiquorMotion.MULTI,WorldLiquorMotion.BOAT,WorldLiquorMotion.FROST,Beheading.EFFECT,ThreatTracker.EFFECT,TreasureSense.EFFECT,CaptainGift.EFFECT,ReverseGravity.EFFECT,CreativeFlight.EFFECT);
    private static final Attribute MAX_HEALTH = com.dirges.kaleidoscope.runtime.compat.GameRegistryAccess.maxHealth();
    private static final Registry<DamageType> DAMAGE_TYPE_REGISTRY = RegistryAccess.registryAccess().getRegistry(RegistryKey.DAMAGE_TYPE);
    private static final TagKey<DamageType> PROJECTILE=TagKey.create(RegistryKey.DAMAGE_TYPE,net.kyori.adventure.key.Key.key("minecraft:is_projectile")),
            EXPLOSION=TagKey.create(RegistryKey.DAMAGE_TYPE,net.kyori.adventure.key.Key.key("minecraft:is_explosion"));
    private static final List<Key> LOOT_TAGS=java.util.stream.Stream.of("minecraft:crops","c:ores","minecraft:coal_ores","minecraft:copper_ores",
            "minecraft:iron_ores","minecraft:gold_ores","minecraft:redstone_ores","minecraft:lapis_ores","minecraft:diamond_ores","minecraft:emerald_ores").map(Key::of).toList();

    private final WorldLiquorEffectManager effects;
    // The native explosion dispatches Bukkit damage and block callbacks synchronously on the region thread.
    private final ThreadLocal<Blast> activeBlast = new ThreadLocal<>();
    private record Blast(LivingEntity source, ProjectileSource initiator, Location center, ProtectionService protection) {
        boolean permits(Location at) {
            return at.getWorld() == center.getWorld()
                    && TavernProtection.allowed(protection, source, Action.EXPLOSION, at)
                    && (initiator == source || TavernProtection.allowed(protection, initiator, Action.EXPLOSION, at));
        }
    }
    WorldLiquorEffects(AddonPlugin plugin,WorldLiquorEffectManager effects) {
        this.effects=effects; net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin, this);
    }
    private int level(LivingEntity entity,String id) { return effects.effectLevel(entity,id); }

    private volatile double doubleChanceCap = .15, tequilaFloor = .6;
    void configure(double doubleChanceCap, double tequilaFloor) {
        this.doubleChanceCap = doubleChanceCap;
        this.tequilaFloor = tequilaFloor;
    }

    static void continuousHeal(LivingEntity entity,int amplifier,double maximum) {
        if (amplifier<0) return;
        var max=entity.getAttribute(MAX_HEALTH);
        if (max!=null && WorldLiquorRules.shouldContinuouslyHeal((float)entity.getHealth(),(float)max.getValue())) {
            entity.heal(Math.min(maximum,WorldLiquorRules.continuousHealAmount(amplifier)),EntityRegainHealthEvent.RegainReason.CUSTOM);
        }
    }

    static void levelBoost(LivingEntity entity,int amplifier) {
        if (entity instanceof Player player) player.giveExpLevels(WorldLiquorRules.levelBoostLevels(amplifier));
    }

    static void crazy(LivingEntity entity, int amplifier, boolean includeModded) {
        var registry=RegistryAccess.registryAccess().getRegistry(RegistryKey.MOB_EFFECT);
        for (var type : registry) {
            var key = type.getKey();
            if (!WorldLiquorRules.includeInCrazy(key.getNamespace(), key.getKey(), includeModded)) continue;
            entity.addPotionEffect(new PotionEffect(type,200,amplifier,false,false,false));
        }
        entity.getWorld().playSound(entity.getLocation(),Sound.BLOCK_BEACON_ACTIVATE,SoundCategory.PLAYERS,1f,1.5f);
    }

    void explode(LivingEntity entity,int amplifier) {
        if (!Bukkit.isOwnedByCurrentRegion(entity)) return;
        Location at = entity.getLocation();
        var blast = new Blast(entity, TavernProtection.initiator(entity), at, Bukkit.getServicesManager().load(ProtectionService.class));
        if (!blast.permits(at)) return;
        Blast previous = activeBlast.get();
        activeBlast.set(blast);
        try {
            WorldLiquorEffectBridge.INSTANCE.explodeTnt(entity, at.getX(), at.getY(), at.getZ(), WorldLiquorRules.explosionPower(amplifier));
        } finally {
            if (previous == null) activeBlast.remove();
            else activeBlast.set(previous);
        }
    }

    // CraftEngine computes custom block loot at HIGH. Remove protected blocks before it sees them.
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void protectBlastLoot(EntityExplodeEvent event) {
        filterBlast(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void protectBlastBlocks(EntityExplodeEvent event) {
        // Another listener may have added blocks or changed a claim since LOWEST.
        filterBlast(event);
    }

    private void filterBlast(EntityExplodeEvent event) {
        var blast = activeBlast.get();
        if (blast == null || event.getEntity() != blast.source()) return;
        var center = event.getLocation();
        if (center.getWorld() != blast.center().getWorld() || center.distanceSquared(blast.center()) > 1.0e-8) return;
        try {
            if (!blast.permits(center)) {
                event.setCancelled(true);
                return;
            }
            event.blockList().removeIf(block -> !blast.permits(block.getLocation()));
        } catch (RuntimeException | LinkageError error) {
            // Bukkit logs listener exceptions and otherwise continues the explosion.
            event.setCancelled(true);
            throw error;
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void protectBlastDamage(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_EXPLOSION
                && event.getCause() != EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) return;
        var blast = activeBlast.get();
        if (blast == null || event.getDamager() != blast.source()) return;
        var victim = event.getEntity();
        try {
            if (!Bukkit.isOwnedByCurrentRegion(victim) || !blast.permits(victim.getLocation())
                    || (blast.initiator() instanceof Player actor && victim != actor
                    && !blast.protection().allowed(actor, Action.DAMAGE_ENTITY, victim))) event.setCancelled(true);
        } catch (RuntimeException | LinkageError error) {
            event.setCancelled(true);
            throw error;
        }
    }

    private static void doubleDamageFeedback(LivingEntity credited,LivingEntity target) {
        World world = credited.getWorld();
        world.playSound(credited.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, SoundCategory.PLAYERS, 1f, 1.5f);
        if (credited instanceof Player player) {
            WorldLiquorEffectBridge.INSTANCE.playerCrit(player, target);
        } else {
            Location at = target.getLocation();
            ThreadLocalRandom random = ThreadLocalRandom.current();
            for (int i = 0; i < 5; i++) {
                WorldLiquorEffectBridge.INSTANCE.sendCritParticles(
                        world,
                        at.getX() + random.nextDouble(-1, 1),
                        at.getY() + target.getHeight() / 2,
                        at.getZ() + random.nextDouble(-1, 1));
            }
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    @SuppressWarnings("removal")
    public void damage(EntityDamageEvent event) {
        if (forcedDamage(event)) return;
        if (!(event.getEntity() instanceof LivingEntity target) || !Bukkit.isOwnedByCurrentRegion(target)) return;
        Entity direct=event.getDamageSource().getDirectEntity();
        Entity causing=event.getDamageSource().getCausingEntity();
        LivingEntity attacker=event instanceof EntityDamageByEntityEvent && direct instanceof LivingEntity living && Bukkit.isOwnedByCurrentRegion(living)?living:null;
        int critical=attacker==null?-1:level(attacker,PREFIX+"ground_crit");
        boolean elbow=attacker!=null && level(attacker,"smc:elbow_strike")>=0;
        int tequila=level(target,PREFIX+"tequila");
        LivingEntity credited=causing instanceof LivingEntity living && Bukkit.isOwnedByCurrentRegion(living)?living:null;
        int doubleDamage=credited==null?-1:level(credited,DOUBLE_DAMAGE);
        if (critical<0 && !elbow && tequila<0 && doubleDamage<0) return;
        if (elbow)
            attacker.getWorld().playSound(attacker.getLocation(),PREFIX+"ice_tea_eat",SoundCategory.PLAYERS,.6f,1);
        double absorption=event.isApplicable(EntityDamageEvent.DamageModifier.ABSORPTION)?event.getDamage(EntityDamageEvent.DamageModifier.ABSORPTION):0;
        double before=event.getFinalDamage()-absorption, damage=before;
        if (!Double.isFinite(before) || before<0) return;
        if (attacker!=null) {
            if (critical>=0 && attacker instanceof Player player && event.getDamageSource().getCausingEntity()==attacker
                    && melee(event) && !nativeCritical(player) && ThreadLocalRandom.current().nextDouble()<WorldLiquorRules.criticalChance(critical)) {
                damage=WorldLiquorRules.criticalDamage((float)damage);
                WorldLiquorEffectBridge.INSTANCE.playerCrit(player, target);
            }
        }
        if (doubleDamage>=0 && ThreadLocalRandom.current().nextFloat()<Math.min(doubleChanceCap, WorldLiquorRules.doubleDamageChance(doubleDamage))) {
            damage=WorldLiquorRules.doubleDamage((float)damage);
            doubleDamageFeedback(credited,target);
        }
        if (tequila>=0) {
            var maxHealth=target.getAttribute(MAX_HEALTH);
            if (maxHealth!=null) damage=Math.min(damage,Math.max(maxHealth.getValue()*tequilaFloor,
                    WorldLiquorRules.damageCap((float)maxHealth.getValue(),tequila)));
        }
        if (damage==before) return;
        var modifier=event.isApplicable(EntityDamageEvent.DamageModifier.MAGIC)?EntityDamageEvent.DamageModifier.MAGIC:EntityDamageEvent.DamageModifier.BASE;
        var changed=WorldLiquorRules.adjust(event.getDamage(modifier),before,damage,target.getAbsorptionAmount());
        // Apply the delta after armor/resistance without changing the raw hit used for armor durability.
        event.setDamage(modifier,changed.modifier());
        if (event.isApplicable(EntityDamageEvent.DamageModifier.ABSORPTION)) event.setDamage(EntityDamageEvent.DamageModifier.ABSORPTION,changed.absorption());
    }
    private static boolean nativeCritical(Player player) {
        return !player.isOnGround() && !player.isClimbing() && !player.isInWater() && !player.hasPotionEffect(PotionEffectType.BLINDNESS)
                && !player.isInsideVehicle() && player.getVelocity().getY()<0;
    }
    private static boolean melee(EntityDamageEvent event) {
        var type=TypedKey.create(RegistryKey.DAMAGE_TYPE,event.getDamageSource().getDamageType().key());
        return !DAMAGE_TYPE_REGISTRY.getTag(PROJECTILE).contains(type) && !DAMAGE_TYPE_REGISTRY.getTag(EXPLOSION).contains(type);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void mobDrops(EntityDeathEvent event) {
        Entity causing=event.getDamageSource().getCausingEntity();
        if (!(causing instanceof LivingEntity attacker)) return;
        int amplifier=level(attacker,PREFIX+"treasure_guide");
        if (amplifier<0 || ThreadLocalRandom.current().nextDouble()>=WorldLiquorRules.treasureChance(amplifier)) return;
        List<ItemStack> extra=event.getDrops().stream().map(ItemStack::clone).toList(); event.getDrops().addAll(extra);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void blockDrops(BlockDropItemEvent event) {
        int amplifier=level(event.getPlayer(),PREFIX+"treasure_guide");
        if (amplifier<0 || !eligible(event.getBlockState().getBlockData()) || ThreadLocalRandom.current().nextDouble()>=WorldLiquorRules.treasureChance(amplifier)) return;
        duplicateDrops(event);
    }
    static void duplicateDrops(BlockDropItemEvent event) {
        if(event.isCancelled())return;
        var extra=new ArrayList<Item>();
        for(var original:event.getItems()) {
            Location location=original.getLocation();
            if(!Bukkit.isOwnedByCurrentRegion(location))return;
            ItemStack stack=original.getItemStack();
            if(stack.isEmpty())continue;
            Item bonus=location.getWorld().createEntity(location,Item.class);
            bonus.setItemStack(stack.clone());
            extra.add(bonus);
        }
        // Unspawned copies share the native drop list, cancellation and ItemSpawnEvent pipeline.
        event.getItems().addAll(extra);
    }
    private static boolean eligible(BlockData data) {
        var custom=BlockStateUtils.getOptionalCustomBlockState(BlockStateUtils.blockDataToBlockState(data));
        if(custom.isPresent()) {
            var state=custom.get();
            if(state.isEmpty())return false;
            if(state.behavior().getFirst(CropBlockBehavior.class)!=null||WorldLiquorRules.sourceCrop(state.owner().value().id().asString()))return true;
            for(Key tag:LOOT_TAGS)if(state.settings().tags().contains(tag))return true;
            return false;
        }
        for (Key tag:LOOT_TAGS) if (BlockStateUtils.isTag(data,tag)) return true;
        Material material=data.getMaterial();
        return material==Material.NETHER_QUARTZ_ORE || material==Material.ANCIENT_DEBRIS;
    }

    @Override
    public void close() {
        HandlerList.unregisterAll(this);
    }

    private static boolean forcedDamage(EntityDamageEvent event) {
        var type = event.getDamageSource().getDamageType();
        return type.equals(org.bukkit.damage.DamageType.GENERIC_KILL)
                || type.equals(org.bukkit.damage.DamageType.OUT_OF_WORLD);
    }
}
