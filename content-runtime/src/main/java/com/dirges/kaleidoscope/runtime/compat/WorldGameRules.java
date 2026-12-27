package com.dirges.kaleidoscope.runtime.compat;

import org.bukkit.GameRule;
import org.bukkit.World;

/**
 * Multi-version (1.21.1-26.3) GameRule helpers resolved by name without deprecated GameRule constants.
 */
public final class WorldGameRules {
    private static final GameRule<Boolean> BLOCK_DROPS = resolveBoolean("block_drops", "doTileDrops");
    private static final GameRule<Boolean> MOB_GRIEFING = resolveBoolean("mob_griefing", "mobGriefing");
    private static final GameRule<Boolean> MOB_DROPS = resolveBoolean("mob_drops", "doMobLoot");
    private static final GameRule<Boolean> ENTITY_DROPS = resolveBoolean("entity_drops", "doEntityDrops");

    private WorldGameRules() { }

    private static GameRule<Boolean> resolveBoolean(String modern, String legacy) {
        var rule = booleanRule(modern);
        return rule != null ? rule : booleanRule(legacy);
    }

    @SuppressWarnings("unchecked")
    private static GameRule<Boolean> booleanRule(String name) {
        GameRule<?> rule = GameRule.getByName(name);
        return rule != null && rule.getType() == Boolean.class ? (GameRule<Boolean>) rule : null;
    }

    private static boolean readBoolean(World world, GameRule<Boolean> rule) {
        return rule != null && Boolean.TRUE.equals(world.getGameRuleValue(rule));
    }

    public static boolean blockDrops(World world) {
        return readBoolean(world, BLOCK_DROPS);
    }

    public static boolean mobGriefing(World world) {
        return readBoolean(world, MOB_GRIEFING);
    }

    public static boolean mobDrops(World world) {
        return readBoolean(world, MOB_DROPS);
    }

    public static boolean entityDrops(World world) {
        return readBoolean(world, ENTITY_DROPS);
    }
}
