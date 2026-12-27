package com.dirges.kaleidoscope.runtime.effect;

import com.destroystokyo.paper.entity.Pathfinder;
import com.destroystokyo.paper.entity.ai.*;
import org.bukkit.*;
import org.bukkit.entity.Creeper;
import org.bukkit.util.Vector;
import java.util.EnumSet;
import java.util.concurrent.ThreadLocalRandom;

final class MustardAvoidGoal implements Goal<Creeper> {
    static final GoalKey<Creeper> KEY = GoalKey.of(Creeper.class, new NamespacedKey("kaleidoscope_addons", "avoid_mustard"));
    private final Creeper creeper;
    private final java.lang.ref.WeakReference<CookeryEffects> effects;
    private CookeryEffects.Position target;
    private Pathfinder.PathResult path;

    MustardAvoidGoal(Creeper creeper, CookeryEffects effects) { this.creeper = creeper; this.effects = new java.lang.ref.WeakReference<>(effects); }
    boolean available(){var current=effects.get();return current!=null&&current.running();}
    Creeper actor(){return creeper;}
    public GoalKey<Creeper> getKey() { return KEY; }
    public EnumSet<GoalType> getTypes() { return EnumSet.of(GoalType.MOVE); }

    public boolean shouldActivate() {
        var current=effects.get();if (current==null||!current.running()) return false;
        Location position = creeper.getLocation();
        target = current.mustardPositions().stream().filter(candidate -> candidate.world().equals(position.getWorld().getUID()))
                .filter(candidate -> distanceSquared(position, candidate) <= 36)
                .min(java.util.Comparator.comparingDouble(candidate -> distanceSquared(position, candidate))).orElse(null);
        if (target == null) return false;
        Vector away = position.toVector().subtract(new Vector(target.x(), target.y(), target.z())).setY(0);
        if (away.lengthSquared() < 0.001) away = new Vector(1, 0, 0);
        away.normalize();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int attempt = 0; attempt < 10; attempt++) {
            Location destination = position.clone().add(away.clone().multiply(random.nextDouble(8, 17))).add(random.nextDouble(-3, 3), random.nextInt(-7, 8), random.nextDouble(-3, 3));
            if (!Bukkit.isOwnedByCurrentRegion(destination) || !destination.getWorld().isChunkLoaded(destination.getBlockX() >> 4, destination.getBlockZ() >> 4)) continue;
            if (distanceSquared(destination, target) <= distanceSquared(position, target)) continue;
            path = creeper.getPathfinder().findPath(destination);
            if (path != null) return true;
        }
        return false;
    }

    public boolean shouldStayActive() { return available() && creeper.getPathfinder().hasPath(); }
    public void start() { creeper.getPathfinder().moveTo(path, 1); }
    public void stop() { creeper.getPathfinder().stopPathfinding(); path = null; target = null; }
    public void tick() {
        if (target != null && path != null) creeper.getPathfinder().moveTo(path, distanceSquared(creeper.getLocation(), target) < 49 ? 1.2 : 1);
    }

    private static double distanceSquared(Location position, CookeryEffects.Position target) {
        double x = position.getX() - target.x(), y = position.getY() - target.y(), z = position.getZ() - target.z();
        return x * x + y * y + z * z;
    }
}
