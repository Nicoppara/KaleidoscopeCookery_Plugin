package com.dirges.kaleidoscope.tavern.serving;

import net.kaleidoscope.lib.api.protection.ProtectionService;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import com.dirges.kaleidoscope.runtime.effect.EffectProfiles.Effect;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.entity.LivingEntity;
import org.bukkit.projectiles.ProjectileSource;
import java.util.UUID;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Consumer;

public final class TavernProtection {
    private TavernProtection() {}
    private record Splash(LivingEntity target, ProjectileSource shooter) {}
    private static final ThreadLocal<Splash> SPLASH = new ThreadLocal<>();

    /** A native explosion names its victim as source. Keep the shooter's claim restrictions as well. */
    public static ProjectileSource initiator(LivingEntity target) {
        var splash = SPLASH.get();
        return splash != null && splash.target == target ? splash.shooter : target;
    }

    public static void applySplash(ProjectileSource shooter, Location impact, LivingEntity target,
                                   List<Effect> effects, Consumer<List<Effect>> apply) {
        if (!Bukkit.isOwnedByCurrentRegion(target) || !target.isValid()) return;
        if (effects.stream().noneMatch(effect -> terrainAction(effect) != null)) {
            apply.accept(effects);
            return;
        }
        Location at = target.getLocation();
        var permitted = effects.stream().filter(effect -> {
            Action action = terrainAction(effect);
            return action == null || (target.getWorld() == impact.getWorld() && allowed(shooter, action, impact) && allowed(shooter, action, at)
                    && allowed(target, action, at));
        }).toList();
        if (permitted.isEmpty()) return;
        var previous = SPLASH.get();
        SPLASH.set(new Splash(target, shooter));
        try {
            apply.accept(permitted);
        } finally {
            if (previous == null) SPLASH.remove();
            else SPLASH.set(previous);
        }
    }

    public static boolean allowed(ProjectileSource actor, Location target) {
        return allowed(actor, Action.IGNITE, target);
    }

    public static boolean allowed(ProjectileSource actor, Action action, Location target) {
        var service=Bukkit.getServicesManager().load(ProtectionService.class);
        return allowed(service, actor, action, target);
    }

    public static boolean allowed(ProtectionService service, ProjectileSource actor, Action action, Location target) {
        if (service == null || action == null || !action.changesTerrain() || target == null
                || target.getWorld() == null || !Bukkit.isOwnedByCurrentRegion(target)) return false;
        if (!(actor instanceof Player player)) return service.automationAllowed(action, target);
        return Bukkit.isOwnedByCurrentRegion(player) && player.isOnline() && player.isValid()
                && player.getWorld()==target.getWorld()
                && service.allowed(player, action, target);
    }

    public static Action terrainAction(Effect effect) {
        if (effect.probability() <= 0) return null;
        return switch (effect.id()) {
            case "kaleidoscope_world_liquor:explosion" -> Action.EXPLOSION;
            case "kaleidoscope_tavern:ardent_heat" -> Action.CHARGE_BREAK;
            case "kaleidoscope_world_liquor:frost_walker" -> Action.FREEZE;
            default -> null;
        };
    }

    static boolean permitted(List<Effect> effects, Predicate<Action> allowed) {
        for (var effect : effects) {
            Action action = terrainAction(effect);
            if (action != null && !allowed.test(action)) return false;
        }
        return true;
    }

    public static boolean allowedEffects(ProjectileSource actor, Location target, List<Effect> effects) {
        return permitted(effects, action -> allowed(actor, action, target));
    }

    static boolean allowedOwner(UUID owner, Location target) {
        if (owner==null) return allowed(null,target);
        var actor=Bukkit.getPlayer(owner);
        return actor!=null && allowed(actor,target);
    }
}
