package net.kaleidoscope.lib.bukkit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.kaleidoscope.lib.api.recipe.RecipeMenuService.Category;
import net.momirealms.antigrieflib.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;

class SharedServicesTest {
    @Test void dangerousUseRequiresBothPermissions() {
        var lib=mock(AntiGriefLib.class);
        when(lib.providers()).thenReturn(new AntiGriefCompatibility[0]);
        var player=mock(Player.class);
        var at=new Location(mock(World.class),1,2,3);
        var grant=new SharedProtectionService(lib,Logger.getAnonymousLogger(),(p,a,l)->true);
        var deny=new SharedProtectionService(lib,Logger.getAnonymousLogger(),(p,a,l)->false);
        assertFalse(grant.allowed(player,Action.USE_AND_PLACE,at));
        when(lib.test(player,Flag.PLACE,at)).thenReturn(true);
        assertTrue(grant.allowed(player,Action.USE_AND_PLACE,at));
        assertFalse(deny.allowed(player,Action.USE_AND_PLACE,at));
        assertFalse(grant.automationAllowed(at));
        assertTrue(new SharedProtectionService(lib,Logger.getAnonymousLogger()).automationAllowed(at));
    }
    @Test void customEffectsDispatchOnlyToTheirActiveProvider() throws Exception {
        var effects = new SharedCustomEffects();
        var tavern = mock(net.kaleidoscope.lib.api.effect.CustomEffectService.Provider.class);
        var grilling = mock(net.kaleidoscope.lib.api.effect.CustomEffectService.Provider.class);
        var target = mock(Player.class);
        var enabled = new AtomicBoolean(false);
        String tipsy = "kaleidoscope_tavern:slightly_tipsy";
        String numb = "kaleidoscope_grilling:numb";
        when(tavern.apply(target, tipsy, 100, 0)).thenReturn(true);
        when(grilling.has(target, numb)).thenReturn(true);
        try (var first = effects.register(Set.of(tipsy), tavern, enabled::get);
             var second = effects.register(Set.of(numb), grilling, () -> true)) {
            assertEquals(Set.of(numb), effects.ids());
            assertFalse(effects.apply(target, tipsy, 100, 0));
            verifyNoInteractions(tavern);
            enabled.set(true);
            assertTrue(effects.apply(target, tipsy, 100, 0));
            assertTrue(effects.has(target, numb));
            assertThrows(IllegalArgumentException.class, () -> effects.register(Set.of(tipsy), grilling, () -> true));
        }
        assertTrue(effects.ids().isEmpty());
        assertFalse(effects.has(target, numb));
    }
    @Test void hotFoodUsesEachActiveEffectProviderOnce() throws Exception {
        var effects = new SharedCustomEffects();
        var kitchen = mock(net.kaleidoscope.lib.api.effect.CustomEffectService.Provider.class);
        var chineseFood = mock(net.kaleidoscope.lib.api.effect.CustomEffectService.Provider.class);
        var disabled = mock(net.kaleidoscope.lib.api.effect.CustomEffectService.Provider.class);
        var target = mock(Player.class);
        var active = new AtomicBoolean(true);
        var ticks = new HashMap<>(Map.of("kitchen:a", 20, "kitchen:b", 40, "unregistered:id", 99));
        when(kitchen.durations(target)).thenReturn(ticks);
        when(chineseFood.durations(target)).thenReturn(Map.of("kaleidoscope_chinesefood:lava_swim", 120));
        try (var first = effects.register(Set.of("kitchen:a", "kitchen:b"), kitchen, () -> true);
             var second = effects.register(Set.of("kitchen:c"), kitchen, () -> true);
             var third = effects.register(Set.of("kaleidoscope_chinesefood:lava_swim"), chineseFood, active::get);
             var fourth = effects.register(Set.of("other:id"), disabled, () -> false)) {
            var before = effects.durations(target);
            ticks.clear();
            assertEquals(Map.of("kitchen:a", 20, "kitchen:b", 40, "kaleidoscope_chinesefood:lava_swim", 120), before);
            assertThrows(UnsupportedOperationException.class, before::clear);
            verify(kitchen).durations(target);
            verify(chineseFood).durations(target);
            effects.boostNew(target, before);
            verify(kitchen).boostNew(target, before);
            verify(chineseFood).boostNew(target, before);
            active.set(false);
            effects.boostNew(target, before);
            verify(kitchen, times(2)).boostNew(target, before);
            verifyNoMoreInteractions(chineseFood);
            verifyNoInteractions(disabled);
        }
        assertTrue(effects.durations(target).isEmpty());
        effects.boostNew(target, Map.of());
        verifyNoMoreInteractions(kitchen, chineseFood, disabled);
    }

