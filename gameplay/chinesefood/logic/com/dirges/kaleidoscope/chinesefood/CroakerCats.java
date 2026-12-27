package com.dirges.kaleidoscope.chinesefood;

import com.destroystokyo.paper.entity.ai.Goal;
import com.destroystokyo.paper.entity.ai.GoalKey;
import com.destroystokyo.paper.entity.ai.GoalType;
import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.LoadedEntityScanner;
import com.dirges.kaleidoscope.runtime.util.ProtectionAccess;
import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.kaleidoscope.lib.api.protection.ProtectionService;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Cat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityEnterLoveModeEvent;
import org.bukkit.event.entity.EntityTameEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;

/** Cat interactions use the player's actual hand and only run on the entity's owning region. */
final class CroakerCats implements Listener, AutoCloseable {
    private static final GoalKey<Cat> KEY = GoalKey.of(Cat.class,
            new NamespacedKey("kaleidoscope_chinesefood", "tempt_with_croaker"));
    private final Map<UUID, Tempt> active = new ConcurrentHashMap<>();
    private final ModulePlugin plugin;
    private volatile boolean closed;

    CroakerCats(ModulePlugin plugin) {
        this.plugin = plugin;
        LoadedEntityScanner.scan(plugin, this::attach);
    }

    private static boolean fish(ItemStack stack) {
        return stack != null && !stack.isEmpty() && YellowCroaker.FISH.equals(Items.id(stack));
    }

    @EventHandler(priority=EventPriority.HIGH, ignoreCancelled=true)
    public void feed(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Cat cat) || closed || !Bukkit.isOwnedByCurrentRegion(cat)) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR || !Bukkit.isOwnedByCurrentRegion(player)) return;
        var hand = player.getInventory().getItem(event.getHand());
        if (!fish(hand)) return;
        if (!ProtectionAccess.instance().test(player, ProtectionService.Action.INTERACT_ENTITY, cat.getLocation())) {
            event.setCancelled(true);
            return;
        }
        if (cat.isTamed() && !player.getUniqueId().equals(cat.getOwnerUniqueId())) return;
        if (!cat.isTamed()) {
            boolean tame = ThreadLocalRandom.current().nextFloat() < 0.85f;
            if (tame && !new EntityTameEvent(cat, player).callEvent()) {
                event.setCancelled(true);
                return;
            }
            if (!take(event, cat, hand)) return;
            if (tame) {
                cat.setOwner(player);
                cat.setSitting(true);
            }
            cat.setRemoveWhenFarAway(false);
            cat.getWorld().spawnParticle(tame ? Particle.HEART : Particle.SMOKE, cat.getLocation().add(0, .5, 0), 7, .3, .2, .3, .02);
        } else if (cat.getHealth() < cat.getMaxHealth()) {
            if (take(event, cat, hand)) cat.heal(4);
        } else if (cat.isAdult() && cat.canBreed() && !cat.isLoveMode()) {
            var love = new EntityEnterLoveModeEvent(cat, player, 600);
            if (!love.callEvent()) { event.setCancelled(true); return; }
            if (!take(event, cat, hand)) return;
            cat.setBreedCause(player.getUniqueId());
            cat.setLoveModeTicks(love.getTicksInLove());
        } else if (!cat.isAdult()) {
            if (!take(event, cat, hand)) return;
            cat.setAge(Math.min(0, cat.getAge() + (int)(-cat.getAge() / 20 * .3f) * 20));
            if (!cat.isAdult()) cat.setSitting(!cat.isSitting());
        }
    }

    private boolean take(PlayerInteractEntityEvent event, Cat cat, ItemStack original) {
        event.setCancelled(true);
        var player = event.getPlayer();
        var inventory = player.getInventory();
        if (closed || !cat.isValid() || !original.equals(inventory.getItem(event.getHand()))) return false;
        if (player.getGameMode() != GameMode.CREATIVE)
            inventory.setItem(event.getHand(), original.asQuantity(original.getAmount() - 1));
        cat.getWorld().playSound(cat.getLocation(), Sound.ENTITY_CAT_EAT, 1, 1);
        return true;
    }

    @EventHandler public void add(EntityAddToWorldEvent event) { attach(event.getEntity()); }
    @EventHandler public void remove(EntityRemoveFromWorldEvent event) {
        if (event.getEntity() instanceof Cat cat) detach(cat);
    }
    private void attach(Entity entity) {
        if (closed || !(entity instanceof Cat cat) || cat.isTamed() || !Bukkit.isOwnedByCurrentRegion(cat)) return;
        var api = Bukkit.getMobGoals();
        if (api.getGoal(cat, KEY) != null) return;
        var goal = new Tempt(cat);
        api.addGoal(cat, 4, goal);
        active.put(cat.getUniqueId(), goal);
    }
    private void detach(Cat cat) {
        var goal = active.get(cat.getUniqueId());
        if (goal != null && goal.cat == cat && active.remove(cat.getUniqueId(), goal))
            Bukkit.getMobGoals().removeGoal(cat, goal);
    }

    @Override public void close() {
        closed = true;
        var owner = ModulePlugin.find("CraftEngine");
        for (var goal : active.values()) {
            var cat = goal.cat;
            if (Bukkit.isOwnedByCurrentRegion(cat)) detach(cat);
            else if (owner != null && owner.isEnabled())
                ModuleTasks.entity(cat).run(owner, task -> detach(cat), () -> active.remove(cat.getUniqueId(), goal));
        }
    }

    private final class Tempt implements Goal<Cat> {
        private final Cat cat;
        private UUID bored;
        private Player target;
        private int cooldown;
        Tempt(Cat cat) { this.cat = cat; }
        public GoalKey<Cat> getKey() { return KEY; }
        public EnumSet<GoalType> getTypes() { return EnumSet.of(GoalType.MOVE, GoalType.LOOK); }
        private boolean valid(Player player) {
            if (player == null || !Bukkit.isOwnedByCurrentRegion(player) || !player.isValid()
                    || player.getWorld() != cat.getWorld() || player.getGameMode() == GameMode.SPECTATOR) return false;
            var items = player.getInventory();
            return fish(items.getItemInMainHand()) || fish(items.getItemInOffHand());
        }
        public boolean shouldActivate() {
            if (closed || cat.isTamed() || cat.getTicksLived() < cooldown) return false;
            cooldown = cat.getTicksLived() + 10;
            var random = ThreadLocalRandom.current();
            if (bored != null && random.nextInt(50) == 0) bored = null;
            var here = cat.getLocation();
            double best = 100;
            target = null;
            for (var player : cat.getWorld().getNearbyPlayers(here, 10)) {
                if (player.getUniqueId().equals(bored) || !valid(player)) continue;
                double distance = here.distanceSquared(player.getLocation());
                if (distance <= best) { best = distance; target = player; }
            }
            return target != null;
        }
        public boolean shouldStayActive() {
            return !closed && !cat.isTamed() && valid(target) && !target.getUniqueId().equals(bored)
                    && cat.getLocation().distanceSquared(target.getLocation()) <= 100;
        }
        public void tick() {
            if (!valid(target)) return;
            if (ThreadLocalRandom.current().nextInt(300) == 0) bored = target.getUniqueId();
            cat.lookAt(target);
            if (cat.getLocation().distanceSquared(target.getLocation()) < 6.25) cat.getPathfinder().stopPathfinding();
            else if (cat.getTicksLived() % 5 == 0) cat.getPathfinder().moveTo(target, .6);
        }
        public void stop() {
            cat.getPathfinder().stopPathfinding();
            target = null;
            cooldown = cat.getTicksLived() + 100;
        }
    }
}
