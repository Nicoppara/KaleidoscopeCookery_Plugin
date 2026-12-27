package com.dirges.kaleidoscope.grilling.grill;

import com.dirges.kaleidoscope.grilling.pantry.OilPressApi;
import org.bukkit.*;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.*;
import org.bukkit.plugin.Plugin;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;

/** Trusted plugin API. Call individual operations on the target region and own the supplied stack/actor. */
public final class GrillAutomationApi {
    public static final int DEFAULT_LEASE_TIMEOUT_TICKS=200;
    public enum Status {SUCCESS,INVALID_TARGET,CLIENT_SIDE,NOT_LIT,INVALID_INPUT,FULL,EMPTY,WRONG_PHASE,COOLDOWN,INSUFFICIENT_RESOURCE,NOT_READY,REGION_UNAVAILABLE}
    public record Snapshot(boolean lit,int phase,int flips,int occupied,int flipCooldown,boolean seasoned,boolean failed,UUID automationOwner){}
    public record Result(Status status,int affected,ItemStack output,ItemStack heldReplacement){
        public boolean success(){return status==Status.SUCCESS;}
        public boolean shouldReplaceHeld(){return !heldReplacement.isEmpty();}
        public static Result failure(Status status){return new Result(status,0,ItemStack.empty(),ItemStack.empty());}
        public static Result success(int count){return new Result(Status.SUCCESS,count,ItemStack.empty(),ItemStack.empty());}
    }
    private record Key(UUID world,int x,int y,int z){static Key of(Location at){return new Key(at.getWorld().getUID(),at.getBlockX(),at.getBlockY(),at.getBlockZ());}}
    private static final class Entry {
        final WeakReference<GrillController> controller;final Location at;final Plugin plugin;
        final Set<CompletableFuture<Boolean>> pending=ConcurrentHashMap.newKeySet();
        Entry(GrillController controller,Location at,Plugin plugin){this.controller=new WeakReference<>(controller);this.at=at.clone();this.plugin=plugin;}
        void cancel(){for(var future:pending)future.complete(false);pending.clear();}
    }
    private static final ConcurrentMap<Key,Entry> ACTIVE=new ConcurrentHashMap<>();
    private GrillAutomationApi(){}
    private static GrillController grill(Location at){return at==null||at.getWorld()==null?null:OilPressApi.controller(at,GrillController.class);}
    private static Result run(Location at,GrillController.Operation operation,ItemStack input,LivingEntity actor,EquipmentSlot slot,boolean simulate,boolean consume){
        var grill=grill(at);if(grill==null)return Result.failure(at!=null&&at.getWorld()!=null&&(!Bukkit.isOwnedByCurrentRegion(at)||!at.getWorld().isChunkLoaded(at.getBlockX()>>4,at.getBlockZ()>>4))?Status.REGION_UNAVAILABLE:Status.INVALID_TARGET);
        return grill.automate(operation,input,actor,slot,simulate,consume);
    }
    public static boolean acceptsRawSkewer(ItemStack item){var plugin=net.kaleidoscope.lib.api.runtime.ModulePlugin.module(com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin.class);return plugin.isEnabled()&&GrillController.automationRaw(plugin,item);}
    public static Result insertSkewer(Location at,ItemStack item,boolean simulate){return insertSkewer(at,item,simulate,true);}
    public static Result insertSkewer(Location at,ItemStack item,boolean simulate,boolean consume){return run(at,GrillController.Operation.INSERT,item,null,EquipmentSlot.HAND,simulate,consume);}
    public static Result brushOil(Location at,ItemStack item,boolean simulate){return brushOil(at,item,simulate,true);}
    public static Result brushOil(Location at,ItemStack item,boolean simulate,boolean consume){return run(at,GrillController.Operation.OIL,item,null,EquipmentSlot.HAND,simulate,consume);}
    public static Result flip(Location at,boolean simulate){return run(at,GrillController.Operation.FLIP,ItemStack.empty(),null,EquipmentSlot.HAND,simulate,false);}
    public static Result season(Location at,ItemStack item,boolean simulate){return season(at,item,simulate,true);}
    public static Result season(Location at,ItemStack item,boolean simulate,boolean consume){return run(at,GrillController.Operation.SEASON,item,null,EquipmentSlot.HAND,simulate,consume);}
    public static Result extract(Location at,boolean simulate){return run(at,GrillController.Operation.EXTRACT,ItemStack.empty(),null,EquipmentSlot.HAND,simulate,false);}
    public static Result ignite(Location at,ItemStack item,LivingEntity actor,boolean simulate){return ignite(at,item,actor,EquipmentSlot.HAND,simulate);}
    public static Result ignite(Location at,ItemStack item,LivingEntity actor,EquipmentSlot slot,boolean simulate){return run(at,GrillController.Operation.IGNITE,item,actor,slot,simulate,true);}
    public static Result extinguish(Location at,boolean simulate){return run(at,GrillController.Operation.EXTINGUISH,ItemStack.empty(),null,EquipmentSlot.HAND,simulate,false);}
    public static Snapshot snapshot(Location at){var grill=grill(at);return grill==null?null:grill.automationSnapshot();}
    public static boolean acquire(Location at,UUID owner){var grill=grill(at);return grill!=null&&grill.automationAcquire(owner);}
    public static boolean heartbeat(Location at,UUID owner){var grill=grill(at);return grill!=null&&grill.automationHeartbeat(owner);}
    public static boolean release(Location at,UUID owner){var grill=grill(at);return grill!=null&&grill.automationRelease(owner);}
    public static boolean forceUnlock(Location at){var grill=grill(at);return grill!=null&&grill.automationForceUnlock();}
    public static void trackLoadedLease(GrillController grill,Location at,Plugin plugin){
        if(!plugin.isEnabled())return;
        ACTIVE.compute(Key.of(at),(key,old)->{if(old!=null&&old.controller.get()==grill)return old;if(old!=null)old.cancel();return new Entry(grill,at,plugin);});
        if(!plugin.isEnabled())untrackExpiredLease(grill,at);
    }
    public static void untrackExpiredLease(GrillController grill,Location at){var key=Key.of(at);var entry=ACTIVE.get(key);if(entry!=null&&entry.controller.get()==grill&&ACTIVE.remove(key,entry))entry.cancel();}
    public static void clearTracking(){for(var entry:ACTIVE.values())entry.cancel();ACTIVE.clear();}
    /** Folia replacement for the source's synchronous server-wide loop; never loads chunks. */
    public static CompletableFuture<Integer> forceUnlockAll() {
        if (ACTIVE.isEmpty()) return CompletableFuture.completedFuture(0);
        var jobs = new ArrayList<CompletableFuture<Boolean>>();
        int unlocked = 0;
        for (var mapping : List.copyOf(ACTIVE.entrySet())) {
            var key = mapping.getKey();
            var entry = mapping.getValue();
            if (ACTIVE.get(key) != entry) continue;
            try {
                if (Bukkit.isOwnedByCurrentRegion(entry.at)) {
                    if (unlockCurrent(key, entry)) unlocked++;
                } else {
                    jobs.add(scheduleUnlock(key, entry));
                }
            } catch (RuntimeException unavailable) {
                // A world may unload after the lease snapshot was taken.
            }
        }
        if (jobs.isEmpty()) return CompletableFuture.completedFuture(unlocked);
        int local = unlocked;
        return CompletableFuture.allOf(jobs.toArray(CompletableFuture[]::new)).thenApply(done -> {
            int total = local;
            for (var job : jobs) if (job.getNow(false)) total++;
            return total;
        });
    }

    private static boolean unlockCurrent(Key key, Entry entry) {
        var expected = entry.controller.get();
        return expected != null && entry.plugin.isEnabled() && ACTIVE.get(key) == entry
                && grill(entry.at) == expected && expected.automationForceUnlock();
    }

    private static CompletableFuture<Boolean> scheduleUnlock(Key key, Entry entry) {
        var result = new CompletableFuture<Boolean>();
        entry.pending.add(result);
        if (ACTIVE.get(key) == entry) {
            try {
                net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(entry.plugin, entry.at, task -> {
                    if (!entry.pending.remove(result)) return;
                    try {
                        result.complete(unlockCurrent(key, entry));
                    } catch (RuntimeException unavailable) {
                        result.complete(false);
                    }
                });
                return result;
            } catch (RuntimeException stopped) {
                // Fall through to retire this job if scheduling raced shutdown.
            }
        }
        entry.pending.remove(result);
        result.complete(false);
        return result;
    }
}
