package net.kaleidoscope.lib.bukkit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.Duration;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;
import io.papermc.paper.threadedregions.scheduler.*;
import org.bukkit.Server;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

class BukkitModuleSchedulerTest {
    @Test void rejectedSubmissionAndFailingRepeatReleaseTheirHandles() {
        Plugin plugin=mock(Plugin.class);Server server=mock(Server.class);GlobalRegionScheduler global=mock(GlobalRegionScheduler.class);
        when(plugin.getServer()).thenReturn(server);when(server.getGlobalRegionScheduler()).thenReturn(global);
        when(global.runDelayed(eq(plugin),any(),eq(1L))).thenThrow(new IllegalStateException("scheduler stopped"));
        var scheduler=new BukkitModuleScheduler(plugin,()->true);scheduler.activate();
        assertThrows(IllegalStateException.class,()->scheduler.global(()->{}));
        assertEquals(0,scheduler.pendingTasks());
        ScheduledTask task=mock(ScheduledTask.class);AtomicReference<Consumer<ScheduledTask>> callback=new AtomicReference<>();
        when(global.runAtFixedRate(eq(plugin),any(),eq(1L),eq(5L))).thenAnswer(call->{callback.set(call.getArgument(1));return task;});
        var handle=scheduler.globalRepeating(1,5,()->{throw new IllegalArgumentException("tick failed");});
        assertThrows(IllegalArgumentException.class,()->callback.get().accept(task));
        assertTrue(handle.cancelled());assertEquals(0,scheduler.pendingTasks());verify(task).cancel();scheduler.close();
    }
    @Test void aRejectedStagedTaskDoesNotPreventOtherTasksStarting() {
        Plugin plugin=mock(Plugin.class);Server server=mock(Server.class);GlobalRegionScheduler global=mock(GlobalRegionScheduler.class);
        when(plugin.getServer()).thenReturn(server);when(server.getGlobalRegionScheduler()).thenReturn(global);
        when(global.runDelayed(eq(plugin),any(),eq(1L))).thenThrow(new IllegalStateException("rejected"));
        when(global.runDelayed(eq(plugin),any(),eq(2L))).thenReturn(mock(ScheduledTask.class));
        var scheduler=new BukkitModuleScheduler(plugin,()->true);scheduler.globalLater(1,()->{});var accepted=scheduler.globalLater(2,()->{});
        assertThrows(IllegalStateException.class,scheduler::activate);verify(global).runDelayed(eq(plugin),any(),eq(2L));
        assertEquals(1,scheduler.pendingTasks());scheduler.close();assertTrue(accepted.cancelled());
    }
    @Test void synchronousRetirementIsDeliveredOnlyOnce() {
        Plugin plugin=mock(Plugin.class);var entity=mock(org.bukkit.entity.Entity.class);var nativeScheduler=mock(EntityScheduler.class);
        when(entity.getScheduler()).thenReturn(nativeScheduler);
        when(nativeScheduler.runDelayed(eq(plugin),any(),any(),eq(1L))).thenAnswer(call->{((Runnable)call.getArgument(2)).run();return null;});
        var calls=new AtomicInteger();var scheduler=new BukkitModuleScheduler(plugin,()->true);scheduler.activate();
        assertTrue(scheduler.entity(entity,()->fail(),calls::incrementAndGet).cancelled());assertEquals(1,calls.get());assertEquals(0,scheduler.pendingTasks());scheduler.close();
    }
    @Test void alreadyRetiredEntitiesCompleteTheirRetirementCallback() {
        Plugin plugin=mock(Plugin.class);
        var entity=mock(org.bukkit.entity.Entity.class);
        var nativeScheduler=mock(EntityScheduler.class);
        when(entity.getScheduler()).thenReturn(nativeScheduler);
        var retired=new AtomicInteger();
        var scheduler=new BukkitModuleScheduler(plugin,()->true);
        scheduler.activate();
        var handle=scheduler.entity(entity,()->fail("Retired entity task ran"),retired::incrementAndGet);
        assertTrue(handle.cancelled());
        assertEquals(1,retired.get());
        scheduler.close();
    }
    @Test void stagedTasksWaitForActivationAndCloseCancelsThem() {
        Plugin plugin = mock(Plugin.class); Server server = mock(Server.class); GlobalRegionScheduler global = mock(GlobalRegionScheduler.class);
        ScheduledTask task = mock(ScheduledTask.class); AtomicReference<Consumer<ScheduledTask>> callback = new AtomicReference<>();
        when(plugin.getServer()).thenReturn(server); when(server.getGlobalRegionScheduler()).thenReturn(global);
        when(global.runAtFixedRate(eq(plugin), any(), eq(1L), eq(5L))).thenAnswer(call -> { callback.set(call.getArgument(1)); return task; });
        AtomicBoolean active = new AtomicBoolean(); AtomicInteger calls = new AtomicInteger();
        BukkitModuleScheduler scheduler = new BukkitModuleScheduler(plugin, active::get);
        var handle = scheduler.globalRepeating(1, 5, calls::incrementAndGet);
        verifyNoInteractions(global);
        active.set(true); scheduler.activate(); callback.get().accept(task); assertEquals(1, calls.get());
        active.set(false); callback.get().accept(task); assertEquals(1, calls.get());
        scheduler.close(); assertTrue(handle.cancelled()); verify(task).cancel();
        assertThrows(IllegalStateException.class, () -> scheduler.global(() -> { }));
    }
    @Test void cancellationBeforeActivationNeverSchedulesWorkAndBadDelaysFailEarly() {
        Plugin plugin = mock(Plugin.class); AtomicInteger calls = new AtomicInteger();
        BukkitModuleScheduler scheduler = new BukkitModuleScheduler(plugin, () -> true);
        var handle = scheduler.global(calls::incrementAndGet); handle.cancel(); scheduler.activate();
        verifyNoInteractions(plugin); assertEquals(0, calls.get());
        assertThrows(IllegalArgumentException.class, () -> scheduler.globalLater(0, () -> { }));
        assertThrows(IllegalArgumentException.class, () -> scheduler.asyncLater(Duration.ZERO, () -> { }));
        scheduler.close();
    }
}
