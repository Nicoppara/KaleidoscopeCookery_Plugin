package net.kaleidoscope.lib.bukkit;

import com.sk89q.worldguard.domains.Association;
import com.sk89q.worldguard.protection.RegionResultSet;
import com.sk89q.worldguard.protection.association.RegionAssociable;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.flags.registry.SimpleFlagRegistry;
import com.sk89q.worldguard.protection.regions.GlobalProtectedRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import java.util.*;
import java.util.logging.Logger;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.kaleidoscope.lib.api.craftengine.CraftEngineBridge;
import net.momirealms.antigrieflib.*;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.sk89q.worldguard.protection.flags.StateFlag.State.*;

class FoodProtectionTest {
    // Bukkit Location keeps only a weak reference to its World.
    private final World world = mock(World.class);
    @Test void heldFoodNeverClaimsOrFallsBackToThePlacedDishFlag() {
        var registry = new SimpleFlagRegistry();
        var rules = new WorldGuardRules(registry);
        assertNull(registry.get("eat"));
        assertNull(rules.flag(Action.CONSUME));
        assertSame(registry.get("kaleidoscope-eat"), rules.flag(Action.EAT_DISH));
        var nativeEat = new StateFlag("eat", true);
        registry.register(nativeEat);
        assertSame(nativeEat, rules.flag(Action.CONSUME));
        assertNotSame(nativeEat, rules.flag(Action.EAT_DISH));
        assertSame(nativeEat, new WorldGuardRules(registry).flag(Action.CONSUME));
    }

    @Test void allConsumableNamespacesIncludeLunchBagsAndDrinks() {
        for (String id : List.of("kaleidoscopecookery:transmutation_lunch_bag_eating", "kaleidoscope_end:void_lunch_bag_eating",
                "kaleidoscope_tavern:signature_cocktail", "kaleidoscope_world_liquor:jerk", "kaleidoscope_grilling:skewer",
                "kaleidoscope_chinesefood:food", "kaleidoscope_nether:food", "smc:drink", "kaleidoscope_twilight:drink"))
            assertTrue(FoodProtection.managed(id), id);
        assertFalse(FoodProtection.managed("minecraft:apple"));
        assertFalse(FoodProtection.managed("kaleidoscope_tavern_other:beer"));
        assertFalse(FoodProtection.managed(""));
    }

    @Test void oppositeEatFlagsIndependentlyControlMealsAndPlacedDishes() {
        var registry = new SimpleFlagRegistry();
        var rules = new WorldGuardRules(registry);
        var claim = new GlobalProtectedRegion("test");
        var regions = new RegionResultSet(new ArrayList<ProtectedRegion>(List.of(claim)), null);
        RegionAssociable visitor = applicable -> Association.NON_MEMBER;
        var lib = mock(AntiGriefLib.class);
        when(lib.providers()).thenReturn(new AntiGriefCompatibility[0]);
        var service = new SharedProtectionService(lib, Logger.getAnonymousLogger(), (p, action, at) -> {
            var flag = rules.flag(action);
            if (flag == null) return null;
            var result = regions.queryState(visitor, flag);
            return result == null ? null : result == ALLOW;
        });
        var player = mock(Player.class);
        var at = new Location(world, 12, 40, 3);
        when(player.getLocation()).thenReturn(at);
        var items = mock(CraftEngineBridge.class);
        var bag = mock(ItemStack.class);
        when(items.ready()).thenReturn(true);
        when(items.itemId(bag)).thenReturn(Optional.of("kaleidoscopecookery:transmutation_lunch_bag_eating"));
        var event = mock(PlayerItemConsumeEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getItem()).thenReturn(bag);
        var listener = new FoodProtection(service, items);
        claim.setFlag(rules.flag(Action.EAT_DISH), DENY);
        listener.consume(event);
        verify(event, never()).setCancelled(anyBoolean());
        assertFalse(service.allowed(player, Action.EAT_DISH, at));
        var eat = new StateFlag("eat", true);
        registry.register(eat);
        claim.setFlag(eat, ALLOW);
        listener.consume(event);
        verify(event, never()).setCancelled(anyBoolean());
        assertFalse(service.allowed(player, Action.EAT_DISH, at));
        claim.setFlag(eat, DENY);
        claim.setFlag(rules.flag(Action.EAT_DISH), ALLOW);
        listener.consume(event);
        verify(event).setCancelled(true);
        assertTrue(service.allowed(player, Action.EAT_DISH, at));
    }

