package com.dirges.kaleidoscope.runtime.effect;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Lightable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CookeryEffectsWarmthTest {
    @Test void firstHeatSourceStopsTheSearch() {
        var world = mock(World.class);
        when(world.getMinHeight()).thenReturn(-64);
        when(world.getMaxHeight()).thenReturn(320);
        var heat = mock(Block.class);
        when(heat.getType()).thenReturn(Material.MAGMA_BLOCK);
        when(world.getBlockAt(3, 59, 3)).thenReturn(heat);
        assertTrue(CookeryEffects.hasHeatSource(world, 0, 0, 5, 60, 5));
        verify(world, times(1)).getBlockAt(anyInt(), anyInt(), anyInt());
        verify(heat, never()).getBlockData();
    }

    @Test void clipsNegativeChunkAndHeightAndStillChecksLitBlocks() {
        var world = mock(World.class);
        when(world.getMinHeight()).thenReturn(-64);
        when(world.getMaxHeight()).thenReturn(320);
        var air = mock(Block.class);
        when(air.getType()).thenReturn(Material.CAVE_AIR);
        var fire = mock(Block.class);
        when(fire.getType()).thenReturn(Material.CAMPFIRE);
        var light = mock(Lightable.class);
        when(fire.getBlockData()).thenReturn(light);
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenReturn(air);
        when(world.getBlockAt(-1, -63, -1)).thenReturn(fire);
        assertFalse(CookeryEffects.hasHeatSource(world, -1, -1, 0, -64, 0));
        verify(world, times(8)).getBlockAt(anyInt(), anyInt(), anyInt());
        verify(air, never()).getBlockData();
        when(light.isLit()).thenReturn(true);
        assertTrue(CookeryEffects.hasHeatSource(world, -1, -1, 0, -64, 0));
    }
}
