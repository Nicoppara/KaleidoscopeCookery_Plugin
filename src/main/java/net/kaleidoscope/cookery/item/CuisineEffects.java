package net.kaleidoscope.cookery.item;

import net.kaleidoscope.cookery.api.KaleidoscopeAdvancements;
import net.kaleidoscope.cookery.plugin.KaleidoscopeCookeryPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.core.util.Key;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.Lightable;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.*;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public final class CuisineEffects implements Listener {
    private static final NamespacedKey ACTIVE = key("food_effects"),
            ORIGIN = key("climb_origin"),
            HEIGHT = key("climb_height");
    private static final Key MILK_TEA = Key.of("kaleidoscopecookery:clay_pot_milk_tea");
    private static final int[] TARGETS = {100, 300, 1000, 3000};
    private static final Set<String> WEAK =
            Set.of(
                    "wither_skull",
                    "wither",
                    "sonic_boom",
                    "indirect_magic",
                    "in_wall",
                    "freeze",
                    "explosion",
                    "player_explosion",
                    "lightning_bolt");
    private final CuisineEffectRules defaults;
    private volatile CuisineEffectRules rules;
    private final Set<UUID> ticking = ConcurrentHashMap.newKeySet();
    private final KaleidoscopeCookeryPlugin plugin;

    public CuisineEffects(KaleidoscopeCookeryPlugin plugin) {
        this.plugin = plugin;
        this.defaults = CuisineEffectRules.defaults(plugin);
        this.rules = defaults;
        reloadRules();
        Bukkit.getOnlinePlayers().forEach(this::resume);
    }

    public void reloadRules() {
        try {
            rules = defaults.configured(plugin);
        } catch (java.io.IOException | org.bukkit.configuration.InvalidConfigurationException | IllegalArgumentException invalid) {
            plugin.getLogger().warning("Keeping previous cuisine rules: " + CuisineEffectRules.FILE + " " + invalid.getMessage());
        }
    }

    private static NamespacedKey key(String id) {
        return new NamespacedKey("kaleidoscopecookery", id);
    }

    private static int remaining(Player player, String effect) {
        var state =
                player.getPersistentDataContainer().get(ACTIVE, PersistentDataType.TAG_CONTAINER);
        return state == null ? 0 : state.getOrDefault(key(effect), PersistentDataType.INTEGER, 0);
    }

    public void eat(Player player, Key dish) {
        var effects = rules.match(dish);
        if (effects.isEmpty()) return;
        var pdc = player.getPersistentDataContainer();
        var state =
                pdc.getOrDefault(
                        ACTIVE,
                        PersistentDataType.TAG_CONTAINER,
                        pdc.getAdapterContext().newPersistentDataContainer());
        boolean applied = false;
        for (var entry : effects.entrySet()) {
            if (!entry.getValue().rolls()) continue;
            applied = true;
            var id = key(entry.getKey());
            if (entry.getKey().equals("flatulence") && !state.has(id, PersistentDataType.INTEGER)) {
                pdc.set(ORIGIN, PersistentDataType.DOUBLE, player.getY());
                pdc.set(HEIGHT, PersistentDataType.INTEGER, 0);
            }
            state.set(
                    id,
                    PersistentDataType.INTEGER,
                    Math.max(
                            entry.getValue().ticks(),
                            state.getOrDefault(id, PersistentDataType.INTEGER, 0)));
        }
        if (!applied) return;
        pdc.set(ACTIVE, PersistentDataType.TAG_CONTAINER, state);
        resume(player);
    }

    private void resume(Player p) {
        if (!p.getPersistentDataContainer().has(ACTIVE) || !ticking.add(p.getUniqueId())) return;
        p.getScheduler()
                .runAtFixedRate(
                        plugin,
                        task -> {
                            var pdc = p.getPersistentDataContainer();
                            var state = pdc.get(ACTIVE, PersistentDataType.TAG_CONTAINER);
                            if (state == null || state.isEmpty()) {
                                pdc.remove(ACTIVE);
                                ticking.remove(p.getUniqueId());
                                task.cancel();
                                return;
                            }
                            for (var id : state.getKeys()) {
                                int count = state.getOrDefault(id, PersistentDataType.INTEGER, 0);
                                tick(p, id.getKey(), count);
                                if (count > 10)
                                    state.set(id, PersistentDataType.INTEGER, count - 10);
                                else {
                                    state.remove(id);
                                    if (id.getKey().equals("flatulence")) clearOrigin(p);
                                }
                            }
                            pdc.set(ACTIVE, PersistentDataType.TAG_CONTAINER, state);
                        },
                        () -> ticking.remove(p.getUniqueId()),
                        10,
                        10);
    }

    private static void clearOrigin(Player p) {
        p.getPersistentDataContainer().remove(ORIGIN);
        p.getPersistentDataContainer().remove(HEIGHT);
    }

    private static void reset(Player p) {
        p.getPersistentDataContainer().remove(ACTIVE);
        clearOrigin(p);
    }

    @EventHandler
    public void join(PlayerJoinEvent e) {
        resume(e.getPlayer());
    }

    @EventHandler
    public void died(PlayerDeathEvent e) {
        reset(e.getEntity());
    }

    @EventHandler
    public void dimension(PlayerChangedWorldEvent e) {
        if (remaining(e.getPlayer(), "flatulence") > 0) {
            e.getPlayer()
                    .getPersistentDataContainer()
                    .set(ORIGIN, PersistentDataType.DOUBLE, e.getPlayer().getY());
            e.getPlayer().getPersistentDataContainer().set(HEIGHT, PersistentDataType.INTEGER, 0);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void consumed(PlayerItemConsumeEvent e) {
        var id = CraftEngineItems.getCustomItemId(e.getItem());
        if (id == null) {
            if (e.getItem().getType() == Material.MILK_BUCKET) reset(e.getPlayer());
            id = Key.of(e.getItem().getType().getKey().toString());
        }
        if (MILK_TEA.equals(id)) {
            var player = e.getPlayer();
            for (var effect : player.getActivePotionEffects()) {
                if (effect.getType().getCategory().name().equals("HARMFUL")) {
                    player.removePotionEffect(effect.getType());
                }
            }
        }
        eat(e.getPlayer(), id);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void thrust(PlayerToggleSneakEvent e) {
        Player p = e.getPlayer();
        if (!e.isSneaking() || remaining(p, "flatulence") <= 0) return;
        p.setVelocity(p.getVelocity().add(new Vector(0, rules.flatulenceBoost(), 0)));
        p.getWorld()
                .spawnParticle(
                        Particle.CLOUD, p.getLocation().add(0, .25, 0), 10, .25, .25, .25, .1);
        p.getWorld().playSound(p.getLocation(), "minecraft:entity.player.burp", .8f, .8f);
    }

    private static void tick(Player p, String id, int left) {
        switch (id) {
            case "flatulence" -> {
                var data = p.getPersistentDataContainer();
                double start = data.getOrDefault(ORIGIN, PersistentDataType.DOUBLE, p.getY());
                if (start < -60) break;
                double climbed = p.getY() - start;
                int previous = data.getOrDefault(HEIGHT, PersistentDataType.INTEGER, 0);
                for (int threshold : TARGETS)
                    if (previous < threshold
                            && climbed >= threshold
                            && p.getY() <= Math.max(320, threshold + 200)) {
                        KaleidoscopeAdvancements.recordEvent(p, "nitrogen_" + threshold);
                        data.set(HEIGHT, PersistentDataType.INTEGER, threshold);
                    }
            }
            case "vigor" -> {
                if (p.isSprinting()) p.setExhaustion(0);
            }
            case "tundra_strider" -> {
                p.setFreezeTicks(0);
                Material ground = p.getLocation().subtract(0, .1, 0).getBlock().getType();
                if (ground.name().contains("ICE") || ground.name().contains("SNOW"))
                    p.addPotionEffect(
                            new PotionEffect(PotionEffectType.SPEED, 15, 0, true, false, false));
                if (p.getLocation().getBlock().getType() == Material.POWDER_SNOW
                        && !p.isSneaking()
                        && p.getVelocity().getY() < 0) p.setVelocity(p.getVelocity().setY(.12));
            }
            case "warmth" -> {
                if (left % 20 >= 10 || p.getHealth() >= p.getMaxHealth()) break;
                Block at = p.getLocation().getBlock();
                for (int x = -2; x <= 2; x++)
                    for (int z = -2; z <= 2; z++)
                        for (int y = -2; y <= 2; y++) {
                            Block b = at.getRelative(x, y, z);
                            if (!available(b)) continue;
                            if (b.getType() == Material.LAVA
                                    || b.getType() == Material.FIRE
                                    || b.getType() == Material.MAGMA_BLOCK
                                    || b.getBlockData() instanceof Lightable lit && lit.isLit()) {
                                p.heal(1);
                                return;
                            }
                        }
                if (p.getWorld().getEnvironment() == World.Environment.NETHER
                        && ThreadLocalRandom.current().nextInt(4) == 0) p.heal(.5);
            }
            case "mustard" -> {
                for (Creeper c :
                        p.getWorld().getNearbyEntitiesByType(Creeper.class, p.getLocation(), 6)) {
                    if (!Bukkit.isOwnedByCurrentRegion(c)) continue;
                    Vector away = c.getLocation().toVector().subtract(p.getLocation().toVector());
                    if (away.lengthSquared() < .01) continue;
                    var to = c.getLocation().add(away.normalize().multiply(4));
                    if (available(to.getBlock())) c.getPathfinder().moveTo(to, 1.2);
                }
            }
            default -> {}
        }
    }

    private static boolean available(Block b) {
        return b.getWorld().isChunkLoaded(b.getX() >> 4, b.getZ() >> 4)
                && Bukkit.isOwnedByCurrentRegion(b);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void damage(EntityDamageEvent e) {
        var shield = rules.shield();
        if (!shield.enabled() || !(e.getEntity() instanceof Player p)
                || remaining(p, "satiated_shield") == 0 || p.getFoodLevel() < shield.minimumFood()
                || shield.disabledByHunger() && p.hasPotionEffect(PotionEffectType.HUNGER)
                || e.getCause() == EntityDamageEvent.DamageCause.VOID
                || e.getCause() == EntityDamageEvent.DamageCause.KILL) return;
        double damage = e.getDamage();
        double reduced = Math.min(shield.maximumReduction(), damage * shield.reductionFraction());
        if (damage > shield.minimumDamage()) reduced = Math.min(reduced, damage - shield.minimumDamage());
        boolean weak = WEAK.contains(e.getDamageSource().getDamageType().getKey().getKey());
        double weakness = weak ? shield.weaknessMultiplier() : 1;
        if (!shield.absorbExcess() && shield.reductionFraction() > 0) {
            double available = p.getFoodLevel() * 4 / shield.reductionFraction() / weakness;
            reduced = Math.min(reduced, available);
        }
        double exhaustion = Math.round(reduced * shield.exhaustionPerDamage()) * weakness;
        p.setExhaustion((float) (p.getExhaustion() + exhaustion));
        e.setDamage(damage - reduced);
    }

    @EventHandler(ignoreCancelled = true)
    public void hinder(EntityDamageByEntityEvent e) {
        Object attacker = e.getDamager() instanceof Projectile shot ? shot.getShooter() : e.getDamager();
        if (attacker instanceof Player player
                && e.getEntity() instanceof LivingEntity target
                && remaining(player, "hinder") > 0)
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 1));
    }

    @EventHandler(ignoreCancelled = true)
    public void avoid(EntityTargetLivingEntityEvent e) {
        if (e.getTarget() instanceof Player p
                && (e.getEntity() instanceof Phantom && remaining(p, "sulfur") > 0
                        || e.getEntity() instanceof Creeper && remaining(p, "mustard") > 0))
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void dodge(ProjectileHitEvent e) {
        if (!(e.getHitEntity() instanceof Player p) || remaining(p, "projectile_dodge") <= 0)
            return;
        e.setCancelled(true);
        var data = p.getPersistentDataContainer();
        var state = data.get(ACTIVE, PersistentDataType.TAG_CONTAINER);
        int left = remaining(p, "projectile_dodge") - 200;
        if (left <= 0) state.remove(key("projectile_dodge"));
        else state.set(key("projectile_dodge"), PersistentDataType.INTEGER, left);
        data.set(ACTIVE, PersistentDataType.TAG_CONTAINER, state);
        var random = ThreadLocalRandom.current();
        for (int i = 0; i < 16; i++) {
            Location to =
                    p.getLocation()
                            .add(
                                    random.nextDouble(-3, 3),
                                    random.nextInt(-2, 3),
                                    random.nextDouble(-3, 3));
            Block feet = to.getBlock();
            if (!available(feet)
                    || !feet.isPassable()
                    || !feet.getRelative(0, 1, 0).isPassable()
                    || !feet.getRelative(0, -1, 0).getType().isSolid()) continue;
            p.teleportAsync(to);
            break;
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void preserve(EntityPotionEffectEvent e) {
        if (e.getEntity() instanceof Player p
                && e.getNewEffect() != null
                && remaining(p, "preservation") > 0
                && e.getCause() == EntityPotionEffectEvent.Cause.FOOD
                && e.getNewEffect().getType().getEffectCategory()
                        == PotionEffectType.Category.HARMFUL) e.setCancelled(true);
    }

    @EventHandler
    public void vitality(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        if (dead.getKiller() == null
                || remaining(dead.getKiller(), "vitality") == 0
                || !(dead instanceof Ageable age)
                || !age.isAdult()) return;
        EntityType type =
                dead instanceof Zombie && ThreadLocalRandom.current().nextInt(20) == 0
                        ? EntityType.VILLAGER
                        : dead.getType();
        dead.getWorld()
                .spawnEntity(
                        dead.getLocation(),
                        type,
                        CreatureSpawnEvent.SpawnReason.CUSTOM,
                        child -> {
                            if (child instanceof Ageable baby) baby.setBaby();
                        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void smelt(BlockDropItemEvent e) {
        String block = e.getBlockState().getType().name();
        if (remaining(e.getPlayer(), "instant_smelting") == 0
                || !(block.endsWith("_ORE") || block.equals("ANCIENT_DEBRIS"))) return;
        for (var drop : e.getItems()) {
            var stack = drop.getItemStack();
            for (var recipes = Bukkit.recipeIterator(); recipes.hasNext(); ) {
                if (!(recipes.next() instanceof FurnaceRecipe recipe)
                        || !recipe.getInputChoice().test(stack)) continue;
                if (stack.getAmount() == 1) drop.setItemStack(recipe.getResult());
                else {
                    drop.setItemStack(stack.asQuantity(stack.getAmount() - 1));
                    e.getPlayer()
                            .getScheduler()
                            .run(
                                    plugin,
                                    task ->
                                            drop.getWorld()
                                                    .dropItem(
                                                            drop.getLocation(), recipe.getResult()),
                                    null);
                }
                return;
            }
        }
    }
}
