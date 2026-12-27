package net.kaleidoscope.lib.bukkit;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.*;
import net.kaleidoscope.lib.api.protection.ProtectionService;
import net.momirealms.antigrieflib.AntiGriefLib;
import net.momirealms.antigrieflib.Flag;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** One AntiGriefLib instance for all modules; its implementation is relocated in the distribution. */
final class SharedProtectionService implements ProtectionService {
    private final AntiGriefLib library;
    private final Logger logger;
    private final Set<Action> warned = ConcurrentHashMap.newKeySet();
    interface RegionRules {
        Boolean decision(Player player, Action action, Location target);
        default boolean automationAllowed(Location target) { return false; }
        default boolean automationAllowed(Action action, Location target) { return false; }
    }
    private final RegionRules rules;
    SharedProtectionService(JavaPlugin plugin, RegionRules rules) {
        this(AntiGriefLib.builder(plugin).ignoreOP(true).bypassPermission("kaleidoscope.protection.bypass").build(), plugin.getLogger(), rules);
    }
    SharedProtectionService(AntiGriefLib library, Logger logger) { this(library, logger, null); }
    SharedProtectionService(AntiGriefLib library, Logger logger, RegionRules rules) {
        this.library = library;
        this.logger = logger;
        this.rules = rules;
    }

    private boolean special(Player player, Action action, Location location) {
        if (player.isOp() || player.hasPermission("kaleidoscope.protection.bypass")) return true;
        Boolean decision = rules == null ? null : rules.decision(player, action, location);
        if (action == Action.CONSUME || action == Action.PICKUP_CHECK) return !Boolean.FALSE.equals(decision);
        boolean needsBreak = action == Action.EAT_DISH || action == Action.PICKUP_BLOCK;
        if (decision == null) {
            return library.test(player, Flag.INTERACT, location)
                    && (!needsBreak || library.test(player, Flag.BREAK, location));
        }
        if (!decision) return false;
        // An explicit WorldGuard grant never overrides another installed provider.
        for (var provider : library.providers()) {
            if ("WorldGuard".equalsIgnoreCase(provider.plugin().getName())) continue;
            if (!provider.test(player, Flag.INTERACT, location)
                    || (needsBreak && !provider.test(player, Flag.BREAK, location))) return false;
        }
        return true;
    }
    @Override public boolean automationAllowed(Location location) {
        return automationAllowed(Action.USE_AND_PLACE, location);
    }
    @Override public boolean automationAllowed(Action action, Location location) {
        if(action == null || (action != Action.USE_AND_PLACE && !action.changesTerrain())
                || location==null || location.getWorld()==null)return false;
        try {
            if(rules!=null && !(action == Action.USE_AND_PLACE
                    ? rules.automationAllowed(location) : rules.automationAllowed(action, location)))return false;
            for(var provider:library.providers())
                if(rules==null || !"WorldGuard".equalsIgnoreCase(provider.plugin().getName()))return false;
            return true;
        } catch(RuntimeException | LinkageError error) {
            if(warned.add(action))logger.log(Level.SEVERE,"Automation protection failed; operation denied",error);
            return false;
        }
    }
    private boolean terrainAllowed(Player player, Action action, Location location) {
        if (player.isOp() || player.hasPermission("kaleidoscope.protection.bypass")) return true;
        var mode = player.getGameMode();
        if (mode == org.bukkit.GameMode.ADVENTURE || mode == org.bukkit.GameMode.SPECTATOR) return false;
        // WorldGuard checks the complete flag set in a single region lookup. A grant from it
        // never replaces the build, interaction and break checks of other claim providers.
        if (rules != null && !Boolean.TRUE.equals(rules.decision(player, action, location))) return false;
        for (var provider : library.providers()) {
            if (rules != null && "WorldGuard".equalsIgnoreCase(provider.plugin().getName())) continue;
            if (!provider.test(player, Flag.INTERACT, location) || !provider.test(player, Flag.PLACE, location)
                    || !provider.test(player, Flag.BREAK, location)) return false;
        }
        return true;
    }
    @Override public boolean allowed(Player player, Action action, Location location) {
        if (player == null || action == null || location == null || location.getWorld() == null) return false;
        Flag<Location> flag = switch (action) {
            case PLACE -> Flag.PLACE;
            case BREAK -> Flag.BREAK;
            case INTERACT -> Flag.INTERACT;
            case OPEN_CONTAINER -> Flag.OPEN_CONTAINER;
            default -> null;
        };
        try {
            if (action.changesTerrain()) return terrainAllowed(player, action, location);
            if (action == Action.USE_AND_PLACE)
                return special(player,action,location) && library.test(player,Flag.PLACE,location);
            if (action == Action.SIT || action == Action.EAT_DISH || action == Action.CONSUME
                    || action == Action.PICKUP || action == Action.PICKUP_BLOCK || action == Action.PICKUP_CHECK)
                return special(player, action, location);
            return flag != null && library.test(player, flag, location);
        }
        catch (RuntimeException | LinkageError error) {
            if (warned.add(action)) logger.log(Level.SEVERE, "Protection provider failed for " + action + "; operation denied", error);
            return false;
        }
    }
    @Override public boolean allowed(Player player, Action action, org.bukkit.entity.Entity entity) {
        if(player==null||action==null||entity==null)return false;
        try{return switch(action){
            case INTERACT_ENTITY -> library.test(player,Flag.INTERACT_ENTITY,entity);
            case DAMAGE_ENTITY -> library.test(player,Flag.DAMAGE_ENTITY,entity);
            default -> allowed(player,action,entity.getLocation());
        };}catch(RuntimeException|LinkageError error){if(warned.add(action))logger.log(Level.SEVERE,"Entity protection provider failed; operation denied",error);return false;}
    }
}