    @Test void entityProtectionUsesTheHostProvider() {
        AntiGriefLib library=mock(AntiGriefLib.class);
        Player player=mock(Player.class);var target=mock(org.bukkit.entity.Entity.class);
        var protection=new SharedProtectionService(library,Logger.getLogger("test"));
        when(library.test(player,Flag.DAMAGE_ENTITY,target)).thenReturn(true);
        assertTrue(protection.allowed(player,Action.DAMAGE_ENTITY,target));
        when(library.test(player,Flag.INTERACT_ENTITY,target)).thenThrow(new IllegalStateException("provider failed"));
        assertFalse(protection.allowed(player,Action.INTERACT_ENTITY,target));
    }
    @Test void useOnlyControlsRightClickPickup() {
        var library = mock(AntiGriefLib.class);
        when(library.providers()).thenReturn(new AntiGriefCompatibility[0]);
        var player = mock(Player.class);
        var at = new Location(mock(World.class), 1, 2, 3);
        var grant = new SharedProtectionService(library, Logger.getAnonymousLogger(), (p,a,l) -> true);
        var deny = new SharedProtectionService(library, Logger.getAnonymousLogger(), (p,a,l) -> false);
        var unset = new SharedProtectionService(library, Logger.getAnonymousLogger(), (p,a,l) -> null);
        assertEquals(Action.PICKUP, Action.forHand(true));
        assertEquals(Action.INTERACT, Action.forHand(false));
        assertTrue(grant.allowed(player, Action.PICKUP, at));
        assertTrue(grant.allowed(player, Action.PICKUP_BLOCK, at));
        assertFalse(grant.allowed(player, Action.OPEN_CONTAINER, at));
        assertFalse(grant.allowed(player, Action.BREAK, at));
        assertFalse(grant.allowed(player, Action.INTERACT, at));
        assertFalse(unset.allowed(player, Action.PICKUP, at));
        when(library.test(player, Flag.INTERACT, at)).thenReturn(true);
        assertTrue(unset.allowed(player, Action.PICKUP, at));
        assertFalse(unset.allowed(player, Action.PICKUP_BLOCK, at));
        when(library.test(player, Flag.BREAK, at)).thenReturn(true);
        assertTrue(unset.allowed(player, Action.PICKUP_BLOCK, at));
        assertFalse(deny.allowed(player, Action.PICKUP, at));
        assertFalse(deny.allowed(player, Action.PICKUP_BLOCK, at));
        assertFalse(deny.allowed(player, Action.PICKUP_CHECK, at));
        assertTrue(unset.allowed(player, Action.PICKUP_CHECK, at));
        assertTrue(grant.allowed(player, Action.PICKUP_CHECK, at));
        assertFalse(grant.allowed(player, Action.OPEN_CONTAINER, at));
    }

    @Test void sittingAndFoodCanBeGrantedIndependently() {
        var library = mock(AntiGriefLib.class);
        when(library.providers()).thenReturn(new AntiGriefCompatibility[0]);
        var player = mock(Player.class);
        var at = new Location(mock(World.class), 1, 2, 3);
        for (boolean sit : new boolean[]{false, true}) {
            var service = new SharedProtectionService(library, Logger.getAnonymousLogger(),
                    (p, action, target) -> action == Action.EAT_DISH ? !sit : sit);
            assertEquals(sit, service.allowed(player, Action.SIT, at));
            assertEquals(!sit, service.allowed(player, Action.EAT_DISH, at));
            assertEquals(sit, service.allowed(player, Action.CONSUME, at));
            assertFalse(service.allowed(player, Action.OPEN_CONTAINER, at));
            assertFalse(service.allowed(player, Action.BREAK, at));
        }
    }

