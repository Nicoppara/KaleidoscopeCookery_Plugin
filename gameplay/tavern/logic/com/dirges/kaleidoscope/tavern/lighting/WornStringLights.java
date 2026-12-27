package com.dirges.kaleidoscope.tavern.lighting;

import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import io.papermc.paper.event.player.PlayerTrackEntityEvent;
import io.papermc.paper.event.player.PlayerUntrackEntityEvent;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.MainHand;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import com.dirges.kaleidoscope.runtime.compat.EquipmentChangeCompat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Only wearers tick. CE virtual displays reuse cached packets and never become server entities. */
public final class WornStringLights implements Listener,AutoCloseable {
    private final class Wear {
        final LivingEntity actor;final UUID id,world;final Object nativeActor;
        final Map<UUID,net.momirealms.craftengine.core.entity.player.Player> viewers=new ConcurrentHashMap<>();
        volatile ItemDisplaySlots slots;volatile ScheduledTask task;
        volatile net.momirealms.craftengine.core.item.Item item;
        BlockPos anchor;
        WearableLightTransform.Input lastPose;
        net.momirealms.craftengine.core.item.Item lastItem;
        double lastX, lastY, lastZ;
        int lastLight;
        boolean lastHidden;
        Wear(LivingEntity actor){this.actor=actor;id=actor.getUniqueId();world=actor.getWorld().getUID();nativeActor=CraftEntityProxy.INSTANCE.getEntity(actor);}
    }
    private final KaleidoscopeTavernPlugin plugin;
    private final Map<UUID,Wear> wearing=new ConcurrentHashMap<>();
    private static final class EquipmentWatch {
        final LivingEntity actor;
        volatile ScheduledTask task;

