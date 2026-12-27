package com.dirges.kaleidoscope.worldliquor.brewing;

import com.dirges.kaleidoscope.tavern.cellar.BarrelBehavior;
import com.dirges.kaleidoscope.worldliquor.bootstrap.KaleidoscopeWorldLiquorPlugin;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.Component;
import com.dirges.kaleidoscope.runtime.block.RegionBlockAccess;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import java.util.*;

/** Source operator commands use the same controller transition as the book, without consuming it or its cooldown. */
public final class BrewCommand implements BasicCommand {
    private final KaleidoscopeWorldLiquorPlugin plugin;
    public BrewCommand(KaleidoscopeWorldLiquorPlugin plugin){this.plugin=plugin;}
    @Override public String permission(){return "kaleidoscope_world_liquor.admin";}
    @Override public void execute(CommandSourceStack source,String[] args){run(source.getSender(),args);}
    @Override public Collection<String> suggest(CommandSourceStack source,String[] args){return suggestions(source.getSender(),args);}
    public Collection<String> suggestions(CommandSender sender,String[] args){
        if(!sender.hasPermission(permission())||args.length!=1)return List.of();
        return List.of("add","max").stream().filter(value->value.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }
    public void run(CommandSender sender,String[] args){
        if(!sender.hasPermission(permission())){sender.sendMessage("没有管理员权限");return;}
        if(args.length!=1||!args[0].equalsIgnoreCase("add")&&!args[0].equalsIgnoreCase("max")){sender.sendMessage("/kwl brew <add|max>（或 /ktbrew <add|max>）");return;}
        if(!(sender instanceof Player player)){sender.sendMessage("该命令需要玩家看向五格内的酒桶执行");return;}
        if(!plugin.isEnabled())return;
        boolean maximum=args[0].equalsIgnoreCase("max");
        net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin,task->{
            if(!plugin.isEnabled()||!player.hasPermission(permission())||!Bukkit.isOwnedByCurrentRegion(player)||CraftEngine.instance().isReloading()||CraftEngine.instance().isEnabling())return;
            try{apply(player,maximum);}catch(RuntimeException error){plugin.getLogger().log(java.util.logging.Level.WARNING,"Barrel operator command failed",error);message(player,"command.error");}
        },null);
    }
    private void apply(Player player,boolean maximum){
        var eye=player.getEyeLocation();var direction=eye.getDirection();var end=eye.clone().add(direction.clone().multiply(5));var world=player.getWorld();
        int minX=(int)Math.floor(Math.min(eye.getX(),end.getX())-1)>>4,maxX=(int)Math.floor(Math.max(eye.getX(),end.getX())+1)>>4;
        int minZ=(int)Math.floor(Math.min(eye.getZ(),end.getZ())-1)>>4,maxZ=(int)Math.floor(Math.max(eye.getZ(),end.getZ())+1)>>4;
        for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++)if(!RegionBlockAccess.ownedChunk(world,x,z)){message(player,"command.not_barrel");return;}
        var hit=world.rayTraceBlocks(eye,direction,5,FluidCollisionMode.NEVER,false);
        if(hit==null||hit.getHitBlock()==null){message(player,maximum?"command.no_target":"command.not_barrel");return;}
        var block=hit.getHitBlock();var state=CraftEngineBlocks.getCustomBlockState(block);
        if(state==null || state.behavior().getFirst(BarrelBehavior.class)==null){message(player,"command.not_barrel");return;}
        var clicked = new BlockPos(block.getX(), block.getY(), block.getZ());
        var origin = BarrelBehavior.origin(clicked, state);
        if(!BarrelBehavior.owned(world,origin)){message(player,"command.barrel_invalid");return;}
        var location=new Location(world,origin.x(),origin.y(),origin.z());
        if(!BukkitCraftEngine.instance().antiGriefProvider().test(player,Flag.INTERACT,location)){message(player,"command.error");return;}
        if (!Bukkit.isOwnedByCurrentRegion(player) || player.getWorld() != world) return;
        var controller = RegionBlockAccess.interactive(location, com.dirges.kaleidoscope.tavern.cellar.BarrelController.class);
        if(controller==null){message(player,"command.barrel_invalid");return;}
        switch(controller.accelerate(maximum)){
            case NOT_BREWING->message(player,"brew_accelerator.not_brewing");
            case MAXIMUM->message(player,"brew_accelerator.max_level");
            case APPLIED->{if(maximum)message(player,"command.max_success");else player.sendMessage(Component.translatable("message.kaleidoscope_world_liquor.command.add_success",Component.text(controller.quality())));}
        }
    }
    private static void message(Player player,String key){player.sendMessage(Component.translatable("message.kaleidoscope_world_liquor."+key));}
}
