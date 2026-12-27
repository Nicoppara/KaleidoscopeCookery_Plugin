package net.kaleidoscope.lib.gameplayadapter;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.*;
import net.minecraft.world.item.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;

final class WaterOperations {
    static Object call(String operation,Object[] a){return switch(operation){
        case "container" -> a[0] instanceof LiquidBlockContainer;
        case "pickup" -> a[0] instanceof BucketPickup;
        case "canPlace" -> ((LiquidBlockContainer)a[0]).canPlaceLiquid((Player)a[1],(BlockGetter)a[2],(BlockPos)a[3],(BlockState)a[4],Fluids.WATER);
        case "place" -> ((LiquidBlockContainer)a[0]).placeLiquid((LevelAccessor)a[1],(BlockPos)a[2],(BlockState)a[3],(FluidState)a[4]);
        case "take" -> ((BucketPickup)a[0]).pickupBlock((Player)a[1],(LevelAccessor)a[2],(BlockPos)a[3],(BlockState)a[4]);
        case "replaceable" -> ((BlockState)a[0]).canBeReplaced(Fluids.WATER);
        case "liquid" -> ((BlockState)a[0]).liquid();
        case "air" -> ((BlockState)a[0]).isAir();
        case "fluid" -> ((BlockState)a[0]).getFluidState();
        case "source" -> ((FluidState)a[0]).isSource();
        case "destroy" -> ((Level)a[0]).destroyBlock((BlockPos)a[1],(boolean)a[2]);
        case "evaporates" -> ((Level)a[0]).environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.WATER_EVAPORATES,(BlockPos)a[1]);
        case "mayInteract" -> ((Level)a[0]).mayInteract((Player)a[1],(BlockPos)a[2]);
        case "mayUse" -> ((Player)a[0]).mayUseItemAt((BlockPos)a[1],(net.minecraft.core.Direction)a[2],(ItemStack)a[3]);
        case "border" -> ((Level)a[0]).getWorldBorder();
        case "withinBorder" -> ((net.minecraft.world.level.border.WorldBorder)a[0]).isWithinBounds((BlockPos)a[1]);
        case "filledResult" -> ItemUtils.createFilledResult((ItemStack)a[0],(Player)a[1],(ItemStack)a[2]);
        case "placedCriterion" -> { net.minecraft.advancements.triggers.CriteriaTriggers.PLACED_BLOCK.trigger((ServerPlayer)a[0],(BlockPos)a[1],(ItemStack)a[2]);yield null;}
        case "filledCriterion" -> { net.minecraft.advancements.triggers.CriteriaTriggers.FILLED_BUCKET.trigger((ServerPlayer)a[0],(ItemStack)a[1]);yield null;}
        default -> throw new IllegalArgumentException("Unknown bucket operation: "+operation);
    };}
}