        EquipmentWatch(LivingEntity actor) { this.actor = actor; }
        void cancel() { if (task != null) task.cancel(); }
    }
    private final Map<UUID,EquipmentWatch> equipmentWatches=new ConcurrentHashMap<>();
    private final AtomicBoolean reported=new AtomicBoolean();
    private volatile boolean closed;
    private volatile Listener equipmentChanges;
    public WornStringLights(KaleidoscopeTavernPlugin plugin){this.plugin=plugin;}
    private boolean active(Wear wear){return !closed&&plugin.isEnabled()&&wearing.get(wear.id)==wear;}
    private static boolean humanoid(LivingEntity actor){return actor instanceof Player||actor instanceof ArmorStand;}
    public void start(){
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);
        equipmentChanges = EquipmentChangeCompat.tryRegisterNative(plugin, EnumSet.of(EquipmentSlot.CHEST), this::watch);
        com.dirges.kaleidoscope.runtime.util.LoadedEntityScanner.scan(plugin,entity->{if(!closed&&entity instanceof LivingEntity living)watch(living);});
    }
    private void pollEquipment(LivingEntity actor) {
        var id = actor.getUniqueId();
        var previous = equipmentWatches.get(id);
        if (previous != null && previous.actor == actor) return;
        // Retiring the old entity must never remove a replacement with the same UUID.
        var next = new EquipmentWatch(actor);
        previous = equipmentWatches.put(id, next);
        if (previous != null) previous.cancel();
        try {
            next.task = net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(actor).runAtFixedRate(plugin, task -> {
                if (closed || equipmentWatches.get(id) != next || !actor.isValid()) {
                    equipmentWatches.remove(id, next);
                    task.cancel();
                    return;
                }
                watch(actor);
            }, () -> equipmentWatches.remove(id, next), 20, 20);
        } finally {
            if (next.task == null || closed || equipmentWatches.get(id) != next) {
                equipmentWatches.remove(id, next);
                next.cancel();
            }
        }
    }
    private void watch(LivingEntity actor){
        if(closed||!plugin.isEnabled()||!humanoid(actor)||!Bukkit.isOwnedByCurrentRegion(actor)||!actor.isValid())return;
        // Non-ticking stands may not report equipment changes.
        if (equipmentChanges == null || actor instanceof ArmorStand) {
            pollEquipment(actor);
        }
        var equipment=actor.getEquipment();var stack=equipment==null?null:equipment.getChestplate();Wear old=wearing.get(actor.getUniqueId());
        if(stack==null||stack.isEmpty()||!StringLightRules.light(Items.id(stack))){if(old!=null&&old.actor==actor)retire(old);return;}
        if(old!=null&&old.actor==actor&&old.world.equals(actor.getWorld().getUID())&&old.nativeActor==CraftEntityProxy.INSTANCE.getEntity(actor)){old.item=ItemStackUtils.wrap(stack).copy();if(old.viewers.isEmpty())seed(old);if(!old.viewers.isEmpty())ensureTick(old);return;}
        var wear=new Wear(actor);wear.item=ItemStackUtils.wrap(stack).copy();
        synchronized(wearing){if(closed)return;old=wearing.put(wear.id,wear);}if(old!=null)retire(old);
        seed(wear);if(!wear.viewers.isEmpty())ensureTick(wear);
    }
    private void ensureTick(Wear wear){if(!active(wear)||wear.task!=null)return;wear.task=net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(wear.actor).runAtFixedRate(plugin,task->tick(wear),()->retire(wear),1,1);if(wear.task==null)retire(wear);else if(!active(wear))wear.task.cancel();}
    private void seed(Wear wear){
        for(Player viewer:wear.actor.getTrackedBy()){var user=BukkitAdaptor.adapt(viewer);if(user!=null)wear.viewers.put(viewer.getUniqueId(),user);}
        // shortcut: vanilla does not synchronize F5 camera mode; self displays also reach first-person rendering.
        if(wear.actor instanceof Player player){var user=BukkitAdaptor.adapt(player);if(user!=null)wear.viewers.put(player.getUniqueId(),user);}
    }
    private void tick(Wear wear){
        if(!active(wear)||!wear.actor.isValid()||!wear.actor.getWorld().getUID().equals(wear.world)||CraftEntityProxy.INSTANCE.getEntity(wear.actor)!=wear.nativeActor){retire(wear);return;}
        if(wear.viewers.isEmpty()){if(wear.slots!=null)wear.slots.deactivate();wear.slots=null;wear.anchor=null;wear.task.cancel();wear.task=null;return;}
        try{
            var at=wear.actor.getLocation();
            boolean created=false;
            if (wear.anchor == null || Math.abs(at.getBlockX() - wear.anchor.x()) > 8
                    || Math.abs(at.getBlockY() - wear.anchor.y()) > 8 || Math.abs(at.getBlockZ() - wear.anchor.z()) > 8) {
                BlockPos next = new BlockPos(at.getBlockX(), at.getBlockY(), at.getBlockZ());
                if(wear.slots!=null)wear.slots.deactivate();wear.anchor=next;wear.slots=new ItemDisplaySlots(plugin,next,1,1,4f);created=true;if(!active(wear)){wear.slots.deactivate();return;}
            }
            Pose pose=wear.actor.getPose();var nativePose=com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().wornPose(wear.actor);
            // Shift also descends in creative flight; it must not lower a standing torso.
            boolean crouch=pose==Pose.SNEAKING;float rootPitch=0,extraYaw=0;
            boolean swim=pose==Pose.SWIMMING;
            if(swim)rootPitch=(float)Math.toRadians(-90-(wear.actor.isInWater()?at.getPitch():0));
            if(pose==Pose.FALL_FLYING){float ticks=nativePose.flightTicks();rootPitch=(float)Math.toRadians(-90-at.getPitch())*Math.min(1,ticks*ticks/100f);var velocity=wear.actor.getVelocity();var look=at.getDirection();double a=velocity.getX()*velocity.getX()+velocity.getZ()*velocity.getZ(),b=look.getX()*look.getX()+look.getZ()*look.getZ();if(a>0&&b>0)extraYaw=(float)(Math.signum(velocity.getX()*look.getZ()-velocity.getZ()*look.getX())*Math.acos(Math.clamp((velocity.getX()*look.getX()+velocity.getZ()*look.getZ())/Math.sqrt(a*b),-1,1)));}
            int deathTicks=nativePose.deathTicks();float roll=deathTicks<=0?0:(float)Math.PI/2*Math.min(1,(float)Math.sqrt(Math.max(0,(deathTicks-1)/20f*1.6f)));
            int bed=pose==Pose.SLEEPING?nativePose.bedDirection():-1;
            float bodyX=crouch?.5f:0,bodyY=0,bodyZ=0,yaw=wear.actor.getBodyYaw();
            if(wear.actor instanceof Player player){
                float progress=nativePose.swing();
                if(progress>0)bodyY=WearableLightTransform.attackBodyY(progress,player.getMainHand()==MainHand.LEFT,nativePose.offHand());
            }
            if(wear.actor instanceof ArmorStand stand){var body=stand.getBodyPose();bodyX=(float)body.getX();bodyY=(float)body.getY();bodyZ=(float)body.getZ();yaw=at.getYaw();}
            boolean flipped=WearableLightTransform.upsideDownName(wear.actor.getName())&&(!(wear.actor instanceof Player)||nativePose.cape());
            float upside=flipped?(float)wear.actor.getHeight():0;
            float size=nativePose.scale();
            if(!Float.isFinite(size)||size<=0)throw new IllegalArgumentException("Invalid worn-light entity scale");
            var input=new WearableLightTransform.Input(yaw,size,bodyX,bodyY,bodyZ,crouch,rootPitch,extraYaw,roll,bed,bed>=0?nativePose.eyeHeight():0,swim,upside);
            var light = wear.actor.getEyeLocation().getBlock();
            boolean burning = wear.actor.getFireTicks() > 0 || wear.actor.isVisualFire();
            int brightness = (burning ? 15 : light.getLightFromBlocks()) << 4 | light.getLightFromSky() << 20;
            boolean hidden = wear.actor instanceof Player player && (player.getGameMode() == GameMode.SPECTATOR
                    || plugin.effects() != null && plugin.effects().grassHidesModel(player));
            var item = wear.item;
            if (!created && hidden == wear.lastHidden && brightness == wear.lastLight && item == wear.lastItem
                    && at.getX() == wear.lastX && at.getY() == wear.lastY && at.getZ() == wear.lastZ
                    && input.equals(wear.lastPose)) return;
            if (hidden) {
                wear.slots.publish(List.of());
            } else {
                var matrix = WearableLightTransform.matrix(input);
                if (!matrix.isFinite()) throw new IllegalArgumentException("Non-finite worn-light pose");
                var offset = matrix.getTranslation(new Vector3f()).add((float)(at.getX() - wear.anchor.x() - .5),
                        (float)(at.getY() - wear.anchor.y() - .5), (float)(at.getZ() - wear.anchor.z() - .5));
                var appearance = new ItemDisplaySlots.Appearance(item, matrix.getScale(new Vector3f()),
                        matrix.getUnnormalizedRotation(new Quaternionf()).normalize(), (byte) 5, brightness);
                wear.slots.publish(List.of(new ItemDisplaySlots.Draw(appearance, offset)));
            }
            wear.lastHidden = hidden;
            wear.lastLight = brightness;
            wear.lastPose = input;
            wear.lastItem = item;
            wear.lastX = at.getX();
            wear.lastY = at.getY();
            wear.lastZ = at.getZ();
            if(created)for(var user:wear.viewers.values())if(wear.slots!=null&&active(wear))wear.slots.showIfAbsent(user);
        }catch(RuntimeException|LinkageError error){retire(wear);if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.WARNING,"Worn light rendering stopped; equipped item retained",error);}
    }
    private void retire(Wear wear){wearing.remove(wear.id,wear);if(wear.task!=null)wear.task.cancel();if(wear.slots!=null)wear.slots.deactivate();wear.viewers.clear();}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void inventory(org.bukkit.event.inventory.InventoryClickEvent event){if(equipmentChanges==null && event.getWhoClicked() instanceof Player player)net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin,task->watch(player),null);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void interact(PlayerInteractEvent event){if(equipmentChanges==null)net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(event.getPlayer()).run(plugin,task->watch(event.getPlayer()),null);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void manipulate(PlayerArmorStandManipulateEvent event){net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(event.getRightClicked()).run(plugin,task->watch(event.getRightClicked()),null);}
    @EventHandler public void added(EntityAddToWorldEvent event){if(event.getEntity() instanceof LivingEntity actor && humanoid(actor))net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(actor).run(plugin,task->watch(actor),null);}
    @EventHandler public void removed(EntityRemoveFromWorldEvent event){if(!(event.getEntity() instanceof LivingEntity actor) || !humanoid(actor))return;Wear wear=wearing.get(event.getEntity().getUniqueId());if(wear!=null&&wear.actor==event.getEntity())retire(wear);var id=actor.getUniqueId();var task=equipmentWatches.get(id);if(task!=null&&task.actor==actor&&equipmentWatches.remove(id,task))task.cancel();}
    @EventHandler public void changedWorld(PlayerChangedWorldEvent event){Wear wear=wearing.get(event.getPlayer().getUniqueId());if(wear!=null&&wear.actor==event.getPlayer())retire(wear);watch(event.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void tracked(PlayerTrackEntityEvent event){Wear wear=wearing.get(event.getEntity().getUniqueId());if(wear==null||wear.actor!=event.getEntity())return;var viewer=event.getPlayer();net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(wear.actor).run(plugin,task->{if(!active(wear)||Bukkit.getPlayer(viewer.getUniqueId())!=viewer||!wear.actor.getTrackedBy().contains(viewer))return;var user=BukkitAdaptor.adapt(viewer);if(user!=null){wear.viewers.put(viewer.getUniqueId(),user);ensureTick(wear);var slots=wear.slots;if(slots!=null)slots.showIfAbsent(user);}},null);}
    @EventHandler public void untracked(PlayerUntrackEntityEvent event){Wear wear=wearing.get(event.getEntity().getUniqueId());if(wear==null||wear.actor!=event.getEntity())return;UUID id=event.getPlayer().getUniqueId();var user=wear.viewers.get(id);var slots=wear.slots;if(user!=null&&user.platformPlayer()==event.getPlayer()&&wear.viewers.remove(id,user)&&slots!=null)slots.hide(user);}
    @EventHandler public void quit(PlayerQuitEvent event){UUID id=event.getPlayer().getUniqueId();Wear own=wearing.get(id);if(own!=null&&own.actor==event.getPlayer())retire(own);for(Wear wear:wearing.values()){var user=wear.viewers.get(id);if(user!=null&&user.platformPlayer()==event.getPlayer()&&wear.viewers.remove(id,user)&&wear.slots!=null)wear.slots.hide(user);}}
    @EventHandler public void reload(net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent event){for(Wear wear:wearing.values())net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(wear.actor).run(plugin,task->watch(wear.actor),null);}
    @Override public void close(){List<Wear> old;synchronized(wearing){closed=true;old=List.copyOf(wearing.values());wearing.clear();}EquipmentChangeCompat.unregister(equipmentChanges);equipmentWatches.values().forEach(EquipmentWatch::cancel);equipmentWatches.clear();for(Wear wear:old)retire(wear);}
}
