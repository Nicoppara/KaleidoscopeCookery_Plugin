package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.runtime.util.OwnedEntityCleanup;
import com.dirges.kaleidoscope.runtime.util.ProtectionAccess;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.kaleidoscope.lib.api.protection.ProtectionService;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import net.kaleidoscope.lib.api.runtime.ServerPlatform;
import net.momirealms.craftengine.bukkit.api.*;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.entity.furniture.*;
import net.momirealms.craftengine.core.entity.furniture.behavior.*;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import org.bukkit.*;
import org.bukkit.entity.Entity;
import org.bukkit.event.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Transient CE collider: a hidden half-block cube, with interactions forwarded to the real tap. */
public final class TapCollision {
    private static final Key ID=Key.of("kaleidoscope_tavern:tap_collision");
    private static final Set<TapCollision> LIVE=ConcurrentHashMap.newKeySet();
    private final TapController owner;
    private final KaleidoscopeTavernPlugin plugin;
    private BukkitFurniture furniture;
    private io.papermc.paper.threadedregions.scheduler.ScheduledTask pending;
    private boolean loaded;
    public TapCollision(TapController owner,KaleidoscopeTavernPlugin plugin){this.owner=owner;this.plugin=plugin;}
    private Location at(){var block=owner.blockEntity();var pos=block.pos;return new Location((World)block.world.world.platformWorld(),pos.x()+.5,pos.y(),pos.z()+.5,180,0);}
    private String variant(){var block=owner.blockEntity();return block.blockState.get(block.blockState.<net.momirealms.craftengine.core.util.Direction>getProperty("facing")).name().toLowerCase(Locale.ROOT);}
    public void load(){
        loaded=true;LIVE.add(this);
        if(pending!=null)return;
        var location=at();
        pending=ModuleTasks.region().runDelayed(plugin,location,task->{pending=null;if(loaded&&owner.validRoot())refresh();},1);
    }
    public void refresh(){
        if(!loaded||!owner.validRoot())return;
        if(furniture!=null&&furniture.isValid()){
            if(!furniture.currentVariant().name().equals(variant()))furniture.setVariant(variant(),true);
            return;
        }
        var definition=CraftEngineFurniture.byId(ID);
        if(definition==null)throw new IllegalStateException("Missing tap collision furniture configuration");
        var placed=CraftEngineFurniture.place(at(),definition,FurniturePersistentData.ofVariant(variant()),false);
        if(placed==null)throw new IllegalStateException("Cannot create tap collision");
        try {
            ((Entity)placed.metaDataEntity.platformEntity()).setPersistent(false);
            placed.controller.get(Proxy.class,0).owner=owner;
            furniture=placed;
        }catch(RuntimeException|Error error){placed.destroy();throw error;}
    }
    public void unload(){
        loaded=false;LIVE.remove(this);
        if(pending!=null){pending.cancel();pending=null;}
        var previous=furniture;furniture=null;
        if(previous==null)return;
        previous.controller.get(Proxy.class,0).owner=null;
        if (ServerPlatform.folia() && Bukkit.isStopping()) return;
        var entity=(Entity)previous.metaDataEntity.platformEntity();
        if(Bukkit.isOwnedByCurrentRegion(entity)){if(previous.isValid())previous.destroy();}
        else OwnedEntityCleanup.discard(entity,plugin.getLogger());
    }
    public static void closeAll(){for(var value:List.copyOf(LIVE))value.unload();}
    public static final class Proxy extends FurnitureController {
        private TapController owner;
        Proxy(Furniture furniture){super(furniture);}
        @Override public InteractionResult useOnFurniture(FurnitureHitBox box,InteractEntityContext context){
            if(owner==null||context.getPlayer()==null||context.getHand()!=InteractionHand.MAIN_HAND||!owner.validRoot())return InteractionResult.FAIL;
            var player=(org.bukkit.entity.Player)context.getPlayer().platformPlayer();
            var block=owner.blockEntity();var at=new Location((World)block.world.world.platformWorld(),block.pos.x(),block.pos.y(),block.pos.z());
            if(!Bukkit.isOwnedByCurrentRegion(player)||player.getWorld()!=at.getWorld()||player.getGameMode()==GameMode.SPECTATOR
                    ||!ProtectionAccess.instance().test(player,ProtectionService.Action.INTERACT,at))return InteractionResult.FAIL;
            owner.interact(player);return InteractionResult.SUCCESS_AND_CANCEL;
        }
    }
    public static void install(KaleidoscopeTavernPlugin plugin){
        FurnitureBehaviors.register(ID,(definition,section)->new FurnitureBehaviorTemplate(definition){
            @Override public FurnitureController createController(Furniture furniture){return new Proxy(furniture);}
        });
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,new Listener(){
            @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
            public void breaking(net.momirealms.craftengine.bukkit.api.event.FurnitureBreakEvent event){
                var proxy=event.furniture().controller.get(Proxy.class,0);if(proxy==null)return;
                event.setCancelled(true);event.setDropItems(false);
                var root=proxy.owner;var player=event.player();
                if(root==null||!root.validRoot()||!Bukkit.isOwnedByCurrentRegion(player))return;
                var block=root.blockEntity();var at=new Location((World)block.world.world.platformWorld(),block.pos.x(),block.pos.y(),block.pos.z());
                if(player.getWorld()==at.getWorld()&&ProtectionAccess.instance().test(player,ProtectionService.Action.BREAK,at))player.breakBlock(at.getBlock());
            }
        });
    }
}
