package com.dirges.kaleidoscope.tavern.signage;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.item.behavior.FurnitureItemBehavior;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.behavior.*;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.core.world.context.*;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;

/** The source board needs two replaceable cells; CE retains furniture placement/protection/consumption. */
public final class SandwichBoardItemBehavior extends ItemBehavior implements FurnitureItem {
    private static final ThreadLocal<Boolean> PLACING=ThreadLocal.withInitial(()->false);
    public static boolean placing(){return PLACING.get();}
    private final KaleidoscopeTavernPlugin plugin;
    private final FurnitureItemBehavior delegate;
    public SandwichBoardItemBehavior(KaleidoscopeTavernPlugin plugin,FurnitureItemBehavior delegate){this.plugin=plugin;this.delegate=delegate;}
    @Override public Key furniture(){return delegate.furniture();}
    public static boolean fits(int y,int maximum){return y<maximum-1;}
    @Override public InteractionResult useOnBlock(UseOnContext context){
        if(!plugin.isEnabled()||context.getPlayer()==null)return InteractionResult.FAIL;
        Player player=(Player)context.getPlayer().platformPlayer();
        if(!Bukkit.isOwnedByCurrentRegion(player)||player.getGameMode()==GameMode.SPECTATOR)return InteractionResult.FAIL;
        var world=context.getLevel();var bukkit=(org.bukkit.World)world.platformWorld();
        var clicked=context.getClickedPos();
        if(!bukkit.isChunkLoaded(clicked.x()>>4,clicked.z()>>4)||!Bukkit.isOwnedByCurrentRegion(bukkit,clicked.x()>>4,clicked.z()>>4))return InteractionResult.FAIL;
        var placement=new BlockPlaceContext(context);var pos=placement.getClickedPos();
        if(!fits(pos.y(),bukkit.getMaxHeight())||pos.y()<bukkit.getMinHeight()||!bukkit.isChunkLoaded(pos.x()>>4,pos.z()>>4)||!Bukkit.isOwnedByCurrentRegion(bukkit,pos.x()>>4,pos.z()>>4)
                ||!placement.canPlace()||!world.getBlock(pos.above()).canBeReplaced(placement))return InteractionResult.FAIL;
        var hit=new BlockHitResult(new Vec3d(pos.x()+.5,pos.y(),pos.z()+.5),Direction.UP,context.getClickedPos(),context.isInside());
        boolean previous=PLACING.get();PLACING.set(true);
        try{return delegate.place(new UseOnContext(world,context.getPlayer(),context.getHand(),context.getItem(),hit));}
        catch(com.dirges.kaleidoscope.tavern.interior.BoardAnchors.PlacementRejected rejected){rejected.abort();return InteractionResult.FAIL;}
        finally{if(previous)PLACING.set(true);else PLACING.remove();}
    }
}
