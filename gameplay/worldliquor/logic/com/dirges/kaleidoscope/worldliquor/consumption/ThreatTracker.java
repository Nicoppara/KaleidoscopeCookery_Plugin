package com.dirges.kaleidoscope.worldliquor.consumption;

import com.dirges.kaleidoscope.runtime.scheduler.SafeScheduler;
import com.dirges.kaleidoscope.runtime.effect.TrackedLivingEffect;
import com.dirges.kaleidoscope.tavern.drinking.GoldTeams;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import io.netty.channel.*;
import io.papermc.paper.event.player.*;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.network.ConnectionState;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSetEntityDataPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.syncher.SynchedEntityDataProxy;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** On-demand enemy/loot-cart tracking; Netty handlers and Folia tasks attach only for active effect holders. */
final class ThreatTracker implements Listener,AutoCloseable {
    static final String EFFECT="kaleidoscope_world_liquor:hostile_detection",HANDLER="kaleidoscope_tavern_hostile";
    private static final String SELF_CHANNEL = "hostile_detection/self_v1";
    private static final int SEED_CHUNK_RADIUS = 3;
    private static final int TRACKED_CHECK_INTERVAL = 10;
    private static final double MOVE_EPSILON = 0.05;
    private static final Seen[] EMPTY_SEEN = new Seen[0];
    record Point(UUID world,double x,double y,double z) {
        boolean sees(Point target) { if(target==null || !world.equals(target.world)) return false;double dx=x-target.x,dy=y-target.y,dz=z-target.z;return dx*dx+dy*dy+dz*dz<=1024; }
    }
    record Box(UUID world,double minX,double minY,double minZ,double maxX,double maxY,double maxZ) {
        boolean sees(Box other) {return other!=null && world.equals(other.world) && minX-24<other.maxX && maxX+24>other.minX && minY-24<other.maxY && maxY+24>other.minY && minZ-24<other.maxZ && maxZ+24>other.minZ;}
    }
    private record Sample(Point point,byte flags,boolean alive,Box box,boolean loot) { }
    private final class Viewer {
        final org.bukkit.entity.Player player;
        final UUID id;
        final Map<Integer,Seen> seen=new ConcurrentHashMap<>();
        final GoldTeams teams = new GoldTeams();
        final GlowUpdates<Seen> updates = new GlowUpdates<>();
        final Runnable drain = this::flushUpdates;

        void enqueue(Seen slot) {
            if (disposed || resuming || context == null || !playing(this)) return;
            if (updates.offer(slot) && !execute(this, drain)) updates.cancel();
        }

