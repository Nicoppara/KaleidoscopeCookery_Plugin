package net.kaleidoscope.lib.api.runtime;

import io.papermc.paper.threadedregions.scheduler.*;
import net.kaleidoscope.lib.api.scheduler.TaskHandle;
import org.bukkit.*;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.*;

/** Compatibility adapters route every migrated Folia task through its owning module. */
public final class ModuleTasks {
    private ModuleTasks() { }
    private static ScheduledTask submit(Plugin owner, boolean repeat, Consumer<ScheduledTask> callback, Function<Runnable,TaskHandle> schedule) {
        var task=new Task(owner,repeat);
        task.bind(schedule.apply(()->task.execute(callback)));
        return task;
    }
    private static final class Task implements ScheduledTask {
        final Plugin owner; final boolean repeat; volatile TaskHandle handle;
        volatile ExecutionState state=ExecutionState.IDLE;
        Task(Plugin owner,boolean repeat){this.owner=owner;this.repeat=repeat;}
        synchronized void bind(TaskHandle value){handle=value;if(state==ExecutionState.CANCELLED||state==ExecutionState.CANCELLED_RUNNING)value.cancel();}
        void execute(Consumer<ScheduledTask> callback){
            synchronized(this){if(state==ExecutionState.CANCELLED||state==ExecutionState.CANCELLED_RUNNING||state==ExecutionState.FINISHED)return;state=ExecutionState.RUNNING;}
            boolean failed=true;
            try{callback.accept(this);failed=false;}
            finally{synchronized(this){state=failed||state==ExecutionState.CANCELLED_RUNNING?ExecutionState.CANCELLED:repeat?ExecutionState.IDLE:ExecutionState.FINISHED;if(failed&&handle!=null)handle.cancel();}}
        }
        public Plugin getOwningPlugin(){return owner;}
        public boolean isRepeatingTask(){return repeat;}
        public synchronized CancelledState cancel(){
            if(state==ExecutionState.FINISHED)return CancelledState.ALREADY_EXECUTED;
            if(state==ExecutionState.CANCELLED||state==ExecutionState.CANCELLED_RUNNING)return CancelledState.CANCELLED_ALREADY;
            boolean running=state==ExecutionState.RUNNING;
            state=running?ExecutionState.CANCELLED_RUNNING:ExecutionState.CANCELLED;
            if(handle!=null)handle.cancel();
            return running?CancelledState.NEXT_RUNS_CANCELLED:CancelledState.CANCELLED_BY_CALLER;
        }
        public ExecutionState getExecutionState(){return handle!=null&&handle.cancelled()&&state==ExecutionState.IDLE?ExecutionState.CANCELLED:state;}
    }
    public static EntityScheduler entity(Entity entity){return new EntityScheduler(){
        public boolean execute(Plugin owner,Runnable task,Runnable retired,long delay){return runDelayed(owner,ignored->task.run(),retired,Math.max(1,delay))!=null;}
        public ScheduledTask run(Plugin owner,Consumer<ScheduledTask> task,Runnable retired){return runDelayed(owner,task,retired,1);}
        public ScheduledTask runDelayed(Plugin owner,Consumer<ScheduledTask> task,Runnable retired,long delay){
            if(!(owner instanceof ModulePlugin module))return entity.getScheduler().runDelayed(owner,task,retired,delay);
            return submit(owner,false,task,action->module.context().scheduler().entityLater(entity,delay,action,retired));
        }
        public ScheduledTask runAtFixedRate(Plugin owner,Consumer<ScheduledTask> task,Runnable retired,long delay,long period){
            if(!(owner instanceof ModulePlugin module))return entity.getScheduler().runAtFixedRate(owner,task,retired,delay,period);
            return submit(owner,true,task,action->module.context().scheduler().entityRepeating(entity,delay,period,action,retired));
        }
    };}
    public static GlobalRegionScheduler global(){return new GlobalRegionScheduler(){
        public void execute(Plugin owner,Runnable task){run(owner,ignored->task.run());}
        public ScheduledTask run(Plugin owner,Consumer<ScheduledTask> task){return runDelayed(owner,task,1);}
        public ScheduledTask runDelayed(Plugin owner,Consumer<ScheduledTask> task,long delay){
            if(!(owner instanceof ModulePlugin module))return Bukkit.getGlobalRegionScheduler().runDelayed(owner,task,delay);
            return submit(owner,false,task,action->module.context().scheduler().globalLater(delay,action));
        }
        public ScheduledTask runAtFixedRate(Plugin owner,Consumer<ScheduledTask> task,long delay,long period){
            if(!(owner instanceof ModulePlugin module))return Bukkit.getGlobalRegionScheduler().runAtFixedRate(owner,task,delay,period);
            return submit(owner,true,task,action->module.context().scheduler().globalRepeating(delay,period,action));
        }
        public void cancelTasks(Plugin owner){if(owner instanceof ModulePlugin)throw new UnsupportedOperationException("Cancel individual module task handles");Bukkit.getGlobalRegionScheduler().cancelTasks(owner);}
    };}
    public static RegionScheduler region(){return new RegionScheduler(){
        public void execute(Plugin owner,World world,int x,int z,Runnable task){run(owner,world,x,z,ignored->task.run());}
        public ScheduledTask run(Plugin owner,World world,int x,int z,Consumer<ScheduledTask> task){return runDelayed(owner,world,x,z,task,1);}
        public ScheduledTask runDelayed(Plugin owner,World world,int x,int z,Consumer<ScheduledTask> task,long delay){
            if(!(owner instanceof ModulePlugin module))return Bukkit.getRegionScheduler().runDelayed(owner,world,x,z,task,delay);
            return submit(owner,false,task,action->module.context().scheduler().regionLater(world,x,z,delay,action));
        }
        public ScheduledTask runAtFixedRate(Plugin owner,World world,int x,int z,Consumer<ScheduledTask> task,long delay,long period){
            if(!(owner instanceof ModulePlugin module))return Bukkit.getRegionScheduler().runAtFixedRate(owner,world,x,z,task,delay,period);
            return submit(owner,true,task,action->module.context().scheduler().regionRepeating(world,x,z,delay,period,action));
        }
    };}
    public static AsyncScheduler async(){return new AsyncScheduler(){
        public ScheduledTask runNow(Plugin owner,Consumer<ScheduledTask> task){
            if(!(owner instanceof ModulePlugin module))return Bukkit.getAsyncScheduler().runNow(owner,task);
            return submit(owner,false,task,action->module.context().scheduler().async(action));
        }
        public ScheduledTask runDelayed(Plugin owner,Consumer<ScheduledTask> task,long delay,TimeUnit unit){
            if(!(owner instanceof ModulePlugin module))return Bukkit.getAsyncScheduler().runDelayed(owner,task,delay,unit);
            return submit(owner,false,task,action->module.context().scheduler().asyncLater(Duration.ofMillis(Math.max(1,unit.toMillis(delay))),action));
        }
        public ScheduledTask runAtFixedRate(Plugin owner,Consumer<ScheduledTask> task,long delay,long period,TimeUnit unit){
            if(!(owner instanceof ModulePlugin module))return Bukkit.getAsyncScheduler().runAtFixedRate(owner,task,delay,period,unit);
            return submit(owner,true,task,action->module.context().scheduler().asyncRepeating(Duration.ofMillis(Math.max(1,unit.toMillis(delay))),Duration.ofMillis(Math.max(1,unit.toMillis(period))),action));
        }
        public void cancelTasks(Plugin owner){if(owner instanceof ModulePlugin)throw new UnsupportedOperationException("Cancel individual module task handles");Bukkit.getAsyncScheduler().cancelTasks(owner);}
    };}
}
