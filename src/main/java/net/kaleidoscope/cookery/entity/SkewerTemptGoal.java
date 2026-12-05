package net.kaleidoscope.cookery.entity;

import com.destroystokyo.paper.entity.ai.Goal;
import com.destroystokyo.paper.entity.ai.GoalKey;
import com.destroystokyo.paper.entity.ai.GoalType;
import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import net.kaleidoscope.cookery.item.FruitSkewer;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.EnumSet;

public final class SkewerTemptGoal implements Goal<Mob> {
    private static final int RANGE = 10;
    private final Mob mob;
    private final GoalKey<Mob> key;
    private Player target;
    private int nextSearch;
    private int nextPath;

    private SkewerTemptGoal(Mob mob, GoalKey<Mob> key) {
        this.mob = mob;
        this.key = key;
    }

    public static Listener listener(Plugin plugin) {
        GoalKey<Mob> key = GoalKey.of(Mob.class, new NamespacedKey(plugin, "follow_candied_skewer"));
        return new Listener() {
            @EventHandler
            public void onEntityLoad(EntityAddToWorldEvent event) {
                if (!(event.getEntity() instanceof Mob mob)) return;
                switch (mob.getType()) {
                    case BEE, CHICKEN, FOX, ENDERMAN -> {
                        if (!Bukkit.getMobGoals().hasGoal(mob, key)) {
                            Bukkit.getMobGoals().addGoal(mob, 3, new SkewerTemptGoal(mob, key));
                        }
                    }
                    default -> { }
                }
            }
        };
    }

    @Override
    public boolean shouldActivate() {
        if (mob.getTicksLived() < nextSearch || mob.getTarget() != null) return false;
        nextSearch = mob.getTicksLived() + 10;
        Location origin = mob.getLocation();
        double nearest = RANGE * RANGE;
        target = null;
        for (Player player : mob.getWorld().getNearbyPlayers(origin, RANGE)) {
            if (!isLuring(player)) continue;
            double distance = player.getLocation().distanceSquared(origin);
            if (distance <= nearest) {
                target = player;
                nearest = distance;
            }
        }
        return target != null;
    }

    @Override
    public boolean shouldStayActive() {
        return target != null && isLuring(target) && mob.getTarget() == null
                && mob.getLocation().distanceSquared(target.getLocation()) <= RANGE * RANGE;
    }

    private boolean isLuring(Player player) {
        if (!Bukkit.isOwnedByCurrentRegion(player) || !player.isValid() || player.getWorld() != mob.getWorld()
                || player.getGameMode() == GameMode.SPECTATOR) return false;
        return matches(player.getInventory().getItemInMainHand()) || matches(player.getInventory().getItemInOffHand());
    }

    private boolean matches(ItemStack held) {
        return !held.getType().isAir() && FruitSkewer.attracts(CraftEngineItems.getCustomItemId(held), mob.getType());
    }

    @Override
    public void tick() {
        if (target == null || !Bukkit.isOwnedByCurrentRegion(target) || target.getWorld() != mob.getWorld()) return;
        mob.lookAt(target);
        if (mob.getTicksLived() < nextPath) return;
        nextPath = mob.getTicksLived() + 5;
        if (mob.getLocation().distanceSquared(target.getLocation()) < 2.5 * 2.5) {
            mob.getPathfinder().stopPathfinding();
        } else {
            mob.getPathfinder().moveTo(target, mob.getType() == EntityType.BEE ? 1.25 : 1.0);
        }
    }

    @Override
    public void stop() {
        target = null;
        mob.getPathfinder().stopPathfinding();
    }

    @Override
    public GoalKey<Mob> getKey() {
        return key;
    }

    @Override
    public EnumSet<GoalType> getTypes() {
        return EnumSet.of(GoalType.MOVE, GoalType.LOOK);
    }
}