        private void flushUpdates() {
            ChannelHandlerContext channelContext = context;
            if (channelContext == null || disposed || resuming || !playing(this)) {
                updates.cancel();
                return;
            }
            if (updates.drain(slot -> slot.send(channelContext))) channelContext.flush();
        }
        final AtomicBoolean hooking=new AtomicBoolean();
        final AtomicBoolean seeded=new AtomicBoolean();
        final ChannelOutboundHandlerAdapter handler;
        volatile Point point;
        volatile Box treasure;
        volatile Channel channel;
        volatile Player user;
        volatile ChannelHandlerContext context;
        volatile boolean disposed;
        volatile boolean failed;
        volatile boolean resuming;
        volatile boolean hasUnseededCart;
        Viewer(org.bukkit.entity.Player player) {
            this.player=player;id=player.getUniqueId();
            handler=new ChannelOutboundHandlerAdapter() {
                @Override public void handlerAdded(ChannelHandlerContext ctx) { context=ctx;if(point!=null || treasure!=null) for(Seen value:seen.values()) value.target.kick(); }
                @Override public void handlerRemoved(ChannelHandlerContext ctx) { context=null;hooking.set(false);restore(Viewer.this,ctx,seen.values()); }
                @Override public void write(ChannelHandlerContext ctx,Object message,ChannelPromise promise) throws Exception {
                    Object result=message;
                    try {
                        if(!playing(Viewer.this)) resuming=true;
                        else if(resuming && (GoldTeams.packet(message) || ClientboundSetEntityDataPacketProxy.CLASS.isInstance(message))) {
                            teams.resume(ctx::write);for(Seen value:seen.values()) {value.layer=false;value.gold=false;value.teamSeeded=false;}hasUnseededCart=true;resuming=false;
                        }
                        if(!failed) result=decorate(Viewer.this,message,ctx);
                    }
                    catch(RuntimeException|LinkageError error) { failed=true;point=null;treasure=null;if(reported.compareAndSet(false,true)) plugin.getLogger().log(java.util.logging.Level.WARNING,"Personal glow failed; original entity packets are preserved",error); }
                    super.write(ctx,result,promise);
                }
            };
        }
    }
    private final class Target {
        final Entity entity;
        final UUID id;
        final int networkId;
        final boolean enemy,cart;
        final Map<UUID,Seen> viewers=new ConcurrentHashMap<>();
        final AtomicBoolean kicking=new AtomicBoolean();
        volatile Seen[] viewerSnapshot=EMPTY_SEEN;
        volatile Sample sample;
        volatile ScheduledTask task;
        volatile boolean disposed;
        int trackCheck;
        Target(Entity entity) { this.entity=entity;id=entity.getUniqueId();networkId=entity.getEntityId();enemy=entity instanceof Mob;cart=!enemy; }
        Seen getOrAddViewer(Viewer viewer) {
            synchronized(this.viewers) {
                Seen existing=this.viewers.get(viewer.id);
                if(existing!=null && existing.viewer==viewer) return existing;
                Seen created=new Seen(viewer,this);
                this.viewers.put(viewer.id,created);
                this.viewerSnapshot=this.viewers.values().toArray(EMPTY_SEEN);
                return created;
            }
        }
        void removeViewer(UUID viewerId,Seen expected) {
            synchronized(this.viewers) {
                if(this.viewers.remove(viewerId,expected)) {
                    this.viewerSnapshot=this.viewers.isEmpty()?EMPTY_SEEN:this.viewers.values().toArray(EMPTY_SEEN);
                }
            }
        }
        Seen[] drainViewers() {
            synchronized(this.viewers) {
                Seen[] previous=this.viewerSnapshot;
                this.viewers.clear();
                this.viewerSnapshot=EMPTY_SEEN;
                return previous;
            }
        }
        void kick() {
            if(closed || disposed || !kicking.compareAndSet(false,true)) return;
            if (!SafeScheduler.runEntity(plugin, entity, () -> {
                kicking.set(false); if(disposed || closed) return;
                update(this);
                if(!disposed && active(this) && task==null) {
                    ScheduledTask next = SafeScheduler.runEntityAtFixedRate(plugin, entity, tick -> update(this), () -> retire(this), 2, 2);
                    task = next;
                    if (next == null) retire(this);
                    else if (disposed) next.cancel();
                }
            }, () -> retire(this))) { kicking.set(false); retire(this); }
        }
    }
    private enum Highlight { NONE, HOSTILE, LOOT }

    private final class Seen {
        final Viewer viewer;
        final Target target;
        volatile boolean layer, gold, teamSeeded;
        private boolean baseKnown;
        private byte base;

        Seen(Viewer viewer, Target target) {
            this.viewer = viewer;
            this.target = target;
        }

        boolean subscribed() {
            if (viewer.disposed || viewer.context == null) return false;
            return target.cart ? viewer.treasure != null : viewer.point != null;
        }

        Highlight desired() {
            Sample current = target.sample;
            if (closed || target.disposed || current == null || !current.alive || !subscribed()) return Highlight.NONE;
            if (target.cart) {
                Box area = viewer.treasure;
                return current.loot && area != null && area.sees(current.box) ? Highlight.LOOT : Highlight.NONE;
            }
            Point eyes = viewer.point;
            return eyes != null && eyes.sees(current.point) ? Highlight.HOSTILE : Highlight.NONE;
        }

        void reconcile() {
            Highlight effect = desired();
            if (layer != (effect != Highlight.NONE) || gold != (effect == Highlight.LOOT)) viewer.enqueue(this);
        }

        // The last flags actually sent to this viewer take precedence over the world sample.
        byte baseline() {
            if (baseKnown) return base;
            Sample snapshot = target.sample;
            return snapshot == null ? 0 : snapshot.flags;
        }

        boolean send(ChannelHandlerContext ctx) {
            if (viewer.seen.get(target.networkId) != this) return false;
            Highlight effect = desired();
            boolean colored = effect == Highlight.LOOT;
            boolean write = colored != gold;
            if (write) syncGold(this, colored, ctx);
            boolean glow = effect != Highlight.NONE;
            if (glow == layer) return write;
            ctx.write(EntityFlagPackets.packet(target.networkId, WorldLiquorRules.glow(baseline(), glow)));
            layer = glow;
            return true;
        }

