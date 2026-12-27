package net.kaleidoscope.lib.bukkit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.scheduler.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.junit.jupiter.api.Test;

class ModuleEntitiesTest {
    @Test void failureToReadSourceVelocityCompletesTheTeleportFuture(){
        var context=mock(ModuleContext.class);var scheduler=mock(ModuleScheduler.class);var player=mock(Player.class);
        when(context.active()).thenReturn(true);when(context.scheduler()).thenReturn(scheduler);var queue=new ArrayDeque<Runnable>();
        when(scheduler.entity(eq(player),any(),any())).thenAnswer(call->{queue.add(call.getArgument(1));return mock(TaskHandle.class);});
        when(player.getVelocity()).thenThrow(new IllegalStateException("retired entity"));
        var service=new ModuleEntities(context,mock(SharedPlayerSessions.class));
        var result=service.teleportThenPreservingVelocity(player,new Location(mock(World.class),0,70,0),()->fail()).toCompletableFuture();
        queue.remove().run();assertTrue(result.isCompletedExceptionally());service.close();
    }
    @Test void velocityIsCapturedAtSourceAndRestoredBeforeArrival(){
        var context=mock(ModuleContext.class);var scheduler=mock(ModuleScheduler.class);var player=mock(Player.class);
        when(context.active()).thenReturn(true);when(context.scheduler()).thenReturn(scheduler);var queue=new ArrayDeque<Runnable>();
        when(scheduler.entity(eq(player),any(),any())).thenAnswer(call->{queue.add(call.getArgument(1));return mock(TaskHandle.class);});
        var motion=new org.bukkit.util.Vector(.5,.2,-.3);when(player.getVelocity()).thenReturn(motion);
        var nativeResult=new CompletableFuture<Boolean>();when(player.teleportAsync(any(Location.class),eq(TeleportCause.PLUGIN),eq(io.papermc.paper.entity.TeleportFlag.EntityState.RETAIN_PASSENGERS))).thenReturn(nativeResult);
        var service=new ModuleEntities(context,mock(SharedPlayerSessions.class));var result=service.teleportThenPreservingVelocity(player,new Location(mock(World.class),0,70,0),()->verify(player).setVelocity(new org.bukkit.util.Vector(.5,.2,-.3))).toCompletableFuture();
        verify(player,never()).getVelocity();queue.remove().run();motion.setX(99);nativeResult.complete(true);
        verify(player,never()).setVelocity(any());queue.remove().run();assertTrue(result.join());service.close();
    }
    @Test void arrivalRunsAfterSuccessfulTeleportOnTheDestinationScheduler() {
        ModuleContext context=mock(ModuleContext.class);ModuleScheduler scheduler=mock(ModuleScheduler.class);
        when(context.active()).thenReturn(true);when(context.scheduler()).thenReturn(scheduler);
        var queue=new ArrayDeque<Runnable>();Player player=mock(Player.class);
        when(scheduler.entity(eq(player),any(),any())).thenAnswer(call->{queue.add(call.getArgument(1));return mock(TaskHandle.class);});
        var teleport=new CompletableFuture<Boolean>();
        when(player.teleportAsync(any(Location.class),eq(TeleportCause.PLUGIN))).thenReturn(teleport);
        var service=new ModuleEntities(context,mock(SharedPlayerSessions.class));
        var arrived=new AtomicBoolean();Location destination=new Location(mock(World.class),10,70,20);
        var result=service.teleportThen(player,destination,()->arrived.set(true)).toCompletableFuture();
        destination.setX(900);
        assertFalse(result.isDone());queue.remove().run();
        verify(player).teleportAsync(argThat(location->location.getX()==10),eq(TeleportCause.PLUGIN));
        teleport.complete(true);assertFalse(arrived.get());assertFalse(result.isDone());
        queue.remove().run();assertTrue(result.join());assertTrue(arrived.get());service.close();
    }
    @Test void rejectionRetirementAndCloseNeverRunArrival() {
        ModuleContext context=mock(ModuleContext.class);ModuleScheduler scheduler=mock(ModuleScheduler.class);
        when(context.active()).thenReturn(true);when(context.scheduler()).thenReturn(scheduler);
        var queue=new ArrayDeque<Runnable>();Player player=mock(Player.class);
        when(scheduler.entity(eq(player),any(),any())).thenAnswer(call->{queue.add(call.getArgument(1));return mock(TaskHandle.class);});
        when(player.teleportAsync(any(Location.class),eq(TeleportCause.PLUGIN))).thenReturn(CompletableFuture.completedFuture(false));
        var service=new ModuleEntities(context,mock(SharedPlayerSessions.class));
        var location=new Location(mock(World.class),0,70,0);
        var rejected=service.teleportThen(player,location,()->fail("Rejected teleport ran arrival")).toCompletableFuture();
        queue.remove().run();assertFalse(rejected.join());assertTrue(queue.isEmpty());
        when(scheduler.entity(eq(player),any(),any())).thenAnswer(call->{((Runnable)call.getArgument(2)).run();return mock(TaskHandle.class);});
        assertFalse(service.teleport(player,location).toCompletableFuture().join());
        when(scheduler.entity(eq(player),any(),any())).thenAnswer(call->{queue.add(call.getArgument(1));return mock(TaskHandle.class);});
        var closed=service.teleportThen(player,location,()->fail("Closed module ran arrival")).toCompletableFuture();
        service.close();assertFalse(closed.join());queue.remove().run();
    }
    @Test void closingDuringTeleportIgnoresLateCompletion() {
        var context=mock(ModuleContext.class);var scheduler=mock(ModuleScheduler.class);var player=mock(Player.class);
        when(context.active()).thenReturn(true);when(context.scheduler()).thenReturn(scheduler);
        var queue=new ArrayDeque<Runnable>();
        when(scheduler.entity(eq(player),any(),any())).thenAnswer(call->{queue.add(call.getArgument(1));return mock(TaskHandle.class);});
        var nativeResult=new CompletableFuture<Boolean>();
        when(player.teleportAsync(any(Location.class),eq(TeleportCause.PLUGIN))).thenReturn(nativeResult);
        var service=new ModuleEntities(context,mock(SharedPlayerSessions.class));
        var result=service.teleportThen(player,new Location(mock(World.class),0,70,0),()->fail("Closed module ran arrival")).toCompletableFuture();
        queue.remove().run();service.close();assertFalse(result.join());
        nativeResult.complete(true);assertTrue(queue.isEmpty());
    }
}
