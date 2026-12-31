package com.dirges.kaleidoscope.runtime.effect;

import com.dirges.kaleidoscope.runtime.plugin.EffectModule;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.data.Lightable;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.potion.*;
import org.bukkit.util.Vector;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.*;

/** Kitchen effects referenced by addon food; one CE-registered provider shares state across JARs. */
public final class CookeryEffects extends LivingEffects {
    private static final String PREFIX = "kaleidoscopecookery:";
    private static final Set<String> IDS = Set.of(PREFIX + "satiated_shield", PREFIX + "instant_smelting", PREFIX + "vitality", PREFIX + "flatulence", PREFIX + "vigor", PREFIX + "warmth", PREFIX + "sulfur",
            PREFIX + "preservation", PREFIX + "hinder", PREFIX + "projectile_dodge", PREFIX + "mustard", PREFIX + "tundra_strider");
    private final Set<UUID> teleporting = ConcurrentHashMap.newKeySet();
    record Position(UUID world, double x, double y, double z) { }
    private final Map<UUID, Position> mustard = new ConcurrentHashMap<>();
    private final Map<UUID,java.lang.ref.WeakReference<MustardAvoidGoal>> avoidanceGoals=new ConcurrentHashMap<>();
    private volatile boolean stopped;
    private final InstantSmelting smelting;
    private final PowderSnowWalk powder;
    private final PowderSnowPhysicsPatch snowPhysics;

    private final java.util.function.BiConsumer<Player,String> advancement;
    private static final NamespacedKey START_Y = new NamespacedKey("kaleidoscopecookery","flatulence_start_y");
    private static final java.lang.reflect.Method RESET_FLIGHT=resetFlightMethod();
    private final AtomicBoolean resetWarning=new AtomicBoolean();
    private static java.lang.reflect.Method resetFlightMethod(){
        try { return Player.class.getMethod("resetFlyingTicks"); }
        catch(NoSuchMethodException unavailable){return null;}
    }
    private final Map<UUID,FlatulenceFlight.Progress> flights=new ConcurrentHashMap<>();
    private volatile FlatulenceFlight.Boost boost = new FlatulenceFlight.Boost(1.2, .18);

