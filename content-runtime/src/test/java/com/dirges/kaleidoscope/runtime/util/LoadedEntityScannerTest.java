package com.dirges.kaleidoscope.runtime.util;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import io.papermc.paper.threadedregions.scheduler.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;
import org.bukkit.*;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

class LoadedEntityScannerTest {
    @Test void scansCoalesceAndDispatchOnlyABoundedNumberOfOwnedChunks()throws Exception{
        var owner=mock(Plugin.class);when(owner.isEnabled()).thenReturn(true);
        var global=mock(GlobalRegionScheduler.class);var regions=mock(RegionScheduler.class);var clock=mock(ScheduledTask.class);
        var tick=new AtomicReference<Consumer<ScheduledTask>>();var work=new ArrayDeque<Runnable>();
        when(global.runAtFixedRate(eq(owner),any(),eq(1L),eq(1L))).thenAnswer(call->{tick.set(call.getArgument(1));return clock;});
        var world=mock(World.class);var entity=mock(Entity.class);var chunks=new Chunk[40];
        for(int i=0;i<40;i++){int x=i;chunks[i]=mock(Chunk.class);when(chunks[i].getX()).thenReturn(x);when(chunks[i].isEntitiesLoaded()).thenReturn(true);when(chunks[i].getEntities()).thenReturn(new Entity[]{entity});when(world.getChunkAt(x,0)).thenReturn(chunks[i]);}
        when(world.getLoadedChunks()).thenReturn(chunks);when(world.isChunkLoaded(anyInt(),eq(0))).thenReturn(true);
        when(regions.runDelayed(eq(owner),eq(world),anyInt(),eq(0),any(),eq(1L))).thenAnswer(call->{var task=mock(ScheduledTask.class);Consumer<ScheduledTask> callback=call.getArgument(4);work.add(()->callback.accept(task));return task;});
        try(var bukkit=mockStatic(Bukkit.class)){
            bukkit.when(Bukkit::getGlobalRegionScheduler).thenReturn(global);bukkit.when(Bukkit::getRegionScheduler).thenReturn(regions);bukkit.when(Bukkit::getWorlds).thenReturn(List.of(world));
            bukkit.when(()->Bukkit.isOwnedByCurrentRegion(eq(world),anyInt(),anyInt())).thenReturn(true);bukkit.when(()->Bukkit.isOwnedByCurrentRegion(entity)).thenReturn(true);
            var one=new AtomicInteger();var two=new AtomicInteger();
            try(var first=LoadedEntityScanner.scan(owner,ignored->one.incrementAndGet());var second=LoadedEntityScanner.scan(owner,ignored->two.incrementAndGet())){
                tick.get().accept(clock);assertEquals(32,work.size());verify(world).getLoadedChunks();assertEquals(0,one.get());
                while(!work.isEmpty())work.remove().run();tick.get().accept(clock);assertEquals(8,work.size());
                while(!work.isEmpty())work.remove().run();tick.get().accept(clock);
                assertEquals(40,one.get());assertEquals(40,two.get());verify(clock).cancel();
            }
            verify(global,times(1)).runAtFixedRate(eq(owner),any(),eq(1L),eq(1L));
        }
    }
    @Test void closingBeforeTheFirstTickDoesNotReadAnyWorld()throws Exception{
        var owner=mock(Plugin.class);when(owner.isEnabled()).thenReturn(true);var global=mock(GlobalRegionScheduler.class);var clock=mock(ScheduledTask.class);
        var tick=new AtomicReference<Consumer<ScheduledTask>>();when(global.runAtFixedRate(eq(owner),any(),eq(1L),eq(1L))).thenAnswer(call->{tick.set(call.getArgument(1));return clock;});
        try(var bukkit=mockStatic(Bukkit.class)){
            bukkit.when(Bukkit::getGlobalRegionScheduler).thenReturn(global);
            var subscription=LoadedEntityScanner.scan(owner,ignored->fail("Cancelled scan ran"));subscription.close();tick.get().accept(clock);
            verify(clock).cancel();bukkit.verify(Bukkit::getWorlds,never());
        }
    }
    @Test void chunkVisitorsRespectEnvironmentAndNeverForceEntityData() throws Exception {
        var owner = mock(Plugin.class);
        when(owner.isEnabled()).thenReturn(true);
        var global = mock(GlobalRegionScheduler.class);
        var regions = mock(RegionScheduler.class);
        var clock = mock(ScheduledTask.class);
        var tick = new AtomicReference<Consumer<ScheduledTask>>();
        when(global.runAtFixedRate(eq(owner), any(), eq(1L), eq(1L))).thenAnswer(call -> {
            tick.set(call.getArgument(1));
            return clock;
        });
        var overworld = mock(World.class);
        var nether = mock(World.class);
        var chunk = mock(Chunk.class);
        when(overworld.getEnvironment()).thenReturn(World.Environment.NORMAL);
        when(overworld.getLoadedChunks()).thenReturn(new Chunk[0]);
        when(nether.getEnvironment()).thenReturn(World.Environment.NETHER);
        when(nether.getLoadedChunks()).thenReturn(new Chunk[] {chunk});
        when(nether.isChunkLoaded(0, 0)).thenReturn(true);
        when(nether.getChunkAt(0, 0)).thenReturn(chunk);
        when(regions.runDelayed(eq(owner), eq(nether), eq(0), eq(0), any(), eq(1L))).thenAnswer(call -> {
            var handle = mock(ScheduledTask.class);
            // The callback finishes before the handle exists on the global scheduler.
            call.<Consumer<ScheduledTask>>getArgument(4).accept(handle);
            return handle;
        });
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getGlobalRegionScheduler).thenReturn(global);
            bukkit.when(Bukkit::getRegionScheduler).thenReturn(regions);
            bukkit.when(Bukkit::getWorlds).thenReturn(List.of(overworld, nether));
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(nether, 0, 0)).thenReturn(true);
            var count = new AtomicInteger();
            try (var scan = LoadedEntityScanner.scanChunks(owner, World.Environment.NETHER, c -> count.incrementAndGet())) {
                tick.get().accept(clock);
                verify(overworld, never()).getLoadedChunks();
                verify(chunk, never()).isEntitiesLoaded();
                verify(clock).cancel();
            }
            try (var a = LoadedEntityScanner.scanChunks(owner, null, c -> count.incrementAndGet());
                 var b = LoadedEntityScanner.scan(owner, e -> fail("entities are unloaded"))) {
                tick.get().accept(clock);
                verify(chunk).isEntitiesLoaded();
                verify(chunk, never()).getEntities();
                verify(clock, times(2)).cancel();
            }
            assertEquals(2, count.get());
            verify(nether, times(2)).getLoadedChunks();
        }
    }

    @Test void slowRegionsCapBacklogAndCancellationReleasesWork() throws Exception {
        var owner = mock(Plugin.class);
        when(owner.isEnabled()).thenReturn(true);
        var global = mock(GlobalRegionScheduler.class);
        var regions = mock(RegionScheduler.class);
        var clock = mock(ScheduledTask.class);
        var tick = new AtomicReference<Consumer<ScheduledTask>>();
        when(global.runAtFixedRate(eq(owner), any(), eq(1L), eq(1L))).thenAnswer(call -> {
            tick.set(call.getArgument(1));
            return clock;
        });
        var world = mock(World.class);
        var refs = new Chunk[96];
        Arrays.fill(refs, mock(Chunk.class));
        when(world.getLoadedChunks()).thenReturn(refs);
        var queued = new ArrayList<ScheduledTask>();
        when(regions.runDelayed(eq(owner), eq(world), anyInt(), anyInt(), any(), eq(1L))).thenAnswer(call -> {
            var task = mock(ScheduledTask.class);
            queued.add(task);
            return task;
        });
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getGlobalRegionScheduler).thenReturn(global);
            bukkit.when(Bukkit::getRegionScheduler).thenReturn(regions);
            bukkit.when(Bukkit::getWorlds).thenReturn(List.of(world));
            try (var scan = LoadedEntityScanner.scanChunks(owner, null, c -> fail("work should be pending"))) {
                for (int i = 0; i < 4; i++) tick.get().accept(clock);
                assertEquals(64, queued.size());
                when(queued.getFirst().getExecutionState()).thenReturn(ScheduledTask.ExecutionState.CANCELLED);
                tick.get().accept(clock);
                assertEquals(65, queued.size());
            }
            verify(clock).cancel();
            for (int i = 1; i < queued.size(); i++) verify(queued.get(i)).cancel();
        }
    }
}
