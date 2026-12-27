package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.block.property.type.DoubleBlockHalf;
import net.momirealms.craftengine.core.world.WorldEvents;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.*;
import org.bukkit.*;

/** Source creative cleanup must recognize this exact block, not every CE double-high family. */
final class PairedBlockRemoval {
    private PairedBlockRemoval(){ }
    static Object destroy(BlockDefinition definition,Property<DoubleBlockHalf> half,Object[] args){
        var state=BlockStateUtils.getOptionalCustomBlockState(args[2]).orElse(null);if(state==null||state.get(half)!=DoubleBlockHalf.UPPER)return args[2];
        var player=ServerPlayerProxy.INSTANCE.getBukkitEntity(args[3]);
        if(!Bukkit.isOwnedByCurrentRegion(player)||player.getGameMode()!=GameMode.CREATIVE)return args[2];
        Object below=LocationUtils.below(args[1]);var pos=LocationUtils.fromBlockPos(below);var world=LevelProxy.INSTANCE.getWorld(args[0]);
        if(!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4))return args[2];
        var lower=BlockStateUtils.getOptionalCustomBlockState(BlockGetterProxy.INSTANCE.getBlockState(args[0],below)).orElse(null);
        if(lower==null||lower.owner().value()!=definition||lower.get(half)!=DoubleBlockHalf.LOWER)return args[2];
        boolean wet=FluidStateProxy.INSTANCE.getType(BlockGetterProxy.INSTANCE.getFluidState(args[0],below))==FluidsProxy.WATER;
        LevelWriterProxy.INSTANCE.setBlock(args[0],below,wet?BlocksProxy.WATER$defaultState:BlocksProxy.AIR$defaultState,UpdateFlags.UPDATE_NEIGHBORS|UpdateFlags.UPDATE_CLIENTS|UpdateFlags.UPDATE_SUPPRESS_DROPS);
        LevelUtils.levelEvent(args[0],args[3],WorldEvents.BLOCK_BREAK_EFFECT,below,lower.customBlockState().registryId());
        return args[2];
    }
}
