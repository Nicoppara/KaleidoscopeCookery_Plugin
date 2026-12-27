package com.dirges.kaleidoscope.nether.consumption;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import com.dirges.kaleidoscope.nether.platform.NetherPlatform;
import com.dirges.kaleidoscope.nether.bootstrap.KaleidoscopeNetherPlugin;
import com.dirges.kaleidoscope.runtime.combat.ProjectileAttribution;
import com.dirges.kaleidoscope.runtime.compat.ItemComponentAccess;
import com.dirges.kaleidoscope.runtime.effect.EffectEntities;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.LingeringPotionSplashEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.projectiles.ProjectileSource;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PoisonPotionListener implements Listener, AutoCloseable {
    public static final String EFFECT = "kaleidoscope_nether:mysterious_poison";
    public static final String MARK = "mysterious_poison";
    private static final Set<String> POISON_IDS = Set.of(
            "kaleidoscope_nether:mysterious_poison_potion",
            "kaleidoscope_nether:mysterious_poison_splash_potion",
            "kaleidoscope_nether:mysterious_poison_lingering_potion",
            "kaleidoscope_nether:mysterious_poison_arrow"
    );
    private static final NamespacedKey CLOUD = new NamespacedKey("kaleidoscope_nether", "poison_cloud");
    private static final NamespacedKey CLOUD_PLAYER = new NamespacedKey("kaleidoscope_nether", "poison_cloud_player");

    private final KaleidoscopeNetherPlugin plugin;
    private final NetherPlatform platform;
    private final Set<UUID> activeClouds = ConcurrentHashMap.newKeySet();
    private NetherPlatform.ActiveHook hooks;
    private volatile boolean closed;

    public PoisonPotionListener(KaleidoscopeNetherPlugin plugin, NetherPlatform platform) {
        this.plugin = plugin;
        this.platform = platform;
    }

    public boolean hasActiveClouds() {
        return !this.activeClouds.isEmpty();
    }

    private void syncCloudHook() {
        NetherPlatform.ActiveHook active = this.hooks;
        if (active != null) {
            active.syncActive();
        }
    }

    private void trackCloud(UUID id) {
        if (this.activeClouds.add(id)) {
            syncCloudHook();
        }
    }

    private void untrackCloud(UUID id) {
        if (!this.activeClouds.isEmpty() && this.activeClouds.remove(id)) {
            syncCloudHook();
        }
    }

    public void start() {
        if (!this.closed && this.hooks == null) {
            this.hooks = this.platform.installPoisonCloudHooks(
                    getClass().getClassLoader(),
                    this::marked,
                    this::customTarget,
                    this::validateRecipient,
                    this::applyCloud,
                    this::hasActiveClouds
            );
        }
    }

    private boolean tagged(AreaEffectCloud cloud) {
        return !closed && Bukkit.isOwnedByCurrentRegion(cloud)
                && cloud.getPersistentDataContainer().has(CLOUD, PersistentDataType.BYTE);
    }

    private void observe(Entity entity) {
        if (entity instanceof AreaEffectCloud cloud && tagged(cloud)) trackCloud(cloud.getUniqueId());
    }

    @EventHandler
    public void cloudAdded(EntityAddToWorldEvent event) {
        observe(event.getEntity());
    }

    @EventHandler
    public void cloudsLoaded(EntitiesLoadEvent event) {
        event.getEntities().forEach(this::observe);
    }

    @EventHandler
    public void cloudRemoved(EntityRemoveFromWorldEvent event) {
        if (event.getEntity() instanceof AreaEffectCloud cloud) untrackCloud(cloud.getUniqueId());
    }

    private boolean eligible(LivingEntity target) {
        if (!Bukkit.isOwnedByCurrentRegion(target) || !target.isValid() || target.isDead()
                || (target instanceof Player player && player.getGameMode() == GameMode.SPECTATOR)) {
            return false;
        }
        return this.platform.isAffectedByPotions(target);
    }

    public static boolean isPoison(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (POISON_IDS.contains(Items.id(stack))) {
            return true;
        }
        Object contents = ItemComponentAccess.getJavaComponent(stack, DataComponentKeys.POTION_CONTENTS);
        return contents instanceof Map<?, ?> map && MARK.equals(map.get("custom_name"));
    }

    public void consumed(LivingEntity actor, ItemStack stack) {
        if (stack.getType() == Material.POTION && isPoison(stack)) {
            this.plugin.effects().apply(actor, EFFECT, NetherEffectRules.POISON_DURATION, 0);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void arrow(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof AbstractArrow arrow
                && Bukkit.isOwnedByCurrentRegion(arrow)
                && isPoison(arrow.getItemStack())
                && event.getEntity() instanceof LivingEntity target) {
            this.plugin.effects().arrowPoison(target);
        }
    }

    private ThrownPotion markedSplash(PotionSplashEvent event) {
        // 26.3 emits WaterBottleSplashEvent subclass before making a lingering cloud; check by class name for 1.21.1 compat.
        if (this.closed || event.getClass().getName().endsWith(".WaterBottleSplashEvent")) {
            return null;
        }
        ThrownPotion potion = event.getPotion();
        if (!Bukkit.isOwnedByCurrentRegion(potion)) {
            return null;
        }
        ItemStack item = potion.getItem();
        return item.getType() == Material.SPLASH_POTION && isPoison(item) ? potion : null;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void prepareSplash(PotionSplashEvent event) {
        ThrownPotion potion = markedSplash(event);
        if (potion == null) {
            return;
        }
        Location origin = potion.getLocation();
        var hit = event.getHitEntity();
        // Remove stale entries first. Bukkit removes a target on zero intensity.
        for (var offered : List.copyOf(event.getAffectedEntities())) event.setIntensity(offered, 0);
        var bounds = potion.getBoundingBox().expand(4, 2, 4);
        for (var target : EffectEntities.nearbyOwned(potion, bounds, LivingEntity.class)) {
            if (!eligible(target)) continue;
            double x = target.getX() - origin.getX();
            double y = target.getY() - origin.getY();
            double z = target.getZ() - origin.getZ();
            double strength = NetherEffectRules.poisonSplashIntensity(x*x + y*y + z*z, target.equals(hit));
            if (strength > 0) event.setIntensity(target, strength);
        }
    }

    // A live shooter takes precedence over launch metadata, including a redirected projectile.
    private static boolean allowed(LivingEntity target, Entity carrier, Object shooter) {
        if (!(target instanceof Player player) || player.getWorld().getPVP()) return true;
        if (shooter instanceof Player owner) {
            return Bukkit.isOwnedByCurrentRegion(owner) && player.getUniqueId().equals(owner.getUniqueId());
        }
        if (shooter != null) return true;
        String saved = carrier.getPersistentDataContainer().get(CLOUD_PLAYER, PersistentDataType.STRING);
        return saved == null || player.getUniqueId().toString().equals(saved);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void splash(PotionSplashEvent event) {
        ThrownPotion potion = markedSplash(event);
        if (potion == null) {
            return;
        }
        LivingEntity source = ProjectileAttribution.owner(potion);
        for (LivingEntity target : event.getAffectedEntities()) {
            if (!eligible(target) || target.getWorld() != potion.getWorld() || !allowed(target, potion, source)) {
                continue;
            }
            int ticks = NetherEffectRules.poisonSplashTicks(event.getIntensity(target));
            if (ticks > 0) {
                this.plugin.effects().apply(target, EFFECT, ticks, 0);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void rememberCloudShooter(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof ThrownPotion potion)
                || !Bukkit.isOwnedByCurrentRegion(potion)
                || (potion.getItem().getType() != Material.LINGERING_POTION && potion.getItem().getType() != Material.SPLASH_POTION)
                || !isPoison(potion.getItem())) {
            return;
        }
        if (potion.getShooter() instanceof Player player) {
            potion.getPersistentDataContainer().set(CLOUD_PLAYER, PersistentDataType.STRING, player.getUniqueId().toString());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void lingering(LingeringPotionSplashEvent event) {
        ThrownPotion potion = event.getEntity();
        if (!isPoison(potion.getItem())) {
            return;
        }
        AreaEffectCloud cloud = event.getAreaEffectCloud();
        Object owner = ProjectileAttribution.nativeOwner(potion);
        if (owner != null && cloud.getSource() == null) {
            this.platform.setCloudOwner(cloud, owner);
        }
        event.allowsEmptyCreation(true);
        cloud.getPersistentDataContainer().set(CLOUD, PersistentDataType.BYTE, (byte) 1);
        // Only register on entity addition. Another listener may still cancel creation.
        ProjectileSource source = cloud.getSource();
        if (source == null && owner != null && EntityProxy.INSTANCE.getBukkitEntity(owner) instanceof LivingEntity actor) {
            source = actor;
        }
        String playerId = source instanceof Player player
                ? player.getUniqueId().toString()
                : (source == null ? potion.getPersistentDataContainer().get(CLOUD_PLAYER, PersistentDataType.STRING) : null);
        if (playerId != null) {
            cloud.getPersistentDataContainer().set(CLOUD_PLAYER, PersistentDataType.STRING, playerId);
        }
        cloud.setColor(Color.fromRGB(9055202));
    }

    private boolean marked(Object raw) {
        return activeClouds.contains(EntityProxy.INSTANCE.getUUID(raw))
                && EntityProxy.INSTANCE.getBukkitEntity(raw) instanceof AreaEffectCloud cloud && tagged(cloud);
    }

    // Recheck after the Bukkit event. Its listeners may move or remove either entity.
    private LivingEntity recipient(Object rawCloud, Object rawTarget, List<?> nativeEffects) {
        if (!(EntityProxy.INSTANCE.getBukkitEntity(rawCloud) instanceof AreaEffectCloud cloud)
                || !tagged(cloud) || !cloud.isValid()
                || !(EntityProxy.INSTANCE.getBukkitEntity(rawTarget) instanceof LivingEntity target)
                || !eligible(target) || target.getWorld() != cloud.getWorld()) {
            return null;
        }
        if (allowed(target, cloud, cloud.getSource())) return target;
        // A native effect can still be eligible when custom poison is blocked by PvP.
        if (nativeEffects != null) {
            for (Object effect : nativeEffects) {
                if (this.platform.canReceiveEffect(rawTarget, effect)) return target;
            }
        }
        return null;
    }

    private boolean customTarget(Object cloud, Object target) {
        return recipient(cloud, target, null) != null;
    }

    private boolean validateRecipient(Object[] args) {
        return recipient(args[0], args[1], (List<?>) args[2]) != null;
    }

    private void applyCloud(Object cloud, Object rawTarget) {
        LivingEntity target = recipient(cloud, rawTarget, null);
        if (target != null) this.plugin.effects().apply(target, EFFECT, NetherEffectRules.POISON_DURATION / 4, 0);
    }

    @Override
    public void close() {
        this.closed = true;
        this.activeClouds.clear();
        try {
            if (this.hooks != null) {
                this.hooks.close();
            }
        } catch (Exception error) {
            throw new IllegalStateException("Cannot close poison cloud hooks", error);
        } finally {
            HandlerList.unregisterAll(this);
        }
    }
}
