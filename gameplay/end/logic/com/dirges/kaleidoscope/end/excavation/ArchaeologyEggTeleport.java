package com.dirges.kaleidoscope.end.excavation;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockFromToEvent;
import java.util.concurrent.ThreadLocalRandom;

/** A bounded click-time search; unloaded and other-region cells never trigger reads or loads. */
public final class ArchaeologyEggTeleport {
    private ArchaeologyEggTeleport(){}
    private static boolean known(Location at){return at.getWorld().isChunkLoaded(at.getBlockX()>>4,at.getBlockZ()>>4)&&Bukkit.isOwnedByCurrentRegion(at);}
    private static boolean same(Player actor,Location before,Location at,ImmutableBlockState state){return Bukkit.isOwnedByCurrentRegion(actor)&&known(at)&&actor.isValid()&&!actor.isDead()&&actor.getGameMode()!=GameMode.SPECTATOR&&actor.getGameMode()!=GameMode.ADVENTURE&&actor.getWorld()==at.getWorld()&&actor.getLocation().distanceSquared(before)==0&&CraftEngineBlocks.getCustomBlockState(at.getBlock())==state;}
    public static boolean move(Player actor,Location at){
        if(!Bukkit.isOwnedByCurrentRegion(actor)||!known(at))return false;
        var state=CraftEngineBlocks.getCustomBlockState(at.getBlock());var behavior=BrushableBlockBehavior.from(state);if(behavior==null||!behavior.egg()||!behavior.plugin.isEnabled())return false;
        var before=actor.getLocation();var protection=BukkitCraftEngine.instance().antiGriefProvider();
        if(!same(actor,before,at,state)||!protection.test(actor,Flag.BREAK,at)||!same(actor,before,at,state)||!protection.test(actor,Flag.INTERACT,at)||!same(actor,before,at,state))return false;
        var random=ThreadLocalRandom.current();Location target=at.clone();var border=at.getWorld().getWorldBorder();
        for(int i=0;i<1000;i++){
            target.setX(at.getBlockX()+random.nextInt(16)-random.nextInt(16));target.setY(at.getBlockY()+random.nextInt(8)-random.nextInt(8));target.setZ(at.getBlockZ()+random.nextInt(16)-random.nextInt(16));
            if(target.getBlockY()<at.getWorld().getMinHeight()||target.getBlockY()>=at.getWorld().getMaxHeight()||!known(target)||!border.isInside(target)||!target.getBlock().getType().isAir())continue;
            if(!protection.test(actor,Flag.PLACE,target)||!same(actor,before,at,state))return false;
            var event=new BlockFromToEvent(at.getBlock(),target.getBlock());
            if(!event.callEvent()||!same(actor,before,at,state)||!known(target)||!border.isInside(target)||!target.getBlock().getType().isAir())return false;
            BrushableBlockController source = BrushableBlockController.at(at);
            CompoundTag saved = null;
            if (source != null) {
                saved = new CompoundTag();
                source.saveCustomData(saved);
            }
            if(!CraftEngineBlocks.place(target,state,false))return false;
            if(!same(actor,before,at,state)||!known(target)||CraftEngineBlocks.getCustomBlockState(target.getBlock())!=state){if(known(target)&&CraftEngineBlocks.getCustomBlockState(target.getBlock())==state)CraftEngineBlocks.remove(target.getBlock(),null,false,false,false);return false;}
            if (saved != null) {
                BrushableBlockController destination = BrushableBlockController.at(target);
                if (destination != null) {
                    destination.copyFrom(saved);
                }
            }
            at.getBlock().setType(Material.AIR,false);
            if(CraftEngineBlocks.getCustomBlockState(at.getBlock())==state){CraftEngineBlocks.remove(target.getBlock(),null,false,false,false);return false;}
            at.getWorld().spawnParticle(Particle.PORTAL,at.clone().add(.5,.5,.5),32,.5,.5,.5,0);
            at.getWorld().spawnParticle(Particle.PORTAL,target.clone().add(.5,.5,.5),32,.5,.5,.5,0);
            return true;
        }
        return false;
    }
}
