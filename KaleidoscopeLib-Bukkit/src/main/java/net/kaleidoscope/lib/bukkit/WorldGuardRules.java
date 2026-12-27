package net.kaleidoscope.lib.bukkit;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.domains.Association;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.association.RegionAssociable;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.flags.registry.FlagRegistry;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import org.bukkit.Location;
import org.bukkit.entity.Player;

final class WorldGuardRules implements SharedProtectionService.RegionRules {
    // WorldGuard requires a subject for BUILD, even for a dispenser in the wilderness.
    private static final RegionAssociable AUTOMATION = regions -> Association.NON_MEMBER;
    private final FlagRegistry registry;
    private final StateFlag use, sit, dish;

    WorldGuardRules() { this(WorldGuard.getInstance().getFlagRegistry()); }

    WorldGuardRules(FlagRegistry registry) {
        this.registry = registry;
        use = register("kaleidoscope-use");
        sit = register("kaleidoscope-sit");
        dish = register("kaleidoscope-eat");
    }

    private StateFlag register(String name) {
        var existing = registry.get(name);
        if (existing instanceof StateFlag flag) return flag;
        var flag = new StateFlag(name, false);
        registry.register(flag);
        return flag;
    }

    StateFlag flag(Action action) {
        return switch (action) {
            case SIT -> sit;
            case EAT_DISH -> dish;
            // Some servers supply "eat" through an extension. Never register it or alias it to the dish flag.
            case CONSUME -> registry.get("eat") instanceof StateFlag eat ? eat : null;
            case PICKUP, PICKUP_BLOCK, PICKUP_CHECK, USE_AND_PLACE -> use;
            default -> throw new IllegalArgumentException("Unsupported region action " + action);
        };
    }

    boolean terrainAllowed(ApplicableRegionSet regions, RegionAssociable actor, Action action) {
        if (actor == null) actor = AUTOMATION;
        // Check BUILD separately so a more specific allow cannot grant visitors build access.
        if (!regions.testState(actor, Flags.BUILD)
                || regions.queryState(actor, use, Flags.USE, Flags.INTERACT, Flags.BLOCK_PLACE, Flags.BLOCK_BREAK) == StateFlag.State.DENY)
            return false;
        return switch (action) {
            case EXPLOSION -> regions.queryState(actor, Flags.TNT, Flags.OTHER_EXPLOSION) != StateFlag.State.DENY;
            case IGNITE -> regions.queryState(actor, Flags.LIGHTER) != StateFlag.State.DENY;
            case FREEZE -> regions.queryState(actor, Flags.FROSTED_ICE_FORM) != StateFlag.State.DENY;
            case CHARGE_BREAK -> true;
            default -> false;
        };
    }

    @Override public boolean automationAllowed(Action action, Location target) {
        var query = WorldGuard.getInstance().getPlatform().getRegionContainer().createQuery();
        var regions = query.getApplicableRegions(BukkitAdapter.adapt(target));
        return !regions.isVirtual() && regions.size() == 0 && terrainAllowed(regions, AUTOMATION, action);
    }

    @Override public boolean automationAllowed(Location target) {
        var query=WorldGuard.getInstance().getPlatform().getRegionContainer().createQuery();
        var regions=query.getApplicableRegions(BukkitAdapter.adapt(target));
        return !regions.isVirtual() && regions.size()==0
                && regions.testState(AUTOMATION, Flags.BUILD)
                && regions.queryState(AUTOMATION, use, Flags.BLOCK_PLACE) != StateFlag.State.DENY;
    }

    @Override public Boolean decision(Player player, Action action, Location target) {
        StateFlag flag = action.changesTerrain() ? null : flag(action);
        if (action == Action.CONSUME && flag == null) return null;
        var platform = WorldGuard.getInstance().getPlatform();
        var local = WorldGuardPlugin.inst().wrapPlayer(player);
        if (platform.getSessionManager().hasBypass(local, BukkitAdapter.adapt(target.getWorld()))) return true;
        var query = platform.getRegionContainer().createQuery();
        var location = BukkitAdapter.adapt(target);
        if (action.changesTerrain()) return terrainAllowed(query.getApplicableRegions(location), local, action);
        var state = query.queryState(location, local, flag);
        return state == null ? null : state == StateFlag.State.ALLOW;
    }
}
