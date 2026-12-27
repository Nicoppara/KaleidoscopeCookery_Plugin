package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import com.dirges.kaleidoscope.runtime.compat.ItemComponentAccess;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import java.util.List;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.registry.Holder;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.World;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DrinkPickupTest {
    @Test void northLabelFacesThePlacerAfterVanillaItemDisplayRotation() {
        for (var facing : List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST)) {
            double angle = Math.PI - Math.toRadians(DrinkController.displayYaw(facing));
            assertEquals(facing.stepX(), -Math.sin(angle), 1e-6);
            assertEquals(facing.stepZ(), -Math.cos(angle), 1e-6);
        }
    }

    @Test void bothCePathsCopyTheSameStoredBottleWithoutConsumingIt() {
        var plugin = mock(KaleidoscopeTavernPlugin.class);
        when(plugin.isEnabled()).thenReturn(true);
        var definition = mock(BlockDefinition.class);
        String id = "kaleidoscope_world_liquor:maotai";
        when(definition.id()).thenReturn(Key.of(id));
        var behavior = new DrinkBehavior(definition, plugin, 4, true, id, false);
        var state = mock(ImmutableBlockState.class);
        when(state.owner()).thenReturn(Holder.direct(definition));
        when(state.behavior()).thenReturn(behavior);
        var pos = new BlockPos(-1, 75, 32);
        var world = mock(World.class);
        var platform = mock(org.bukkit.World.class);
        var storage = mock(CEWorld.class);
        when(world.platformWorld()).thenReturn(platform);
        when(world.storageWorld()).thenReturn(storage);
        when(storage.world()).thenReturn(world);
        when(platform.isChunkLoaded(-1, 2)).thenReturn(true);
        when(storage.getBlockStateAtIfLoaded(pos)).thenReturn(state);
        try (var displays = mockConstruction(ItemDisplaySlots.class);
             var bukkit = mockStatic(Bukkit.class);
             var ids = mockStatic(Items.class);
             var stacks = mockStatic(ItemComponentAccess.class)) {
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(platform, -1, 2)).thenReturn(true);
            var entity = new BlockEntity(pos, state);
            entity.world = storage;
            entity.setValid(true);
            when(storage.getBlockEntityAtIfLoaded(pos, false)).thenReturn(entity);
            var controller = entity.controller.get(DrinkController.class, 0);
            var collider = mock(BukkitFurniture.class);
            when(collider.isValid()).thenReturn(true);
            var proxy = new DrinkFurniture.Proxy(collider);
            new DrinkFurniture(controller, plugin).attach(collider, proxy);
            assertNull(proxy.getItemToPickup(null, null));
            var first = mock(ItemStack.class);
            var last = mock(ItemStack.class);
            var stored = mock(ItemStack.class);
            var picked = mock(ItemStack.class);
            var wrapped = mock(Item.class);
            when(first.asOne()).thenReturn(first);
            when(last.asOne()).thenReturn(stored);
            when(stored.asOne()).thenReturn(picked);
            ids.when(() -> Items.id(first)).thenReturn(id);
            ids.when(() -> Items.id(last)).thenReturn(id);
            stacks.when(() -> ItemComponentAccess.wrap(picked)).thenReturn(wrapped);
            controller.seed(first);
            assertTrue(controller.add(last));
            assertSame(wrapped, proxy.getItemToPickup(null, null));
            assertSame(wrapped, behavior.itemToPickup(world, pos, state, null));
            assertEquals(List.of(first, stored), controller.contents());
            verify(stored, times(2)).asOne();
            verify(collider, never()).sourceItem();
            when(storage.getBlockEntityAtIfLoaded(pos, false)).thenReturn(null);
            assertNull(proxy.getItemToPickup(null, null));
        }
    }

    @Test void blockLookupRejectsForeignRegionsAndReplacedStates() {
        var plugin = mock(KaleidoscopeTavernPlugin.class);
        when(plugin.isEnabled()).thenReturn(true);
        var behavior = new DrinkBehavior(mock(BlockDefinition.class), plugin, 1, false, "minecraft:potion", false);
        var state = mock(ImmutableBlockState.class);
        var world = mock(World.class);
        var platform = mock(org.bukkit.World.class);
        var storage = mock(CEWorld.class);
        when(world.platformWorld()).thenReturn(platform);
        var pos = new BlockPos(-1, 75, 32);
        var entity = mock(BlockEntity.class);
        var controller = mock(DrinkController.class);
        var stored = mock(Item.class);
        entity.controller = controller;
        when(controller.get(DrinkController.class, 0)).thenReturn(controller);
        when(controller.itemToPickup()).thenReturn(stored);
        try (var bukkit = mockStatic(Bukkit.class)) {
            assertNull(behavior.itemToPickup(world, pos, state, null));
            verifyNoInteractions(storage);
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(platform, -1, 2)).thenReturn(true);
            assertNull(behavior.itemToPickup(world, pos, state, null));
            when(world.storageWorld()).thenReturn(storage);
            assertNull(behavior.itemToPickup(world, pos, state, null));
            when(storage.getBlockEntityAtIfLoaded(pos, false)).thenReturn(entity);
            when(entity.isValid()).thenReturn(true);
            assertNull(behavior.itemToPickup(world, pos, state, null));
            entity.blockState = state;
            assertSame(stored, behavior.itemToPickup(world, pos, state, null));
            when(entity.isValid()).thenReturn(false);
            assertNull(behavior.itemToPickup(world, pos, state, null));
            when(entity.isValid()).thenReturn(true);
            when(plugin.isEnabled()).thenReturn(false);
            assertNull(behavior.itemToPickup(world, pos, state, null));
            verify(controller).itemToPickup();
        }
    }

    @Test void furnitureReturnsTheStoredDrinkOnlyWhileBoundAndValid() {
        var controller = mock(DrinkController.class);
        var plugin = mock(KaleidoscopeTavernPlugin.class);
        var drink = new DrinkFurniture(controller, plugin);
        var stored = mock(Item.class);
        when(controller.itemToPickup()).thenReturn(stored);
        when(plugin.isEnabled()).thenReturn(true);

        var first = mock(BukkitFurniture.class);
        var proxy = new DrinkFurniture.Proxy(first);
        assertNull(proxy.getItemToPickup(null, null));
        drink.attach(first, proxy);
        assertNull(proxy.getItemToPickup(null, null));
        when(first.isValid()).thenReturn(true);
        assertSame(stored, proxy.getItemToPickup(null, null));
        verify(first, never()).sourceItem();

        var next = mock(BukkitFurniture.class);
        when(next.isValid()).thenReturn(true);
        var replacement = new DrinkFurniture.Proxy(next);
        drink.attach(next, replacement);
        assertNull(proxy.getItemToPickup(null, null));
        proxy.onUnload();
        assertSame(stored, replacement.getItemToPickup(null, null));
        when(plugin.isEnabled()).thenReturn(false);
        assertNull(replacement.getItemToPickup(null, null));
        when(plugin.isEnabled()).thenReturn(true);
        replacement.onUnload();
        assertNull(replacement.getItemToPickup(null, null));
        verify(controller, times(2)).itemToPickup();
    }

    @Test void waterIsRemovedOnlyByHandPickingSingleBottlesOrGlasses() {
        assertFalse(DrinkController.retainWater(true, true, false));
        assertTrue(DrinkController.retainWater(true, true, true));
        for (boolean bottled : List.of(true, false)) {
            assertTrue(DrinkController.retainWater(true, false, bottled));
            assertFalse(DrinkController.retainWater(false, false, bottled));
            assertFalse(DrinkController.retainWater(false, true, bottled));
        }
    }

    @Test void copiesTheActualTopItemWithoutRemovingOrRebuildingIt() {
        var lower = mock(ItemStack.class);
        var top = mock(ItemStack.class);
        var single = mock(ItemStack.class);
        when(top.asOne()).thenReturn(single);
        assertSame(single, DrinkController.copyTop(List.of(top)));
        assertSame(single, DrinkController.copyTop(List.of(lower, lower, lower, top)));
        verify(top, times(2)).asOne();
        verifyNoInteractions(lower);
        assertNull(DrinkController.copyTop(List.of()));
    }
}
