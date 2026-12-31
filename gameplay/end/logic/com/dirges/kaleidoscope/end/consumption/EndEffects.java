package com.dirges.kaleidoscope.end.consumption;

import com.dirges.kaleidoscope.runtime.compat.CraftEnginePackets;
import net.kaleidoscope.lib.api.client.ClientProtocol;

import com.destroystokyo.paper.event.entity.EndermanAttackPlayerEvent;
import com.dirges.kaleidoscope.end.platform.EndPlatform;
import com.dirges.kaleidoscope.end.bootstrap.KaleidoscopeEndPlugin;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import com.dirges.kaleidoscope.runtime.combat.ProjectileAttribution;
import com.dirges.kaleidoscope.runtime.effect.EffectDisposition;
import com.dirges.kaleidoscope.runtime.effect.LivingEffects;
import com.dirges.kaleidoscope.runtime.compat.InputCompat;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.advancement.Advancement;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageEvent;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.entity.data.BaseEntityData;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSetEntityDataPacketProxy;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class EndEffects extends LivingEffects implements AutoCloseable {
    public static final String VOID = "kaleidoscope_end:void_erosion";
    public static final String MINT = "kaleidoscope_end:mint";
    public static final String DREAM = "kaleidoscope_end:dream";
    private static final Set<String> IDS = Set.of(VOID, MINT, DREAM);

    private final EndPlatform platform;
    private final Set<UUID> voidUsers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> dreamPlayers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> flightStarts = ConcurrentHashMap.newKeySet();
    private volatile Runnable dreamSync;
    private final VoidCombatSettings combat;

    public EndEffects(KaleidoscopeEndPlugin plugin, EndPlatform platform, VoidCombatSettings combat) {
        super(plugin);
        this.platform = platform;
        this.combat = combat;
    }

    @Override
    public void start() {
        try {
            super.start();
        } catch (RuntimeException | Error failure) {
            throw failure;
        }
    }

    public void onDreamUsersChanged(Runnable sync) {
        this.dreamSync = sync;
        if (sync != null) {
            sync.run();
        }
    }

    private void syncDreamHook() {
        Runnable sync = this.dreamSync;
        if (sync != null) {
            sync.run();
        }
    }

    @Override
    public void close() {
        this.voidUsers.clear();
        this.dreamPlayers.clear();
        this.flightStarts.clear();
        syncDreamHook();
        this.dreamSync = null;
        super.close();
    }

    @Override
    protected Set<String> supported() {
        return IDS;
    }

    public EffectDisposition effectCategory(String id) {
        return IDS.contains(id) ? EffectDisposition.BENEFICIAL : EffectDisposition.NEUTRAL;
    }

    @Override
    protected int effectColor(String id) {
        return switch (id) {
            case DREAM -> 16777215;
            case VOID -> 4915330;
            case MINT -> 14315734;
            default -> -1;
        };
    }

    @Override
    protected boolean curable(String id) {
        return !VOID.equals(id);
    }

    @Override
    protected void tick(LivingEntity actor, int tick) {
        if (has(actor, DREAM)) {
            actor.setFallDistance(1);
            if (actor instanceof Player player && canAirSwim(player)) {
                boolean clientPrediction = ClientProtocol.supports(player.getListeningPluginChannels(), "kaleidoscope:dream_motion_v1");
                boolean flight = player.isSprinting() || InputCompat.currentInput(player).sprint();
                // Clients without the mod need a client-visible Elytra so vanilla keeps
                // FALL_FLYING instead of clearing it on the next tick.
                if (!clientPrediction) {
                    player.setPose(flight ? Pose.FALL_FLYING : Pose.STANDING, true);
                    syncSwimmingMetadata(player, flight);
                } else {
                    player.setSwimming(flight);
                    player.setPose(flight ? Pose.SWIMMING : Pose.STANDING, true);
                }
                if (tick % 10 == 0) {
                    switch (NativeGameplay.bridge().revision()) {
                        case "v26_2_R1", "v26_3", "v26_4" -> DreamFlight.resetCounter(player);
                    }
                }
                if (!flight) {
                    this.flightStarts.remove(player.getUniqueId());
                } else if (this.flightStarts.add(player.getUniqueId())) {
                    primeAirMotion(player);
                }
                // Pure clients need a small server-side look-vector lift.
                if (!clientPrediction && flight) {
                    assistAirMotion(player);
                }

            }
        }
    }

    private static void primeAirMotion(Player player) {
        var direction = player.getLocation().getDirection().normalize();
        double speed = .35;
        player.setVelocity(new org.bukkit.util.Vector(
                direction.getX() * speed, direction.getY() * speed, direction.getZ() * speed));
    }

    private static void assistAirMotion(Player player) {
        var motion = NativeGameplay.bridge().knownMovement(player);
        var direction = player.getLocation().getDirection();
        double x = motion.getX();
        double z = motion.getZ();
        double horizontal = Math.sqrt(x * x + z * z);
        double maxHorizontal = 1.2;
        double targetSpeed = Math.max(.35, Math.min(maxHorizontal, horizontal));
        double targetX = direction.getX() * targetSpeed;
        double targetZ = direction.getZ() * targetSpeed;
        x = x * .82 + targetX * .18;
        z = z * .82 + targetZ * .18;
        horizontal = Math.sqrt(x * x + z * z);
        if (horizontal > maxHorizontal) {
            double scale = maxHorizontal / horizontal;
            x *= scale;
            z *= scale;
        }
        double lookY = direction.getY();
        // Use a symmetric direct vertical speed. Do not carry client Elytra
        // dive momentum into the next tick.
        double verticalSpeed = lookY < 0 ? .27 : .35;
        double y = Math.max(-verticalSpeed, Math.min(verticalSpeed, lookY * verticalSpeed));
        if (Math.abs(lookY) < .12) y = 0;
        if (player.isOnGround() && y < 0) y = 0;
        player.setVelocity(new org.bukkit.util.Vector(x, y, z));
    }

    private static void syncSwimmingMetadata(Player player, boolean swimming) {
        var adapter = BukkitAdaptor.adapt(player);
        if (adapter == null || !player.isOnline()) return;
        Object raw = adapter.minecraftEntity();
        if (raw == null) return;
        byte flags = 0;
        for (int bit = 0; bit < 8; bit++) {
            if (EntityProxy.INSTANCE.getSharedFlag(raw, bit)) flags |= (byte) (1 << bit);
        }
        flags = swimming ? (byte) (flags | 0x90) : (byte) (flags & ~0x90);
        var values = new java.util.ArrayList<Object>();
        BaseEntityData.SharedFlags.addEntityData(flags, values);
        var packet = ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(player.getEntityId(), values);
        CraftEnginePackets.send(adapter, packet);
        for (Player viewer : player.getTrackedBy()) {
            if (viewer.isOnline()) CraftEnginePackets.send(BukkitAdaptor.adapt(viewer), packet);
        }
    }

    public static boolean canAirSwim(Player player) {
        return !player.isFlying() && !player.isGliding() && !player.isInsideVehicle()
                && !player.isInWater() && !player.isInLava() && player.getGameMode() != org.bukkit.GameMode.SPECTATOR;
    }

    // Vanilla clients discard the swimming flag in air. Preserve actual horizontal motion
    // when sending vertical corrections, since Bukkit velocity can be stale for players.
    @Override
    protected void changed(LivingEntity actor) {
        if (has(actor, VOID)) {
            this.voidUsers.add(actor.getUniqueId());
        } else {
            this.voidUsers.remove(actor.getUniqueId());
        }
        if (actor instanceof Player && has(actor, DREAM)) {
            this.dreamPlayers.add(actor.getUniqueId());
        } else {
            this.dreamPlayers.remove(actor.getUniqueId());
        }
        syncDreamHook();
        if (actor instanceof Player player && Bukkit.isOwnedByCurrentRegion(player)) {
            if (has(actor, DREAM)) {
                award(player, "dream");
            }
            if (has(actor, VOID)) {
                award(player, "void_erosion");
            }
        }
    }

    private void award(Player player, String name) {
        var api = plugin.context().advancements();
        if (api.available()) api.awardCriterion(player, "kaleidoscope_end:" + name, name);
    }

    @Override
    protected void departed(LivingEntity actor) {
        this.voidUsers.remove(actor.getUniqueId());
        this.dreamPlayers.remove(actor.getUniqueId());
        this.flightStarts.remove(actor.getUniqueId());
        if (actor instanceof Player player && Bukkit.isOwnedByCurrentRegion(player)) {
            player.setPose(Pose.STANDING, true);
            syncSwimmingMetadata(player, false);
        }
        syncDreamHook();
    }

    public boolean dreamNeeded() {
        return !this.dreamPlayers.isEmpty();
    }

    public boolean dreamActive(UUID actor) {
        return this.dreamPlayers.contains(actor);
    }

    public Set<UUID> dreamPlayers() {
        return this.dreamPlayers;
    }

    private static boolean roll(double chance) {
        return chance >= 1 || (chance > 0 && ThreadLocalRandom.current().nextDouble() < chance);
    }

    // Roll once per hit, even when Bukkit recalculates damage modifiers multiple times.
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void penetrate(EntityDamageEvent event) {
        if (voidUsers.isEmpty() || !(event.getEntity() instanceof LivingEntity victim)
                || forcedDamage(event) || !(event.getDamage() > 0)) return;
        LivingEntity attacker = ProjectileAttribution.attacker(event.getDamageSource());
        if (attacker == null || !voidUsers.contains(attacker.getUniqueId()) || !roll(combat.current().bypassChance())) return;
        for (var modifier : PENETRATION) {
            if (event.isApplicable(modifier) && event.getDamage(modifier) < 0) event.setDamage(modifier, 0);
        }
        if (event.isApplicable(DamageModifier.ABSORPTION)) {
            double before = event.getFinalDamage() - event.getDamage(DamageModifier.ABSORPTION);
            event.setDamage(DamageModifier.ABSORPTION, -Math.min(victim.getAbsorptionAmount(), Math.max(0, before)));
        }
    }

    @SuppressWarnings("deprecation")
    private static final DamageModifier[] PENETRATION = {DamageModifier.ARMOR, DamageModifier.RESISTANCE, DamageModifier.MAGIC};

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void stare(EndermanAttackPlayerEvent event) {
        if (has(event.getPlayer().getUniqueId(), MINT)) {
            event.setCancelled(true);
        }
    }

    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void damage(EntityDamageEvent event) {
        if (forcedDamage(event)) return;
        if (!(event.getEntity() instanceof LivingEntity target)) return;
        if (has(target, DREAM) && platform.isFallDamage(event.getDamageSource())) {
            event.setCancelled(true);
            return;
        }
        var rules = combat.current();
        if (has(target, MINT)) reduceDamage(event, target, rules.mintMultiplier());
        if (!has(target, VOID)) return;
        double health = target.getHealth();
        double damage = event.getFinalDamage();
        if (health <= 0 || !(damage >= health) || !roll(rules.survivalChance())) return;
        // Keep the original damage pipeline for all other hits, including direct health writes.
        event.setCancelled(true);
        if (health > 1) target.setHealth(1);
        if (rules.consumeOnSave()) remove(target, VOID);
    }

    @SuppressWarnings("deprecation")
    private static void reduceDamage(EntityDamageEvent event, LivingEntity target, double multiplier) {
        boolean hasAbsorption = event.isApplicable(EntityDamageEvent.DamageModifier.ABSORPTION);
        double before = event.getFinalDamage() - (hasAbsorption ? event.getDamage(EntityDamageEvent.DamageModifier.ABSORPTION) : 0.0);
        if (!Double.isFinite(before) || before < 0.0) {
            return;
        }
        EndEffectRules.PreDamage after = EndEffectRules.mint(before, target.getAbsorptionAmount(), multiplier);
        EntityDamageEvent.DamageModifier modifier = event.isApplicable(EntityDamageEvent.DamageModifier.MAGIC)
                ? EntityDamageEvent.DamageModifier.MAGIC
                : EntityDamageEvent.DamageModifier.BASE;
        event.setDamage(modifier, event.getDamage(modifier) + after.reduced() - before);
        if (hasAbsorption) {
            event.setDamage(EntityDamageEvent.DamageModifier.ABSORPTION, -after.absorbed());
        }
    }

    private static boolean forcedDamage(EntityDamageEvent event) {
        var type = event.getDamageSource().getDamageType();
        return type.equals(org.bukkit.damage.DamageType.GENERIC_KILL)
                || type.equals(org.bukkit.damage.DamageType.OUT_OF_WORLD);
    }
}
