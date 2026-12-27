package com.dirges.kaleidoscope.tavern.serving;

import com.dirges.kaleidoscope.runtime.effect.EffectProfiles.Effect;
import com.dirges.kaleidoscope.tavern.mixology.CocktailData;
import net.kaleidoscope.lib.api.protection.ProtectionService;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TavernProtectionTest {
    private static final Effect ORDINARY = new Effect("minecraft:speed", 400, 0, 1);
    private static final Effect BOOM = new Effect("kaleidoscope_world_liquor:explosion", 1, 0, .1);
    private static final Effect HEAT = new Effect("kaleidoscope_tavern:ardent_heat", 90, 0, 1);
    private static final Effect FROST = new Effect("kaleidoscope_world_liquor:frost_walker", 90, 0, 1);

    @Test void ordinaryAndImpossibleEffectsNeverRequireBuilding() {
        var disabled = new Effect(BOOM.id(), 1, 0, 0);
        assertTrue(TavernProtection.permitted(List.of(ORDINARY, disabled), a -> fail("Unexpected check " + a)));
        assertTrue(TavernProtection.permitted(List.of(), a -> false));
    }

    @Test void storedMixedDrinkChecksEveryPossibleTerrainEffectBeforeRolling() {
        var effects = CocktailData.decode(CocktailData.encode(List.of(ORDINARY, HEAT, BOOM, FROST)));
        var checks = new ArrayList<Action>();
        assertTrue(TavernProtection.permitted(effects, checks::add));
        assertEquals(List.of(Action.CHARGE_BREAK, Action.EXPLOSION, Action.FREEZE), checks);
        for (var denied : checks) assertFalse(TavernProtection.permitted(effects, action -> action != denied));
    }

    @Test void automationAndPlayersCannotSubstituteForEachOther() {
        var service = mock(ProtectionService.class);
        var player = mock(Player.class);
        var world = mock(World.class);
        var at = new Location(world, 8, 70, 8);
        when(player.getWorld()).thenReturn(world);
        when(player.isOnline()).thenReturn(true);
        when(player.isValid()).thenReturn(true);
        when(service.allowed(player, Action.IGNITE, at)).thenReturn(true);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(at)).thenReturn(true);
            assertFalse(TavernProtection.allowed(service, player, Action.IGNITE, at));
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(player)).thenReturn(true);
            assertTrue(TavernProtection.allowed(service, player, Action.IGNITE, at));
            assertFalse(TavernProtection.allowed(null, player, Action.IGNITE, at));
            assertFalse(TavernProtection.allowed(service, null, Action.IGNITE, at));
            when(service.automationAllowed(Action.IGNITE, at)).thenReturn(true);
            assertTrue(TavernProtection.allowed(service, null, Action.IGNITE, at));
            when(player.isOnline()).thenReturn(false);
            assertFalse(TavernProtection.allowed(service, player, Action.IGNITE, at));
            when(player.isOnline()).thenReturn(true);
            when(player.getWorld()).thenReturn(mock(World.class));
            assertFalse(TavernProtection.allowed(service, player, Action.IGNITE, at));
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(at)).thenReturn(false);
            assertFalse(TavernProtection.allowed(service, null, Action.IGNITE, at));
        }
    }
}