    @Test void unsetFlagsPreserveLegacyDishProtectionAndPersonalFood() {
        var library = mock(AntiGriefLib.class);
        var player = mock(Player.class);
        var at = new Location(mock(World.class), 1, 2, 3);
        var service = new SharedProtectionService(library, Logger.getAnonymousLogger());
        when(library.test(player, Flag.INTERACT, at)).thenReturn(true);
        assertTrue(service.allowed(player, Action.SIT, at));
        assertFalse(service.allowed(player, Action.EAT_DISH, at));
        assertTrue(service.allowed(player, Action.CONSUME, at));
        when(library.test(player, Flag.BREAK, at)).thenReturn(true);
        assertTrue(service.allowed(player, Action.EAT_DISH, at));
    }

    @Test void worldGuardGrantDoesNotOverrideOtherRegions() {
        var library = mock(AntiGriefLib.class);
        var provider = mock(AntiGriefCompatibility.class);
        var plugin = mock(JavaPlugin.class);
        when(plugin.getName()).thenReturn("OtherRegion");
        when(provider.plugin()).thenReturn(plugin);
        when(library.providers()).thenReturn(new AntiGriefCompatibility[]{provider});
        var service = new SharedProtectionService(library, Logger.getAnonymousLogger(), (p,a,l) -> true);
        var player = mock(Player.class);
        var at = new Location(mock(World.class), 1, 2, 3);
        assertFalse(service.allowed(player, Action.SIT, at));
        assertFalse(service.allowed(player, Action.PICKUP, at));
        when(provider.test(player, Flag.INTERACT, at)).thenReturn(true);
        assertTrue(service.allowed(player, Action.SIT, at));
        assertTrue(service.allowed(player, Action.PICKUP, at));
        assertFalse(service.allowed(player, Action.PICKUP_BLOCK, at));
        assertFalse(service.allowed(player, Action.EAT_DISH, at));
    }

    @Test void protectionUsesTheRightFlagAndNeverAllowsOnProviderFailure() {
        AntiGriefLib library = mock(AntiGriefLib.class); Player player = mock(Player.class);
        Location location = new Location(mock(World.class), 1, 2, 3);
        SharedProtectionService protection = new SharedProtectionService(library, Logger.getLogger("test"));
        when(library.test(player, Flag.OPEN_CONTAINER, location)).thenReturn(true);
        assertTrue(protection.allowed(player, Action.OPEN_CONTAINER, location));
        assertFalse(protection.allowed(player, Action.BREAK, location));
        when(library.test(player, Flag.INTERACT, location)).thenThrow(new IllegalStateException("provider unavailable"));
        assertFalse(protection.allowed(player, Action.INTERACT, location));
        assertFalse(protection.allowed(null, Action.PLACE, location));
        assertFalse(protection.allowed(player, Action.PLACE, new Location(null, 1, 2, 3)));
        verify(library, never()).test(player, Flag.PLACE, location);
    }
    @Test void recipeRegistrationIsOwnedAndPermissionsCheckedBeforeCallingProvider() throws Exception {
        SharedRecipeMenus menus = new SharedRecipeMenus(mock(JavaPlugin.class)); Player player = mock(Player.class);
        AtomicBoolean queried = new AtomicBoolean();
        Category category = new Category("cookery:pot", "炒锅", "cookery.browse", "cookery.edit", p -> { queried.set(true); return List.of(); });
        assertThrows(IllegalArgumentException.class, () -> menus.register("tavern", category, () -> true));
        AutoCloseable handle = menus.register("cookery", category, () -> true);
        assertThrows(IllegalArgumentException.class, () -> menus.register("cookery", category, () -> true));
        menus.open(player, "cookery:pot", false); assertFalse(queried.get());
        verify(player).hasPermission("cookery.browse");
        handle.close(); assertThrows(IllegalArgumentException.class, () -> menus.open(player, "cookery:pot", false));
    }
}
