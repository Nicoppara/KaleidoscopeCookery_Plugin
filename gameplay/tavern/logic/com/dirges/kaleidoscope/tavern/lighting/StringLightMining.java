package com.dirges.kaleidoscope.tavern.lighting;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import io.netty.channel.*;
import io.netty.buffer.ByteBuf;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.lang.invoke.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import net.momirealms.craftengine.bukkit.api.*;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.api.event.FurnitureBreakEvent;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.context.*;
import net.momirealms.craftengine.core.plugin.context.function.Function;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.plugin.network.ConnectionState;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.util.Cancellable;
import net.momirealms.craftengine.core.world.BlockPos;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.player.*;

/** A private client block handoff; actual damage, tools, events and drops remain in CE/native mining. */
public final class StringLightMining implements Listener,AutoCloseable {
    
    private record Resources(Object dry,Object wet){ }
    private record Visuals(Object vanilla,Object custom){Object forClient(boolean enabled){return enabled?custom:vanilla;}}
    private record BreakCall(Player player,Furniture furniture,boolean drops){boolean matches(Player actor,Furniture target){return player==actor&&furniture==target;}}
    private final ThreadLocal<BreakCall> nativeBreak=new ThreadLocal<>();
    private final Map<UUID,FurnitureBreakEvent> approvals=new ConcurrentHashMap<>();
    private final class Viewer {
        final Player player;final BukkitServerPlayer user;final net.kaleidoscope.lib.api.client.ClientViewService.Connection connection;final ChannelOutboundHandlerAdapter handler;
        volatile ChannelHandlerContext context;volatile Use use;volatile boolean disposed;
        Viewer(Player player){this.player=player;user=BukkitAdaptor.adapt(player);
            connection=plugin.context().clientViews().open(player,"light-mining",ignored->finishWire(this,use,context,true));
            handler=new ChannelOutboundHandlerAdapter(){
                @Override public void handlerAdded(ChannelHandlerContext context){Viewer.this.context=context;}
                @Override public void handlerRemoved(ChannelHandlerContext context){finishWire(Viewer.this,use,context,true);Viewer.this.context=null;}
                @Override public void write(ChannelHandlerContext context,Object packet,ChannelPromise promise)throws Exception{
                    Use current=use;boolean append=false;Object output=packet;
                    try{if(current!=null){
                        if(!playing(Viewer.this)||packets.respawn.isInstance(packet)||packets.configuration.isInstance(packet)){finishWire(Viewer.this,current,context,false);}
                        else if(current.clientBlocks!=user.clientCustomBlockEnabled()){finishWire(Viewer.this,current,context,true);}
                        else if(packet instanceof ByteBuf buffer){
                            var signal=packets.raw(buffer,current.point,current.rawId,current.furniture);
                            if(current.ended&&(signal==LightMiningPackets.Raw.REPLACE||signal==LightMiningPackets.Raw.APPEND))finishWire(Viewer.this,current,context,true);
                            else if(!current.ended||signal!=LightMiningPackets.Raw.HIDE)switch(signal){
                                case HIDE->{buffer.release();promise.trySuccess();return;}
                                case REPLACE->{output=packets.update(current.nativePos,current.proxy);buffer.release();}
                                case APPEND->append=true;
                                case RESTORE->finishWire(Viewer.this,current,context,true);
                                case REMOVED->{current.targetAlive=false;finishWire(Viewer.this,current,context,false);}
                                case LEAVE->finishWire(Viewer.this,current,context,false);
                                case PASS->{ }
                            }
                        }
                        else if(packets.sameChunk(packet,current.point)){finishWire(Viewer.this,current,context,!packets.forgotten.isInstance(packet));}
                        else if(packets.removed.isInstance(packet)&&packets.removes(packet,current.furniture.metaDataEntityId)){current.targetAlive=false;finishWire(Viewer.this,current,context,false);}
                        else if(!current.ended&&packets.spawn.isInstance(packet)&&current.furniture.hitboxByEntityId(packets.spawnId(packet))!=null){promise.trySuccess();return;}
                        else if(packets.block.isInstance(packet)&&current.nativePos.equals(packets.position(packet))){Object raw=packets.state(packet);if(raw!=current.proxy)current.baseline=visual(raw);if(!current.ended)output=packets.update(current.nativePos,current.proxy);}
                        else if(packets.section.isInstance(packet)){Object raw=packets.sectionState(packet,current.point);if(raw!=null){if(raw!=current.proxy)current.baseline=visual(raw);append=!current.ended;}}
                    }}catch(RuntimeException|LinkageError error){report(error);finishWire(Viewer.this,current,context,true);output=packet;}
                    super.write(context,output,promise);if(append&&use==current&&!current.ended){context.write(packets.update(current.nativePos,current.proxy));context.write(current.light);}
                }
            };
        }
    }
    private final class Use {
        final Viewer viewer;final BukkitFurniture furniture;final StringLightsController controller;final World world;final Location anchor;final BlockPos point;final Object nativePos,rawState,proxy,light;
        final long generation,activation;final LightMiningSession state;final Object placement;final boolean dropAllowed,clientBlocks;final int rawId;
        volatile Visuals baseline;volatile boolean ended,targetAlive=true,wireStarted,wireFinished;volatile ScheduledTask task;
        Use(Viewer viewer,BukkitFurniture furniture,StringLightsController controller,ImmutableBlockState block,Resources resources,boolean dropAllowed){
            this.dropAllowed=dropAllowed;clientBlocks=viewer.user.clientCustomBlockEnabled();
            this.viewer=viewer;this.furniture=furniture;this.controller=controller;placement=furniture.placement();anchor=controller.anchor();world=anchor.getWorld();point=new BlockPos(anchor.getBlockX(),anchor.getBlockY(),anchor.getBlockZ());nativePos=LocationUtils.toBlockPos(point);rawState=block.customBlockState().minecraftState();rawId=BlockStateUtils.blockStateToId(rawState);baseline=visual(rawState);proxy=block.<Boolean>get(block.getProperty("waterlogged"))?resources.wet:resources.dry;
            light=packets.lighting(anchor);generation=plugin.contentGeneration();activation=plugin.activation();state=new LightMiningSession(world.getGameTime(),viewer.player.getPing());
        }
    }
    private final KaleidoscopeTavernPlugin plugin;
    private final LightMiningPackets packets=new LightMiningPackets();
    private final MethodHandle target;
    private final Map<UUID,Viewer> viewers=new ConcurrentHashMap<>();
    private final AtomicBoolean reported=new AtomicBoolean();
    private volatile Resources resources;private volatile boolean closed;
    public StringLightMining(KaleidoscopeTavernPlugin plugin){
        this.plugin=plugin;try{var lookup=MethodHandles.lookup();var at=BukkitServerPlayer.class.getDeclaredField("destroyPos");at.setAccessible(true);target=lookup.unreflectGetter(at).asType(MethodType.methodType(Object.class,Object.class));}
        catch(ReflectiveOperationException error){throw new IllegalStateException("CE mining state API changed",error);}LightMiningFunction.register(plugin.getName());net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);
    }
    @EventHandler(priority=EventPriority.MONITOR) public void reload(CraftEngineReloadEvent event){suspend();if(closed)return;
        var dry=CraftEngineBlocks.byId(Key.of("kaleidoscope_tavern:light_mining_proxy_dry"));var wet=CraftEngineBlocks.byId(Key.of("kaleidoscope_tavern:light_mining_proxy_wet"));if(dry==null||wet==null)return;
        for(int i=0;i<10;i++)if(CraftEngineItems.byId(Key.of("show:kaleidoscope_tavern/light_break/"+i))==null)return;
        resources=new Resources(dry.defaultState().customBlockState().minecraftState(),wet.defaultState().customBlockState().minecraftState());
    }
    public boolean ready(){return !closed&&resources!=null&&plugin.lightShapesReady();}
    public boolean function(Player player,Furniture value,boolean afterBreak){
        var active=nativeBreak.get();if(active!=null&&active.matches(player,value))return false;
        FurnitureBreakEvent approved=afterBreak?approvals.remove(player.getUniqueId()):null;
        if(!afterBreak||approved!=null&&approved.player()==player&&approved.furniture()==value)begin(player,value,approved);
        return true;
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void remember(FurnitureBreakEvent event){
        if(event.furniture().controller.get(StringLightsController.class,0)==null)return;
        var active=nativeBreak.get();if(active!=null&&active.matches(event.player(),event.furniture()))return;
        var id=event.player().getUniqueId();approvals.put(id,event);
        try{var task=net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(event.player()).run(plugin,tick->approvals.remove(id,event),()->approvals.remove(id,event));if(task==null)approvals.remove(id,event);}
        catch(org.bukkit.plugin.IllegalPluginAccessException disabled){approvals.remove(id,event);}
    }
    private boolean begin(Player player,Furniture value,FurnitureBreakEvent approved){
        Resources definitions=resources;
        if(definitions==null||!ready()||!Bukkit.isOwnedByCurrentRegion(player)||player.getGameMode()==GameMode.SPECTATOR||CraftEngine.instance().isReloading()||!(value instanceof BukkitFurniture furniture))return false;
        var controller=furniture.controller.get(StringLightsController.class,0);if(controller==null||!controller.owned()||!furniture.isValid())return false;Location anchor=controller.anchor();
        if(player.getWorld()!=anchor.getWorld()||!LightWaterInteraction.permitted(player,anchor)||!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.BREAK,anchor))return false;
        var state=CraftEngineBlocks.getCustomBlockState(anchor.getBlock());if(state==null||!StringLightRules.light(state.owner().value().id().asString()))return false;
        var user=BukkitAdaptor.adapt(player);if(!user.canInteractPoint(new net.momirealms.craftengine.core.world.Vec3d(anchor.getBlockX()+.5,anchor.getBlockY()+.5,anchor.getBlockZ()+.5),1))return false;
        if(player.getGameMode()==GameMode.CREATIVE||user.getDestroyProgress(state.customBlockState().minecraftState(),new BlockPos(anchor.getBlockX(),anchor.getBlockY(),anchor.getBlockZ()))>=1){
            var previous=nativeBreak.get();if(approved!=null)nativeBreak.set(new BreakCall(player,furniture,approved.dropItems()));
            try{return player.breakBlock(anchor.getBlock());}finally{if(previous==null)nativeBreak.remove();else nativeBreak.set(previous);}
        }
        if(user.isFakePlayer()||user.nettyChannel()==null)return false;
        // shortcut: this carrier has a full-cell client outline during mining; an exact outline needs a different client path.
        var viewer=viewer(player);
        if(viewer.disposed||definitions!=resources||!playing(viewer)||!ready())return false;endOwner(viewer.use,true);user.stopMiningBlock();Use use=new Use(viewer,furniture,controller,state,definitions,approved==null||approved.dropItems());viewer.use=use;
        if(!execute(viewer,()->{
            if(closed||viewer.disposed||viewer.use!=use||use.ended||definitions!=resources||use.clientBlocks!=user.clientCustomBlockEnabled()||!playing(viewer)){use.ended=true;return;}
            try{
                viewer.connection.intercept("encoder",net.kaleidoscope.lib.api.client.ClientViewService.Position.AFTER,viewer.handler).whenComplete((ignored,error)->{
                    if(error!=null){report(error);finishWire(viewer,use,viewer.context,true);return;}
                    if(closed||viewer.disposed||viewer.use!=use||use.ended||definitions!=resources||!playing(viewer))return;
                    if(viewer.context==null){use.ended=true;report(new IllegalStateException("Cannot locate CE play encoder"));return;}
                    try{use.wireStarted=true;hitboxes(use,false,viewer.context::write);viewer.context.write(packets.update(use.nativePos,use.proxy));viewer.context.write(use.light);viewer.context.flush();}
                    catch(RuntimeException|LinkageError failure){report(failure);finishWire(viewer,use,viewer.context,true);}
                });
            }catch(RuntimeException|LinkageError error){report(error);finishWire(viewer,use,viewer.context,true);}
        })){endOwner(use,true);return false;}
        use.task=net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).runAtFixedRate(plugin,task->tick(use),()->retired(use),1,1);if(use.task==null){retired(use);return false;}return true;
    }
    private void tick(Use use){
        try{
        if(use.ended){endOwner(use,true);return;}var player=use.viewer.player;boolean valid=!closed&&plugin.isEnabled()&&playing(use.viewer)&&use.clientBlocks==use.viewer.user.clientCustomBlockEnabled()&&player.isOnline()&&Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==use.world&&plugin.contentGeneration()==use.generation&&plugin.activation()==use.activation&&!CraftEngine.instance().isReloading();
        valid=valid&&use.controller.owned()&&use.furniture.isValid()&&use.furniture.placement()==use.placement&&use.controller.anchor().equals(use.anchor)&&use.world.isChunkLoaded(use.point.x()>>4,use.point.z()>>4);
        if(valid){var state=CraftEngineBlocks.getCustomBlockState(use.anchor.getBlock());valid=state!=null&&state.customBlockState().minecraftState()==use.rawState&&use.viewer.user.canInteractPoint(new net.momirealms.craftengine.core.world.Vec3d(use.point.x()+.5,use.point.y()+.5,use.point.z()+.5),1);use.targetAlive=state!=null&&StringLightRules.light(state.owner().value().id().asString());}
        if(!valid){endOwner(use,true);return;}
            Object at=target.invokeExact((Object)use.viewer.user);boolean mining=use.viewer.user.isMiningBlock();if(!use.state.observe(use.world.getGameTime(),valid,mining,use.point.equals(at))){endOwner(use,true);return;}
        }catch(Throwable error){report(error);endOwner(use,true);}
    }
    @EventHandler(priority=EventPriority.MONITOR) public void damage(BlockDamageEvent event){var use=current(event.getPlayer(),event.getBlock().getLocation());if(use!=null){if(event.isCancelled())endOwner(use,true);else use.state.acknowledge();}}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void nativeBreaking(BlockBreakEvent event){
        var anchor=event.getBlock().getLocation();var controller=StringLightsController.at(anchor);if(controller==null)return;
        var player=event.getPlayer();var furniture=(BukkitFurniture)controller.furniture();
        if(closed||!plugin.isEnabled()||!ready()||CraftEngine.instance().isReloading()||!controller.owned()||!furniture.isValid()||!Bukkit.isOwnedByCurrentRegion(player)||player.getWorld()!=anchor.getWorld()){event.setCancelled(true);return;}
        var use=current(player,anchor);if(use!=null&&!use.dropAllowed)event.setDropItems(false);
        var approved=nativeBreak.get();if(approved!=null&&approved.matches(player,furniture)){event.setDropItems(event.isDropItems()&&approved.drops);return;}
        var before=CraftEngineBlocks.getCustomBlockState(event.getBlock());var call=new BreakCall(player,furniture,event.isDropItems());nativeBreak.set(call);
        try{
            var forwarded=new FurnitureBreakEvent(player,furniture);forwarded.setDropItems(event.isDropItems());
            if(forwarded.callEvent()){
                var user=BukkitAdaptor.adapt(player);var hand=user.getItemInHand(InteractionHand.MAIN_HAND);
                Function.execute(PlayerOptionalContext.of(user,ContextHolder.builder().withParameter(DirectContextParameters.PLAYER,user)
                    .withParameter(DirectContextParameters.FURNITURE,furniture).withParameter(DirectContextParameters.HAND,InteractionHand.MAIN_HAND)
                    .withOptionalParameter(DirectContextParameters.ITEM_IN_HAND,ItemUtils.emptyToNull(hand)).withParameter(DirectContextParameters.POSITION,furniture.position())
                    .withParameter(DirectContextParameters.EVENT,Cancellable.of(forwarded::isCancelled,forwarded::setCancelled)).build()),furniture.config.eventFunctions(EventTrigger.FURNITURE_BREAK));
            }
            if(forwarded.isCancelled()||closed||!plugin.isEnabled()||CraftEngine.instance().isReloading()||!controller.owned()||!furniture.isValid()||!controller.anchor().equals(anchor)||!Bukkit.isOwnedByCurrentRegion(player)||player.getWorld()!=anchor.getWorld()||CraftEngineBlocks.getCustomBlockState(event.getBlock())!=before)event.setCancelled(true);
            event.setDropItems(event.isDropItems()&&forwarded.dropItems());
        }catch(RuntimeException|LinkageError error){event.setCancelled(true);throw error;}
        finally{if(approved==null)nativeBreak.remove();else nativeBreak.set(approved);}
    }
    @EventHandler(priority=EventPriority.MONITOR) public void abort(BlockDamageAbortEvent event){var use=current(event.getPlayer(),event.getBlock().getLocation());if(use!=null)endOwner(use,true);}
    @EventHandler(priority=EventPriority.MONITOR) public void breaking(BlockBreakEvent event){var use=current(event.getPlayer(),event.getBlock().getLocation());if(use!=null&&event.isCancelled())endOwner(use,true);}
    @EventHandler(priority=EventPriority.MONITOR) public void interact(PlayerInteractEvent event){if(event.getAction()==org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK){var use=current(event.getPlayer(),event.getClickedBlock().getLocation());if(use!=null)endOwner(use,true);}}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void teleport(PlayerTeleportEvent event){var viewer=viewers.get(event.getPlayer().getUniqueId());if(viewer!=null&&viewer.player==event.getPlayer())endOwner(viewer.use,true);}
    @EventHandler(priority=EventPriority.MONITOR) public void quit(PlayerQuitEvent event){var viewer=viewers.get(event.getPlayer().getUniqueId());if(viewer!=null&&viewer.player==event.getPlayer())dispose(viewer);}
    private Use current(Player player,Location point){var viewer=viewers.get(player.getUniqueId());var use=viewer==null||viewer.player!=player?null:viewer.use;return use!=null&&use.anchor.equals(point)?use:null;}
    private void endOwner(Use use,boolean stop){if(use==null)return;use.ended=true;use.state.close();if(use.task!=null)use.task.cancel();
        try{if(stop)stop(use);}catch(RuntimeException|LinkageError error){report(error);}
        finally{execute(use.viewer,()->finishWire(use.viewer,use,use.viewer.context,true));}
    }
    private void retired(Use use){use.ended=true;execute(use.viewer,()->finishWire(use.viewer,use,use.viewer.context,false));}
    private void finishWire(Viewer viewer,Use use,ChannelHandlerContext context,boolean show){
        if(use==null||use.wireFinished)return;use.wireFinished=true;use.ended=true;Use next=viewer.use;if(next==use)viewer.use=null;
        if(next!=null&&next!=use&&next.nativePos.equals(use.nativePos))return;
        if(use.wireStarted&&context!=null&&playing(viewer))try{context.write(packets.update(use.nativePos,use.baseline.forClient(viewer.user.clientCustomBlockEnabled())));if(show&&use.targetAlive)hitboxes(use,true,context::write);}
        catch(RuntimeException|LinkageError error){report(error);}finally{context.flush();}
    }
    private void hitboxes(Use use,boolean show,Consumer<Object> sink){
        var type=net.momirealms.craftengine.core.entity.player.Player.class;
        var emitter=(net.momirealms.craftengine.core.entity.player.Player)Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},(proxy,method,args)->{
            if(method.getName().equals("sendPacket")){packets.emit(args[0],sink);return null;}
            if(method.getName().equals("sendPackets")){for(Object packet:(List<?>)args[0])packets.emit(packet,sink);return null;}
            throw new UnsupportedOperationException("Lamp hitbox emitted unexpected callback "+method.getName());
        });
        for(var box:use.furniture.hitboxes())if(show)box.show(emitter);else box.hide(emitter);
    }
    private Visuals visual(Object state){int id=BlockStateUtils.blockStateToId(state);var network=CraftEngine.instance().networkManager();return new Visuals(BlockStateUtils.idToBlockState(network.remapBlockState(id,false)),BlockStateUtils.idToBlockState(network.remapBlockState(id,true)));}
    private Viewer viewer(Player player){
        var id=player.getUniqueId();for(;;){var previous=viewers.get(id);if(previous!=null&&previous.player==player&&!previous.disposed)return previous;
            var next=new Viewer(player);if(previous==null?viewers.putIfAbsent(id,next)==null:viewers.replace(id,previous,next)){
                if(previous!=null)dispose(previous);if(closed)dispose(next);return next;
            }
        }
    }
    private void stop(Use use){
        var player=use.viewer.player;
        if(!Bukkit.isOwnedByCurrentRegion(player)){
            var owner=BukkitCraftEngine.instance().javaPlugin();if(owner.isEnabled())try{net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(owner,task->stop(use),null);}catch(org.bukkit.plugin.IllegalPluginAccessException ignored){ }return;
        }
        if((use.viewer.use==null||use.viewer.use==use)&&player.getWorld()==use.world)try{if(use.point.equals((Object)target.invokeExact((Object)use.viewer.user)))use.viewer.user.stopMiningBlock();}catch(Throwable error){report(error);}
    }
    private static boolean playing(Viewer viewer){return viewer.user.encoderState()==ConnectionState.PLAY&&viewer.connection.connected();}
    private static boolean execute(Viewer viewer,Runnable task){return viewer.connection.execute(task);}
    private void dispose(Viewer viewer){dispose(viewer,false);}
    private void dispose(Viewer viewer,boolean restore){viewer.disposed=true;viewers.remove(viewer.player.getUniqueId(),viewer);Use use=viewer.use;if(use!=null){use.ended=true;if(use.task!=null)use.task.cancel();if(restore)stop(use);}
        viewer.connection.close();}
    public void suspend(){resources=null;approvals.clear();for(var viewer:viewers.values())endOwner(viewer.use,true);}
    private void report(Throwable error){if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Lamp mining handoff failed",error);}
    @Override public void close(){closed=true;resources=null;approvals.clear();for(var viewer:new ArrayList<>(viewers.values()))dispose(viewer,true);}
}
