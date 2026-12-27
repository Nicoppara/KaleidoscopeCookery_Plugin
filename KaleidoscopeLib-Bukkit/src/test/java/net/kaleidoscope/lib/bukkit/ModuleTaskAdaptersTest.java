package net.kaleidoscope.lib.bukkit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.concurrent.atomic.AtomicReference;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.runtime.*;
import net.kaleidoscope.lib.api.scheduler.*;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.junit.jupiter.api.Test;

class ModuleTaskAdaptersTest {
    @Test void cancellationDuringImmediateExecutionCancelsTheLaterBoundHandle(){
        var module=mock(ModulePlugin.class);var context=mock(ModuleContext.class);var scheduler=mock(ModuleScheduler.class);var handle=mock(TaskHandle.class);
        when(module.context()).thenReturn(context);when(context.scheduler()).thenReturn(scheduler);
        when(scheduler.async(any())).thenAnswer(call->{((Runnable)call.getArgument(0)).run();return handle;});
        var task=ModuleTasks.async().runNow(module,ScheduledTask::cancel);
        verify(handle).cancel();assertEquals(ScheduledTask.ExecutionState.CANCELLED,task.getExecutionState());
    }
    @Test void failingRepeatingAdapterCancelsAndDoesNotRunAgain(){
        var module=mock(ModulePlugin.class);var context=mock(ModuleContext.class);var scheduler=mock(ModuleScheduler.class);var handle=mock(TaskHandle.class);
        when(module.context()).thenReturn(context);when(context.scheduler()).thenReturn(scheduler);var action=new AtomicReference<Runnable>();
        when(scheduler.globalRepeating(eq(1L),eq(5L),any())).thenAnswer(call->{action.set(call.getArgument(2));return handle;});
        var task=ModuleTasks.global().runAtFixedRate(module,ignored->{throw new IllegalStateException("failed");},1,5);
        assertThrows(IllegalStateException.class,()->action.get().run());verify(handle).cancel();assertEquals(ScheduledTask.ExecutionState.CANCELLED,task.getExecutionState());
        assertDoesNotThrow(()->action.get().run());
    }
    @Test void failedFacadeRegistrationDoesNotPoisonTheNextConstruction(){
        var failed=mock(ModuleContext.class);doThrow(new IllegalStateException("closed")).when(failed).own(any());
        assertThrows(IllegalStateException.class,()->new TestFacade(failed));
        var context=mock(ModuleContext.class);var registration=new AtomicReference<AutoCloseable>();
        when(context.own(any())).thenAnswer(call->{registration.set(call.getArgument(0));return call.getArgument(0);});
        var facade=new TestFacade(context);
        assertSame(facade,ModulePlugin.module(TestFacade.class));
        assertDoesNotThrow(()->registration.get().close());
        assertThrows(IllegalStateException.class,()->ModulePlugin.module(TestFacade.class));
    }
    private static final class TestFacade extends ModulePlugin { TestFacade(ModuleContext context){super(context,"SchedulerTestFacade","1");} }
}
