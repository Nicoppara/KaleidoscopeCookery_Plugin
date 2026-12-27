package com.dirges.kaleidoscope.cookery.world;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.Set;
import java.util.UUID;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.junit.jupiter.api.Test;

class ChunkEntityCacheTest {
    @Test void missingOwnedChunkNeverLoadsOrRemovesANullSnapshot(){
        var world=mock(World.class);when(world.getUID()).thenReturn(UUID.randomUUID());
        try(var bukkit=mockStatic(Bukkit.class)){
            bukkit.when(()->Bukkit.isOwnedByCurrentRegion(eq(world),anyInt(),anyInt())).thenReturn(true);
            assertEquals(0,new ChunkEntityCache(Set.of(EntityType.BEE),20,8).countAround(world,8,64,8,1));
            verify(world,never()).getChunkAt(anyInt(),anyInt());
        }
    }
    @Test void chunkScanDoesNotReadAnEntityOwnedByAnotherRegion(){
        var world=mock(World.class);when(world.getUID()).thenReturn(UUID.randomUUID());when(world.isChunkLoaded(0,0)).thenReturn(true);
        var chunk=mock(Chunk.class);when(world.getChunkAt(0,0)).thenReturn(chunk);var entity=mock(Entity.class);when(chunk.getEntities()).thenReturn(new Entity[]{entity});
        try(var bukkit=mockStatic(Bukkit.class)){
            bukkit.when(()->Bukkit.isOwnedByCurrentRegion(world,0,0)).thenReturn(true);
            bukkit.when(()->Bukkit.isOwnedByCurrentRegion(entity)).thenReturn(false);
            assertEquals(0,new ChunkEntityCache(Set.of(EntityType.BEE),20,8).countAround(world,8,64,8,1));
            verifyNoInteractions(entity);
        }
    }
}
