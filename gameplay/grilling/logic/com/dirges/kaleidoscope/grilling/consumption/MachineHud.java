package com.dirges.kaleidoscope.grilling.consumption;

import com.dirges.kaleidoscope.grilling.grill.GrillController;
import com.dirges.kaleidoscope.grilling.pantry.OilPotController;
import com.dirges.kaleidoscope.grilling.pantry.OilPressController;
import com.dirges.kaleidoscope.grilling.pantry.VatController;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge;
import org.bukkit.*;
import org.bukkit.entity.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Opt-in source HUD. Existing player maintenance owns its tick; no action-bar or scoreboard writes. */
public final class MachineHud implements AutoCloseable {
    private static final Key CAKE=Key.of("kaleidoscope_grilling:machine/oil_cake");
    private static final class View {
        final Player actor;final Object nativeActor;final UUID world;
        final BossBar first=BossBar.bossBar(Component.empty(),0,BossBar.Color.YELLOW,BossBar.Overlay.PROGRESS),second=BossBar.bossBar(Component.empty(),0,BossBar.Color.YELLOW,BossBar.Overlay.PROGRESS);
        MachineHudText.Frame frame;boolean visible;
        View(Player actor, Object nativeActor){this.actor=actor;this.nativeActor=nativeActor;world=actor.getWorld().getUID();}
    }
    private final KaleidoscopeGrillingPlugin plugin;
    private final Map<UUID,View> views=new ConcurrentHashMap<>();
    private final GameplayNativeBridge gameplay = NativeGameplay.bridge();
    private final AtomicBoolean reported=new AtomicBoolean();
    private record Cake(long generation,Component value){ }
    private volatile Cake cake=new Cake(Long.MIN_VALUE,Component.text("▪",NamedTextColor.WHITE));
    private volatile boolean closed;
    public MachineHud(KaleidoscopeGrillingPlugin plugin) {
        this.plugin = plugin;
    }
    public void enabled(Player player,boolean enabled){
        if(!Bukkit.isOwnedByCurrentRegion(player))throw new IllegalStateException("Machine HUD must change on the player region");
        if(!plugin.isEnabled()||Bukkit.getPlayer(player.getUniqueId())!=player)return;
        if(!enabled){forget(player);return;}View old;
        synchronized(views){if(closed)return;old=views.get(player.getUniqueId());if(old!=null&&old.actor==player)return;views.put(player.getUniqueId(),new View(player, gameplay.entity(player)));}
        if(old!=null)hide(old);tick(player);
    }
    public void restart(Player player){
        if(!Bukkit.isOwnedByCurrentRegion(player))return;
        if(Bukkit.getPlayer(player.getUniqueId())!=player)return;View old=views.get(player.getUniqueId());if(old==null)return;
        synchronized(views){if(closed||views.get(player.getUniqueId())!=old)return;views.put(player.getUniqueId(),new View(player, gameplay.entity(player)));}hide(old);
    }
    public void forget(Player player){View old=views.get(player.getUniqueId());if(old!=null&&old.actor==player&&views.remove(player.getUniqueId(),old))hide(old);}
    public void tick(Player player){
        View view=views.get(player.getUniqueId());if(closed||!plugin.isEnabled()||view==null||!Bukkit.isOwnedByCurrentRegion(player))return;
        if(Bukkit.getPlayer(player.getUniqueId())!=player){forget(player);return;}
        if(view.actor!=player||gameplay.entity(player)!=view.nativeActor||!player.getWorld().getUID().equals(view.world)){restart(player);return;}
        try{
            var next=target(player);if(next==null){if(view.visible){player.hideBossBar(view.first);player.hideBossBar(view.second);view.visible=false;}view.frame=null;return;}
            if(!next.equals(view.frame)){view.first.name(next.first()).progress(next.progress()).color(next.color());view.second.name(next.second()).color(next.color());view.frame=next;}
            if(closed||views.get(player.getUniqueId())!=view)return;if(!view.visible){player.showBossBar(view.first);player.showBossBar(view.second);view.visible=true;}
            if(closed||views.get(player.getUniqueId())!=view)hide(view);
        }catch(RuntimeException|LinkageError error){forget(player);if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.WARNING,"Machine HUD stopped for this viewer; gameplay is unchanged",error);}
    }
    private MachineHudText.Frame target(Player player) {
        var targeting = gameplay.targeting(player);
        double blocks = targeting.blockRange(), entities = targeting.entityRange(), range = Math.max(blocks, entities);
        if(!Double.isFinite(range)||range<=0||range>64||blocks<=0)return null;var eye=player.getEyeLocation();var direction=eye.getDirection();double endX=eye.getX()+direction.getX()*range,endZ=eye.getZ()+direction.getZ()*range;var world=player.getWorld();
        int minX=(int)Math.floor(Math.min(eye.getX(),endX)-1)>>4,maxX=(int)Math.floor(Math.max(eye.getX(),endX)+1)>>4,minZ=(int)Math.floor(Math.min(eye.getZ(),endZ)-1)>>4,maxZ=(int)Math.floor(Math.max(eye.getZ(),endZ)+1)>>4;
        if(!com.dirges.kaleidoscope.runtime.util.ItemData.owned(world,minX,minZ,maxX,maxZ))return null;for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++)if(!world.isChunkLoaded(x,z))return null;
        var hit=world.rayTraceBlocks(eye,direction,blocks,FluidCollisionMode.NEVER,false);if(hit==null||hit.getHitBlock()==null)return null;
        var block=hit.getHitBlock();if(!Bukkit.isOwnedByCurrentRegion(block.getLocation()))return null;var storage=BukkitAdaptor.adapt(world).storageWorld();var be=storage==null?null:storage.getBlockEntityAtIfLoaded(new BlockPos(block.getX(),block.getY(),block.getZ()));if(be==null||!be.isValid())return null;
        var actor = entities > 0 ? world.rayTraceEntities(eye, direction, entities, .1, targeting.pickable()) : null;
        if(actor!=null){var origin=eye.toVector();if(actor.getHitPosition().distanceSquared(origin)<hit.getHitPosition().distanceSquared(origin))return null;}
        var press=be.controller.get(OilPressController.class,0);if(press!=null){var data=press.hudData();if(data==null)return null;var container=press.hudContainer();return MachineHudText.press(data,container.result(),container.amount(),cake());}
        var grill=be.controller.get(GrillController.class,0);if(grill!=null){var data=grill.hudData();return data==null?null:MachineHudText.grill(data);}
        var vat=be.controller.get(VatController.class,0);if(vat!=null&&vat.owned())return MachineHudText.vat(vat.fluid(),vat.amount());
        if(net.kaleidoscope.lib.api.runtime.ModulePlugin.find("KaleidoscopeCookeryPlugin")!=null){var cooking=be.controller.get(com.dirges.kaleidoscope.grilling.cookery.CookeryCompanionController.class,0);var state=cooking==null?null:cooking.hudData();if(state!=null)return MachineHudText.cooking(state);}
        var pot=be.controller.get(OilPotController.class,0);var data=pot==null?null:pot.hudData();return data==null?null:MachineHudText.pot(data);
    }
    private Component cake(){
        long generation=plugin.contentGeneration();Cake cached=cake;if(cached.generation!=generation){var bitmap=CraftEngine.instance().fontManager().bitmapImageById(CAKE);cached=new Cake(generation,bitmap.<Component>map(image->Component.text(new String(Character.toChars(image.codepointAt(0,0)))).font(net.kyori.adventure.key.Key.key(image.font().asString())).color(NamedTextColor.WHITE)).orElse(Component.text("▪",NamedTextColor.WHITE)));cake=cached;}return cached.value;
    }
    private void hide(View view){
        Runnable task=()->{try{view.actor.hideBossBar(view.first);view.actor.hideBossBar(view.second);view.visible=false;}catch(RuntimeException|LinkageError error){if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.WARNING,"Cannot hide a retired machine HUD",error);}};
        if(Bukkit.isOwnedByCurrentRegion(view.actor))task.run();else{var owner=net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");if(owner!=null&&owner.isEnabled())try{net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(view.actor).run(owner,unused->task.run(),null);}catch(org.bukkit.plugin.IllegalPluginAccessException ignored){ }}
    }
    @Override public void close(){List<View> old;synchronized(views){closed=true;old=List.copyOf(views.values());views.clear();}for(View view:old)hide(view);}
}