    private CookeryEffects(EffectModule plugin, java.util.function.BiConsumer<Player,String> advancement) {
        super(plugin, new NamespacedKey("kaleidoscope_addons", "cookery_effects"));
        this.advancement=advancement;
        smelting = new InstantSmelting(plugin, this);
        powder = new PowderSnowWalk(this, plugin);
        PowderSnowPhysicsPatch installed = null;
        try { installed = new PowderSnowPhysicsPatch(); }
        catch (RuntimeException | LinkageError error) { plugin.getLogger().severe("Cannot install Tundra Strider physics: " + error); }
        snowPhysics = installed;
    }
    public static CookeryEffects register(EffectModule plugin, java.util.function.BiConsumer<Player,String> advancement) {
        CookeryEffects effects = new CookeryEffects(plugin,advancement);
        try{plugin.context().registerCustomEffects(effects.supportedIds(),effects);effects.start();effects.smelting.start();}catch(RuntimeException|Error failure){try{effects.close();}catch(RuntimeException|Error cleanup){failure.addSuppressed(cleanup);}throw failure;}
        return effects;
    }
    @Override protected int effectColor(String id){return switch(id){case PREFIX+"satiated_shield"->0xFF1313;case PREFIX+"instant_smelting"->0xF07C1C;case PREFIX+"vitality"->0x6A9E4E;case PREFIX+"flatulence"->0xFFC6C6;case PREFIX+"tundra_strider"->0xA1F8FC;case PREFIX+"warmth"->0xFF5F0E;case PREFIX+"vigor"->0x84C322;case PREFIX+"sulfur"->0xE8B75E;case PREFIX+"mustard"->0x5A6D09;case PREFIX+"preservation"->0xAEC639;case PREFIX+"hinder"->0x9E7E5A;case PREFIX+"projectile_dodge"->0x8E27F7;default->-1;};}
    protected Set<String> supported() {
        if (snowPhysics != null) return IDS;
        Set<String> available = new HashSet<>(IDS);
        available.remove(PREFIX + "tundra_strider");
        return Set.copyOf(available);
    }
    protected void changed(LivingEntity player) {
        if (player instanceof Player && !has(player,PREFIX+"flatulence")) {
            player.getPersistentDataContainer().remove(START_Y);
            flights.remove(player.getUniqueId());
        } else if (player instanceof Player human) {
            flight(human);
        }
        if (!has(player, InstantSmelting.EFFECT)) smelting.clear(player.getUniqueId());
        if (!has(player, PREFIX + "mustard")) mustard.remove(player.getUniqueId());
        if (!has(player, PREFIX + "tundra_strider")) {
            player.getPersistentDataContainer().remove(PowderSnowPhysicsPatch.WALK);
            attribute(player, com.dirges.kaleidoscope.runtime.util.Attributes.get("movement_speed"), "tundra_speed", 0, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
            if (player instanceof Player human) powder.clear(human);
        } else player.getPersistentDataContainer().set(PowderSnowPhysicsPatch.WALK, PersistentDataType.BYTE, (byte) 1);
    }
    protected void departed(LivingEntity player) { smelting.clear(player.getUniqueId());flights.remove(player.getUniqueId());mustard.remove(player.getUniqueId());avoidanceGoals.remove(player.getUniqueId());if (player instanceof Player human) powder.quit(human); }
    boolean running() { return !stopped&&plugin.isEnabled(); }
    Collection<Position> mustardPositions() { return mustard.values(); }

    private static final Set<Material> TUNDRA_GROUND = EnumSet.of(Material.SNOW, Material.SNOW_BLOCK,
            Material.POWDER_SNOW, Material.ICE, Material.PACKED_ICE, Material.FROSTED_ICE, Material.BLUE_ICE);

    @Override
    protected void tick(LivingEntity player, int tick) {
        if (has(player, PREFIX + "mustard")) {
            Location position = player.getLocation();
            mustard.put(player.getUniqueId(), new Position(position.getWorld().getUID(), position.getX(), position.getY(), position.getZ()));
            if (tick % 10 == 0) nearby(position, 6, 6, Creeper.class, this::attach);
        }
        if (has(player, PREFIX + "tundra_strider")) {
            Location feet = player.getLocation();
            Material ground = feet.getWorld().getBlockAt(feet.getBlockX(), org.bukkit.util.NumberConversions.floor(feet.getY() - 0.5000001), feet.getBlockZ()).getType();
            boolean snow = TUNDRA_GROUND.contains(ground);
            if (player instanceof Player human) {
                attribute(player, com.dirges.kaleidoscope.runtime.util.Attributes.get("movement_speed"), "tundra_speed", snow ? 0.1 + Math.max(1 - ground.getSlipperiness(), 0) * 0.5 : 0, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
                if (!human.isSneaking() && com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().jumping(human) && feet.getBlock().getType() == Material.POWDER_SNOW) {
                    Vector velocity = human.getVelocity();
                    human.setVelocity(velocity.setY(Math.max(0.1, velocity.getY())));
                }
                if (tick % 5 == 0) powder.update(human);
            }
        }
        if (player instanceof Player human && has(player, PREFIX + "vigor") && human.isSprinting()) human.setExhaustion(0);
        if (tick % 20 == 0 && has(player, PREFIX + "warmth") && player.getHealth() < player.getAttribute(com.dirges.kaleidoscope.runtime.util.Attributes.get("max_health")).getValue()) warmth(player);
        if (tick % 5 == 0 && has(player, PREFIX + "sulfur")) {
            Location origin = player.getLocation();
            UUID uuid = player.getUniqueId();
            nearby(origin, 8, 16, Phantom.class, phantom -> {
                if (!has(uuid, PREFIX + "sulfur")) return;
                var target = phantom.getTarget();
                if (target != null && target.getUniqueId().equals(uuid)) phantom.setTarget(null);
            });
        }
    }

    private FlatulenceFlight.Progress flight(Player player) {
        return flights.computeIfAbsent(player.getUniqueId(), ignored -> {
            var data=player.getPersistentDataContainer();
            var start=data.get(START_Y,PersistentDataType.INTEGER);
            if(start==null){
                start=player.getLocation().getBlockY();
                data.set(START_Y,PersistentDataType.INTEGER,start);
            }
            return new FlatulenceFlight.Progress(start);
        });
    }



    @Override public void close() {
        smelting.close();
        flights.clear();
        stopped=true;
        try{super.close();}finally{
            try{if(snowPhysics!=null)snowPhysics.close();}finally{
                mustard.clear();teleporting.clear();
                var schedulerOwner=net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");
                for(var weak:avoidanceGoals.values()){
                    var goal=weak.get();if(goal==null)continue;var creeper=goal.actor();
                    Runnable remove=()->{if(Bukkit.getMobGoals().getGoal(creeper,MustardAvoidGoal.KEY)==goal)Bukkit.getMobGoals().removeGoal(creeper,goal);};
                    if(Bukkit.isOwnedByCurrentRegion(creeper))remove.run();
                    else if(schedulerOwner!=null&&schedulerOwner.isEnabled())net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(creeper).run(schedulerOwner,ignored->remove.run(),null);
                }
                avoidanceGoals.clear();
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void spawn(CreatureSpawnEvent event) { if (event.getEntity() instanceof Creeper creeper) attach(creeper); }
    private void attach(Creeper creeper) {
        if(!running()||!Bukkit.isOwnedByCurrentRegion(creeper))return;
        var goals=Bukkit.getMobGoals();var existing=goals.getGoal(creeper,MustardAvoidGoal.KEY);
        if(existing instanceof MustardAvoidGoal old&&!old.available()){goals.removeGoal(creeper,old);existing=null;}
        if(existing==null){var goal=new MustardAvoidGoal(creeper,this);goals.addGoal(creeper,3,goal);avoidanceGoals.put(creeper.getUniqueId(),new java.lang.ref.WeakReference<>(goal));}
    }

    private volatile double shieldFraction = .4, shieldPoints = 6, dodgeChance = .3;
    private SatiatedShield sourceShield = SatiatedShield.DEFAULT;
    private volatile SatiatedShield shieldRules = sourceShield.capped(shieldFraction, shieldPoints);

    @Override protected Runnable prepareEffects(org.bukkit.configuration.ConfigurationSection config) {
        double shieldFraction = limit(config, PREFIX + "satiated_shield", "max-reduction", .4, 0, 1);
        double shieldPoints = limit(config, PREFIX + "satiated_shield", "max-blocked-damage", 6, 0, Integer.MAX_VALUE);
        double dodgeChance = limit(config, PREFIX + "projectile_dodge", "dodge-chance", .3, 0, 1);
        double flatulenceMaxSpeed = limit(config, PREFIX + "flatulence", "max-speed", 1.2, 0.05, 3.9);
        double flatulenceAcceleration = limit(config, PREFIX + "flatulence", "jet-acceleration", .18, 0.01, 3.9);
        return () -> {
            this.boost = new FlatulenceFlight.Boost(flatulenceMaxSpeed, flatulenceAcceleration);
            this.shieldFraction = shieldFraction;
            this.shieldPoints = shieldPoints;
            this.dodgeChance = dodgeChance;
            configureShield(sourceShield);
        };
    }
    public void configureShield(SatiatedShield rules) {
        sourceShield = java.util.Objects.requireNonNull(rules);
        shieldRules = rules.capped(shieldFraction, shieldPoints);
    }

    private static final Set<String> WEAK = Set.of("wither_skull","wither","sonic_boom","indirect_magic",
            "in_wall","freeze","explosion","player_explosion","bad_respawn_point","lightning_bolt","fireworks");
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void shield(EntityDamageEvent event){
        var rules=shieldRules;
        if(!rules.enabled()||!(event.getEntity() instanceof Player player)||player.getFoodLevel()<rules.minFood()
                ||!has(player,PREFIX+"satiated_shield"))return;
        String type=event.getDamageSource().getDamageType().getKey().getKey();
        if(type.equals("out_of_world")||type.equals("generic_kill"))return;
        double damage=event.getFinalDamage();
        if(damage<=0)return;
        var result=rules.calculate(damage,player.getFoodLevel(),player.hasPotionEffect(PotionEffectType.HUNGER),WEAK.contains(type));
        if(result.damage()>=damage)return;
        if(result.damage()==0)event.setDamage(0);
        else {
            double lo=0,hi=event.getDamage();
            for(int i=0;i<16;i++){
                double mid=(lo+hi)/2;
                event.setDamage(mid);
                if(event.getFinalDamage()<result.damage())lo=mid;else hi=mid;
            }
            event.setDamage(hi);
        }
        if(result.exhaustion()>0)player.setExhaustion(player.getExhaustion()+result.exhaustion());
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void vitality(EntityDeathEvent event){
        if(!(event.getDamageSource().getCausingEntity() instanceof LivingEntity killer)
                ||!Bukkit.isOwnedByCurrentRegion(killer)||!has(killer,PREFIX+"vitality"))return;
        var dead=event.getEntity();
        if(!(dead instanceof Ageable adult)||!adult.isAdult()||dead instanceof Player)return;
        var type=dead instanceof Zombie&&ThreadLocalRandom.current().nextInt(20)==0
                ?EntityType.VILLAGER:dead.getType();
        var clazz=type.getEntityClass();
        if(clazz!=null&&Ageable.class.isAssignableFrom(clazz)&&type.isSpawnable())
            dead.getWorld().spawn(dead.getLocation(),clazz.asSubclass(Ageable.class),Ageable::setBaby);
    }

    private static final Set<Material> HEAT_SOURCES = EnumSet.of(
            Material.FIRE, Material.SOUL_FIRE, Material.LAVA, Material.MAGMA_BLOCK);

    /** Called on the owning region, clipped to one loaded chunk. */
    static boolean hasHeatSource(World world, int chunkX, int chunkZ, int x, int y, int z) {
        int left = Math.max(x - 2, chunkX << 4), right = Math.min(x + 2, (chunkX << 4) + 15);
        int front = Math.max(z - 2, chunkZ << 4), back = Math.min(z + 2, (chunkZ << 4) + 15);
        int bottom = Math.max(y - 1, world.getMinHeight()), top = Math.min(y + 1, world.getMaxHeight() - 1);
        for (int bx = left; bx <= right; bx++) {
            for (int bz = front; bz <= back; bz++) {
                for (int by = bottom; by <= top; by++) {
                    Block block = world.getBlockAt(bx, by, bz);
                    Material type = block.getType();
                    if (type == Material.AIR || type == Material.CAVE_AIR || type == Material.VOID_AIR) continue;
                    if (HEAT_SOURCES.contains(type) || block.getBlockData() instanceof Lightable light && light.isLit())
                        return true;
                }
            }
        }
        return false;
    }

    private void warmth(LivingEntity player) {
        Location origin = player.getLocation();
        World world = origin.getWorld();
        AtomicBoolean found = new AtomicBoolean();
        int minX = (origin.getBlockX() - 2) >> 4, maxX = (origin.getBlockX() + 2) >> 4;
        int minZ = (origin.getBlockZ() - 2) >> 4, maxZ = (origin.getBlockZ() + 2) >> 4;
        AtomicInteger remaining = new AtomicInteger((maxX - minX + 1) * (maxZ - minZ + 1));
        for (int cx = minX; cx <= maxX; cx++) for (int cz = minZ; cz <= maxZ; cz++) {
            int chunkX = cx, chunkZ = cz;
            net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(plugin, world, cx, cz, () -> {
                boolean heat = !found.get() && world.isChunkLoaded(chunkX, chunkZ)
                        && hasHeatSource(world, chunkX, chunkZ, origin.getBlockX(), origin.getBlockY(), origin.getBlockZ());
                if (heat && found.compareAndSet(false, true)) healNearOrigin(player, origin, 1);
                if (remaining.decrementAndGet() == 0 && !found.get() && world.getEnvironment() == World.Environment.NETHER
                        && ThreadLocalRandom.current().nextInt(4) == 0) healNearOrigin(player, origin, 0.5);
            });
        }
    }

    private void healNearOrigin(LivingEntity player, Location origin, double amount) {
        net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin, task -> {
            if (has(player, PREFIX + "warmth") && player.getWorld().equals(origin.getWorld()) && player.getLocation().distanceSquared(origin) <= 9) heal(player, amount);
        }, null);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void flatulence(PlayerToggleSneakEvent event) {
        Player player = event.getPlayer();
        if (!event.isSneaking() || !has(player, PREFIX + "flatulence")) return;
        var velocity=player.getVelocity();
        var progress=flight(player);
        double y=player.getY();
        velocity.setY(progress.boost(velocity.getY(),player.isOnGround(),player.getTicksLived(),y,boost));
        player.setVelocity(velocity);
        if(RESET_FLIGHT!=null)try {
            RESET_FLIGHT.invoke(player);
        } catch(ReflectiveOperationException failure) {
            if(resetWarning.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.WARNING,"Cannot reset floating timer after flatulence boost",failure);
        }
        progress.check(y,advancement,player);
        player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation().add(0, 0.25, 0), 10, 0.25, 0.25, 0.25, 0.1);
        player.playSound(player.getLocation(), plugin.namespace() + ":base_fart", 1, (float) (0.8 + ThreadLocalRandom.current().nextDouble() * 0.4));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void hinder(EntityDamageByEntityEvent event) {
        Entity attacker = event.getDamageSource().getCausingEntity();
        if (attacker != null && has(attacker.getUniqueId(), PREFIX + "hinder") && event.getEntity() instanceof LivingEntity target && event.getFinalDamage() > 0) {
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 1));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void preservation(EntityPotionEffectEvent event) {
        if (has(event.getEntity().getUniqueId(), PREFIX + "preservation") && event.getCause() == EntityPotionEffectEvent.Cause.FOOD
                && event.getNewEffect() != null && event.getNewEffect().getType().getEffectCategory() == PotionEffectType.Category.HARMFUL) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void dodge(ProjectileHitEvent event) {
        if (!(event.getHitEntity() instanceof LivingEntity player) || !has(player.getUniqueId(), PREFIX + "projectile_dodge")
                || java.util.concurrent.ThreadLocalRandom.current().nextDouble() >= dodgeChance) return;
        event.setCancelled(true);
        UUID uuid = player.getUniqueId();
        if (!teleporting.add(uuid)) return;
        net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin, task -> {
            if (!has(player, PREFIX + "projectile_dodge")) { teleporting.remove(uuid); return; }
            spend(player, PREFIX + "projectile_dodge", 200);
            attempt(player, player.getLocation(), 16);
        }, () -> teleporting.remove(uuid));
    }

    private void attempt(LivingEntity player, Location origin, int remaining) {
        UUID uuid = player.getUniqueId();
        if (remaining == 0 || !player.isValid() || player.isDead()) { teleporting.remove(uuid); return; }
        World world = origin.getWorld();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int x = (int) Math.floor(origin.getX() + (random.nextDouble() - 0.5) * 3);
        int z = (int) Math.floor(origin.getZ() + (random.nextDouble() - 0.5) * 3);
        int startY = Math.clamp((int) Math.floor(origin.getY() + (random.nextDouble() - 0.5) * 3), world.getMinHeight() + 1, world.getMaxHeight() - 2);
        if (!world.isChunkLoaded(x >> 4, z >> 4)) { attempt(player, origin, remaining - 1); return; }
        net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(plugin, world, x >> 4, z >> 4, () -> {
            Location target = null;
            if (world.isChunkLoaded(x >> 4, z >> 4)) for (int y = startY; y > world.getMinHeight(); y--) {
                Block ground = world.getBlockAt(x, y - 1, z), feet = world.getBlockAt(x, y, z), head = world.getBlockAt(x, y + 1, z);
                if (ground.getType().isSolid() && feet.isPassable() && head.isPassable() && !feet.isLiquid() && !head.isLiquid()) {
                    target = new Location(world, x + 0.5, y, z + 0.5, origin.getYaw(), origin.getPitch());
                    break;
                }
            }
            Location destination = target;
            net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin, task -> {
                if (!player.getWorld().equals(world)) { teleporting.remove(uuid); return; }
                if (destination == null) { attempt(player, origin, remaining - 1); return; }
                player.leaveVehicle();
                plugin.context().entities().teleport(player, destination).whenComplete((success, error) -> net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin, completed -> {
                    if (error == null && Boolean.TRUE.equals(success)) {
                        player.getWorld().playSound(player.getLocation(), "minecraft:entity.enderman.teleport", 1, 1);
                        teleporting.remove(uuid);
                    } else attempt(player, origin, remaining - 1);
                }, () -> teleporting.remove(uuid)));
            }, () -> teleporting.remove(uuid));
        });
    }
}