    @Test void wildernessAndGlobalRulesApplyToUnattendedEffects() {
        var rules = new WorldGuardRules(new SimpleFlagRegistry());
        var global = new GlobalProtectedRegion("__global__");
        var regions = new RegionResultSet(new ArrayList<ProtectedRegion>(), global);
        assertTrue(rules.terrainAllowed(regions, null, Action.IGNITE));
        global.setFlag(Flags.LIGHTER, DENY);
        assertFalse(rules.terrainAllowed(regions, null, Action.IGNITE));
        assertTrue(rules.terrainAllowed(regions, null, Action.EXPLOSION));
        global.setFlag(Flags.BLOCK_BREAK, DENY);
        assertFalse(rules.terrainAllowed(regions, null, Action.EXPLOSION));
    }

    @Test void actualRegionFlagsProtectTerrainEvenWithUseAllow() {
        var registry = new SimpleFlagRegistry();
        var rules = new WorldGuardRules(registry);
        RegionAssociable visitor = regions -> Association.NON_MEMBER;
        RegionAssociable member = regions -> Association.MEMBER;
        ProtectedRegion claim = new GlobalProtectedRegion("test");
        var regions = new RegionResultSet(new ArrayList<>(List.of(claim)), null);
        claim.setFlag(rules.flag(Action.USE_AND_PLACE), ALLOW);
        var actions = List.of(Action.EXPLOSION, Action.IGNITE, Action.FREEZE, Action.CHARGE_BREAK);
        for (Action action : actions) {
            assertFalse(rules.terrainAllowed(regions, visitor, action));
            assertTrue(rules.terrainAllowed(regions, member, action));
        }
        for (var flag : List.of(Flags.BUILD, Flags.BLOCK_BREAK, Flags.BLOCK_PLACE, Flags.USE, Flags.INTERACT, rules.flag(Action.USE_AND_PLACE))) {
            claim.setFlag(flag, DENY);
            for (Action action : actions) assertFalse(rules.terrainAllowed(regions, member, action), flag.getName());
            claim.setFlag(flag, null);
        }
        for (var entry : Map.of(Flags.TNT, Action.EXPLOSION, Flags.OTHER_EXPLOSION, Action.EXPLOSION,
                Flags.LIGHTER, Action.IGNITE, Flags.FROSTED_ICE_FORM, Action.FREEZE).entrySet()) {
            claim.setFlag(entry.getKey(), DENY);
            for (Action action : actions) assertEquals(action != entry.getValue(), rules.terrainAllowed(regions, member, action), entry.getKey().getName());
            claim.setFlag(entry.getKey(), null);
        }
    }

    @Test void dangerousDrinksRespectAllOtherClaimProvidersAndBypass() {
        var lib = mock(AntiGriefLib.class);
        var provider = mock(AntiGriefCompatibility.class);
        var plugin = mock(JavaPlugin.class);
        when(plugin.getName()).thenReturn("OtherClaim");
        when(provider.plugin()).thenReturn(plugin);
        when(lib.providers()).thenReturn(new AntiGriefCompatibility[]{provider});
        var player = mock(Player.class);
        var at = new Location(world, 3, 4, 5);
        var service = new SharedProtectionService(lib, Logger.getAnonymousLogger(), (p,a,l) -> true);
        for (Action action : List.of(Action.EXPLOSION, Action.IGNITE, Action.FREEZE, Action.CHARGE_BREAK)) {
            when(provider.test(player, Flag.INTERACT, at)).thenReturn(false);
            when(provider.test(player, Flag.PLACE, at)).thenReturn(false);
            when(provider.test(player, Flag.BREAK, at)).thenReturn(false);
            assertFalse(service.allowed(player, action, at));
            when(provider.test(player, Flag.INTERACT, at)).thenReturn(true);
            assertFalse(service.allowed(player, action, at));
            when(provider.test(player, Flag.PLACE, at)).thenReturn(true);
            assertFalse(service.allowed(player, action, at));
            when(provider.test(player, Flag.BREAK, at)).thenReturn(true);
            assertTrue(service.allowed(player, action, at));
            assertFalse(service.automationAllowed(action, at));
        }
        var deny = new SharedProtectionService(lib, Logger.getAnonymousLogger(), (p,a,l) -> false);
        assertFalse(deny.allowed(player, Action.EXPLOSION, at));
        when(player.getGameMode()).thenReturn(org.bukkit.GameMode.ADVENTURE);
        assertFalse(service.allowed(player, Action.EXPLOSION, at));
        assertTrue(service.allowed(player, Action.CONSUME, at));
        when(player.hasPermission("kaleidoscope.protection.bypass")).thenReturn(true);
        assertTrue(deny.allowed(player, Action.EXPLOSION, at));
    }
}
