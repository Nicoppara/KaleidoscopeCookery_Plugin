package com.dirges.kaleidoscope.runtime.block;
import java.util.*;
import java.util.concurrent.atomic.*;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kaleidoscope.lib.api.scheduler.*;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class ChunkReadinessTest {
    @Test void coalescesPollsRetainsQueuedCallbacksAndRepeatsAfterReload()throws Exception {
        var plugin=mock(ModulePlugin.class);var context=mock(ModuleContext.class);var scheduler=mock(ModuleScheduler.class);var task=mock(TaskHandle.class);
        when(plugin.context()).thenReturn(context);when(context.scheduler()).thenReturn(scheduler);
        var tick=new AtomicReference<Runnable>();when(scheduler.globalRepeating(eq(1L),eq(10L),any())).thenAnswer(call->{tick.set(call.getArgument(2));return task;});
        var resources=new ArrayList<AutoCloseable>();when(context.own(any())).thenAnswer(call->{resources.add(call.getArgument(0));return call.getArgument(0);});
        var world=new Object();var chunk=new Object();var loaded=new AtomicReference<Object>(chunk);
        var work=new ArrayDeque<Runnable>();var called=new AtomicInteger();
        var one=ChunkReadiness.owner(plugin,world,key->loaded.get(),work::add);var persistent=ChunkReadiness.owner(plugin,world,key->loaded.get(),work::add);
        one.subscribe(7,called::incrementAndGet);persistent.subscribeEachLoad(7,called::incrementAndGet);
        tick.get().run();assertEquals(2,work.size());assertEquals(0,called.get());verify(task,never()).cancel();
        while(!work.isEmpty())work.remove().run();assertEquals(2,called.get());tick.get().run();assertTrue(work.isEmpty());
        loaded.set(null);tick.get().run();loaded.set(chunk);tick.get().run();
        assertEquals(1,work.size());work.remove().run();assertEquals(3,called.get());
        loaded.set(null);tick.get().run();loaded.set(chunk);tick.get().run();
        persistent.cancelAll();work.remove().run();assertEquals(3,called.get());
        verify(task).cancel();verify(scheduler,times(1)).globalRepeating(eq(1L),eq(10L),any());
        for(var resource:resources)resource.close();
    }
    @Test void oldShapeSignaturePreservesArgumentOrder(){
        var shape=new CompatibleBlockShape(){
            public Object getShape(Object b,Object s,Object w,Object p,Object c){return List.of(b,s,w,p,c);}
            public Object getCollisionShape(Object b,Object s,Object w,Object p,Object c){return getShape(b,s,w,p,c);}
            public Object getSupportShape(Object b,Object s,Object w,Object p){return List.of(b,s,w,p);}
        };
        var args=new Object[]{"state","world","pos","context"};
        assertEquals(List.of("block","state","world","pos","context"),shape.getShape("block",args));
        assertEquals(shape.getShape("block",args),shape.getCollisionShape("block",args));
        assertEquals(List.of("block","state","world","pos"),shape.getSupportShape("block",args));
    }
}