        Object intercept(Object packet, ChannelHandlerContext ctx) {
            var data = ClientboundSetEntityDataPacketProxy.INSTANCE.getPackedItems(packet);
            var access = SynchedEntityDataProxy.DataValueProxy.INSTANCE;
            for (int index = 0; index < data.size(); index++) {
                Object property = data.get(index);
                if (access.getId(property) != EntityFlagPackets.FLAGS_ID) continue;
                if (!(access.getValue(property) instanceof Byte original)) break;
                Highlight next = desired();
                syncGold(this, next == Highlight.LOOT, ctx);
                base = original;
                baseKnown = true;
                layer = next != Highlight.NONE;
                byte flags = WorldLiquorRules.glow(original, layer);
                if (flags != original) return EntityFlagPackets.replace(packet, data, index, flags);
                break;
            }
            return packet;
        }
    }

    private final AddonPlugin plugin;
    private final WorldLiquorEffectManager effects;
    private final Map<UUID,Viewer> viewers=new ConcurrentHashMap<>();
    private final Map<UUID,Target> targets=new ConcurrentHashMap<>();
    private final AtomicBoolean reported=new AtomicBoolean();
    private volatile boolean closed;
    ThreatTracker(AddonPlugin plugin,WorldLiquorEffectManager effects) { this.plugin=plugin;this.effects=effects;net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin, this); }
    void start() {
        // On-demand activation: attach Netty handlers and track entities only when a player activates the effect.
    }
    private Viewer viewer(org.bukkit.entity.Player player) {
        UUID id=player.getUniqueId();
        for(;;) {
            Viewer old=viewers.get(id);if(old!=null && old.player==player && !old.disposed) {if(closed) dispose(old);return old;}
            Viewer next=new Viewer(player);
            if(old==null?viewers.putIfAbsent(id,next)==null:viewers.replace(id,old,next)) { if(old!=null && !old.disposed) dispose(old);if(closed) dispose(next);return next; }
        }
    }
    private boolean attach(Viewer viewer) {
        if(closed || viewer.disposed || viewer.failed) return false;
        if(viewer.channel!=null && viewer.hooking.get()) return true;
        Player user=BukkitAdaptor.adapt(viewer.player); if(user==null || user.isFakePlayer() || user.nettyChannel()==null) return false;
        viewer.user=user;viewer.channel=user.nettyChannel();
        if(viewer.hooking.compareAndSet(false,true) && !execute(viewer,()->{
            if(closed || viewer.disposed) {viewer.hooking.set(false);return;}
            ChannelPipeline pipeline=viewer.channel.pipeline();
            if(pipeline.get(HANDLER)==viewer.handler) return;
            if(pipeline.get(HANDLER)!=null || pipeline.context("encoder")==null) {
                viewer.hooking.set(false);if(reported.compareAndSet(false,true)) plugin.getLogger().warning("Hostile detection could not locate the play encoder; personal glow is inactive for this connection");return;
            }
            pipeline.addAfter("encoder",HANDLER,viewer.handler);
        })) viewer.hooking.set(false);
        return true;
    }
    private static boolean eligible(Entity entity) {return entity instanceof Mob && EntityFlagPackets.enemy(entity) || entity instanceof org.bukkit.entity.Minecart && TreasureAccess.cart(entity);}
    private void track(Viewer viewer,Entity entity) {
        if(closed || viewer.disposed || viewers.get(viewer.id)!=viewer) return;
        Target target=targets.computeIfAbsent(entity.getUniqueId(),id->new Target(entity));
        if(target.disposed) {
            targets.remove(target.id,target);
            target=targets.computeIfAbsent(entity.getUniqueId(),id->new Target(entity));
            if(target.disposed) return;
        }
        Target activeTarget=target;
        Seen seen=activeTarget.getOrAddViewer(viewer);
        Seen previous=viewer.seen.put(activeTarget.networkId,seen);
        if(previous!=null && previous!=seen) previous.target.removeViewer(viewer.id,previous);
        if(activeTarget.cart && !seen.teamSeeded) viewer.hasUnseededCart=true;
        if(closed || viewer.disposed || viewers.get(viewer.id)!=viewer || activeTarget.disposed) {untrack(seen);return;}
        activeTarget.kick();
    }
    private void seedNearby(Viewer viewer) {
        if(closed || viewer.disposed || !plugin.isEnabled()) return;
        World world=viewer.player.getWorld();
        int centerX=((int)Math.floor(viewer.player.getX()))>>4,centerZ=((int)Math.floor(viewer.player.getZ()))>>4;
        for(int cx=centerX-SEED_CHUNK_RADIUS;cx<=centerX+SEED_CHUNK_RADIUS;cx++) {
            for(int cz=centerZ-SEED_CHUNK_RADIUS;cz<=centerZ+SEED_CHUNK_RADIUS;cz++) {
                if(!world.isChunkLoaded(cx,cz)) continue;
                int x=cx,z=cz;
                Runnable scan=()->{
                    if(closed || viewer.disposed || viewers.get(viewer.id)!=viewer || !world.isChunkLoaded(x,z)) return;
                    var chunk = world.getChunkAt(x, z, false);
                    if (!chunk.isEntitiesLoaded()) return;
                    for(Entity entity:chunk.getEntities()) {
                        if(Bukkit.isOwnedByCurrentRegion(entity) && eligible(entity) && entity.getTrackedBy().contains(viewer.player)) {
                            track(viewer,entity);
                        }
                    }
                };
                if(Bukkit.isOwnedByCurrentRegion(world,x,z)) scan.run();
                else {
                    try { net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(plugin,world,x,z,scan); }
                    catch(org.bukkit.plugin.IllegalPluginAccessException ignored) { }
                }
            }
        }
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void track(PlayerTrackEntityEvent event) {
        if(closed || viewers.isEmpty()) return;
        Viewer viewer=viewers.get(event.getPlayer().getUniqueId());
        if(viewer==null || viewer.disposed || viewer.player!=event.getPlayer()) return;
        Entity mob = event.getEntity();
        if (!Bukkit.isOwnedByCurrentRegion(mob)) {
            SafeScheduler.runEntity(plugin, mob, () -> {
                if (!closed && !viewer.disposed && mob.isValid() && eligible(mob)
                        && mob.getTrackedBy().contains(viewer.player)) track(viewer, mob);
            });
            return;
        }
        if (!eligible(mob)) return;
        Seen previous=viewer.seen.get(mob.getEntityId());if(previous!=null) untrack(previous);
        track(viewer,mob);
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void untrack(PlayerUntrackEntityEvent event) {
        if(viewers.isEmpty()) return;
        Viewer viewer=viewers.get(event.getPlayer().getUniqueId());if(viewer==null || viewer.player!=event.getPlayer()) return;
        Seen seen=viewer.seen.get(event.getEntity().getEntityId());if(seen!=null && seen.target.id.equals(event.getEntity().getUniqueId())) untrack(seen);
    }
    @EventHandler(priority=EventPriority.MONITOR) public void removed(EntityRemoveFromWorldEvent event) {
        if(targets.isEmpty()) return;
        Target target=targets.get(event.getEntity().getUniqueId());if(target!=null && target.entity==event.getEntity()) retire(target);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void teleport(PlayerTeleportEvent event) {
        if(!viewers.isEmpty()) deactivate(event.getPlayer());
    }
    private void update(Target target) {
        if(closed || target.disposed) {retire(target);return;}
        if(!Bukkit.isOwnedByCurrentRegion(target.entity)) return;
        if(!target.entity.isValid()) {retire(target);return;}
        UUID worldId=target.entity.getWorld().getUID();
        double x=target.entity.getX(),y=target.entity.getY(),z=target.entity.getZ();
        byte flags=EntityFlagPackets.flags(target.entity);
        boolean alive=!target.entity.isDead();
        boolean loot=target.cart && TreasureAccess.unopened(target.entity);
        Sample prev=target.sample;
        if(prev==null || prev.flags!=flags || prev.alive!=alive || prev.loot!=loot || !worldId.equals(prev.point.world)
                || Math.abs(x-prev.point.x)>MOVE_EPSILON || Math.abs(y-prev.point.y)>MOVE_EPSILON || Math.abs(z-prev.point.z)>MOVE_EPSILON) {
            target.sample=new Sample(new Point(worldId,x,y,z),flags,alive,target.cart?box(target.entity,worldId):null,loot);
        }
        Set<org.bukkit.entity.Player> visible = null;
        if (++target.trackCheck >= TRACKED_CHECK_INTERVAL) {
            target.trackCheck = 0;
            visible = target.entity.getTrackedBy();
        }
        boolean subscribed = false;
        for (Seen link : target.viewerSnapshot) {
            if (link.viewer.disposed || visible != null && !visible.contains(link.viewer.player)) {
                untrack(link);
            } else {
                subscribed |= link.subscribed();
                link.reconcile();
            }
        }
        if (subscribed) return;
        ScheduledTask running = target.task;
        target.task = null;
        if (running != null) running.cancel();
        if (target.viewerSnapshot.length == 0) retire(target);
    }

    private static boolean active(Target target) {
        for (Seen link : target.viewerSnapshot) if (link.subscribed()) return true;
        return false;
    }

    void changed(LivingEntity entity) {
        updateViewer(entity, true);
    }

    void tick(LivingEntity entity) {
        updateViewer(entity, false);
    }

    private void updateViewer(LivingEntity entity, boolean changed) {
        if (closed || !(entity instanceof org.bukkit.entity.Player player)) return;
        UUID id = player.getUniqueId();
        boolean enemies = effects.has(id, EFFECT);
        boolean treasure = effects.has(id, TreasureSense.EFFECT);
        if (!enemies && !treasure) {
            if (changed) deactivate(player);
            return;
        }
        Viewer current = viewers.get(id);
        if (!changed && current != null && !current.disposed && current.player == player
                && (current.point != null || current.treasure != null)) {
            position(current, player, enemies, treasure);
            attach(current);
            return;
        }
        Player user=BukkitAdaptor.adapt(player);
        if(user==null || user.isFakePlayer() || user.nettyChannel()==null) return;
        Viewer viewer=viewer(player);
        if(!attach(viewer)) return;
        position(viewer, player, enemies, treasure);
        if(viewer.seeded.compareAndSet(false,true)) seedNearby(viewer);
        for(Seen seen:viewer.seen.values()) seen.target.kick();
    }
    private static Point point(org.bukkit.entity.Player player,UUID worldId,Point previous) {
        double x=player.getX(),y=player.getY(),z=player.getZ();
        if(previous!=null && worldId.equals(previous.world)
                && Math.abs(x-previous.x)<=MOVE_EPSILON && Math.abs(y-previous.y)<=MOVE_EPSILON && Math.abs(z-previous.z)<=MOVE_EPSILON) {
            return previous;
        }
        return new Point(worldId,x,y,z);
    }
    private static Box box(Entity entity,UUID worldId) {var bounds=entity.getBoundingBox();return new Box(worldId,bounds.getMinX(),bounds.getMinY(),bounds.getMinZ(),bounds.getMaxX(),bounds.getMaxY(),bounds.getMaxZ());}
    private static Box playerBox(org.bukkit.entity.Player player,UUID worldId,Box previous) {
        var bounds=player.getBoundingBox();
        double minX=bounds.getMinX(),minY=bounds.getMinY(),minZ=bounds.getMinZ(),maxX=bounds.getMaxX(),maxY=bounds.getMaxY(),maxZ=bounds.getMaxZ();
        if(previous!=null && worldId.equals(previous.world)
                && Math.abs(minX-previous.minX)<=MOVE_EPSILON && Math.abs(minY-previous.minY)<=MOVE_EPSILON && Math.abs(minZ-previous.minZ)<=MOVE_EPSILON
                && Math.abs(maxX-previous.maxX)<=MOVE_EPSILON && Math.abs(maxY-previous.maxY)<=MOVE_EPSILON && Math.abs(maxZ-previous.maxZ)<=MOVE_EPSILON) {
            return previous;
        }
        return new Box(worldId,minX,minY,minZ,maxX,maxY,maxZ);
    }
    private void position(Viewer viewer, org.bukkit.entity.Player player, boolean enemies, boolean treasure) {
        UUID world = player.getWorld().getUID();
        viewer.point = enemies ? point(player, world, viewer.point) : null;
        viewer.treasure = treasure ? playerBox(player, world, viewer.treasure) : null;
        if (!treasure || !viewer.hasUnseededCart) return;
        viewer.hasUnseededCart = false;
        var scoreboard = player.getScoreboard();
        Map<String, String> originals = new HashMap<>();
        for (Seen link : viewer.seen.values()) {
            if (!link.target.cart || link.teamSeeded) continue;
            String key = link.target.id.toString();
            var team = scoreboard.getEntryTeam(key);
            originals.put(key, team == null ? null : team.getName());
            link.teamSeeded = true;
        }
        if (!originals.isEmpty() && !execute(viewer, () -> originals.forEach(viewer.teams::seed))) {
            for (Seen link : viewer.seen.values()) link.teamSeeded = false;
            viewer.hasUnseededCart = true;
        }
    }

    private void deactivate(org.bukkit.entity.Player player) {
        Viewer viewer = viewers.get(player.getUniqueId());
        if (viewer != null && viewer.player == player) dispose(viewer);
    }

    void departed(LivingEntity entity) {
        if (entity instanceof org.bukkit.entity.Player player) deactivate(player);
    }

    private void untrack(Seen seen) {
        seen.viewer.seen.remove(seen.target.networkId,seen);seen.target.removeViewer(seen.viewer.id,seen);
        if(seen.target.cart && !seen.viewer.disposed) execute(seen.viewer,()->{if(seen.viewer.context!=null && playing(seen.viewer)) {syncGold(seen,false,seen.viewer.context);seen.viewer.context.flush();}});
        // Recheck on the entity owner when a tick task is running; otherwise drop empty targets without kicking.
        if(seen.target.viewerSnapshot.length==0) {
            if(seen.target.task!=null) seen.target.kick();
            else targets.remove(seen.target.id,seen.target);
        }
    }
    private void retire(Target target) {
        target.disposed=true;targets.remove(target.id,target);
        ScheduledTask previous = target.task;
        target.task = null;
        if (previous != null) previous.cancel();
        Seen[] list=target.drainViewers();
        for(int i=0;i<list.length;i++) { Seen seen=list[i]; seen.viewer.seen.remove(target.networkId,seen); }
    }
    private Object decorate(Viewer viewer, Object packet, ChannelHandlerContext ctx) {
        Object filtered = viewer.teams.filter(packet);
        if (viewer.disposed || !ClientboundSetEntityDataPacketProxy.CLASS.isInstance(filtered)) return filtered;
        int id = ClientboundSetEntityDataPacketProxy.INSTANCE.getId(filtered);
        Seen link = viewer.seen.get(id);
        return link == null ? filtered : link.intercept(filtered, ctx);
    }

    private static boolean execute(Viewer viewer,Runnable task) {
        Channel channel=viewer.channel;if(channel==null || !channel.isActive()) return false;
        try {channel.eventLoop().execute(task);return true;}catch(RejectedExecutionException stopped) {return false;}
    }
    private void dispose(Viewer viewer) {
        viewer.disposed=true;viewer.updates.cancel();viewer.point=null;viewer.treasure=null;viewers.remove(viewer.id,viewer);
        var saved=new ArrayList<>(viewer.seen.values());for(Seen seen:saved) untrack(seen);
        execute(viewer,()->{
            ChannelHandlerContext ctx=viewer.context;
            restore(viewer,ctx,saved);
            if(ctx!=null && viewer.channel.pipeline().get(HANDLER)==viewer.handler) viewer.channel.pipeline().remove(viewer.handler);
        });
    }
    private static boolean playing(Viewer viewer) {return viewer.user!=null && viewer.user.encoderState()==ConnectionState.PLAY;}
    private static void syncGold(Seen seen,boolean value,ChannelHandlerContext ctx) {if(seen.target.cart && value!=seen.gold) {seen.viewer.teams.apply(seen.target.id.toString(),value,ctx::write);seen.gold=value;}}
    private static void restore(Viewer viewer,ChannelHandlerContext ctx,Collection<Seen> seen) {
        if(ctx==null) return;
        boolean wrote=false;
        if(playing(viewer)) wrote=viewer.teams.clear(ctx::write);
        for(Seen value:seen) {value.gold=false;if(value.layer) {if(playing(viewer)) {ctx.write(EntityFlagPackets.packet(value.target.networkId,value.baseline()));wrote=true;}value.layer=false;}}
        if(wrote) ctx.flush();
    }
    @Override public void close() {
        closed=true;org.bukkit.event.HandlerList.unregisterAll(this);
        for(Viewer viewer:viewers.values()) dispose(viewer);for(Target target:targets.values()) retire(target);
    }
}
