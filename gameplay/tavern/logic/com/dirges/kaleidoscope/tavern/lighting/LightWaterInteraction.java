package com.dirges.kaleidoscope.tavern.lighting;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.world.BlockPos;

import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidsProxy;
import org.bukkit.*;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;

/** Native bucket rules at the hitbox's real block, with a per-call Bukkit event result for Folia. */
public final class LightWaterInteraction {
    private LightWaterInteraction() { }
    private static final Native API = new Native();
    private static final class Native {
        final String canPlace="canPlace",place="place",take="take",replaceable="replaceable",liquid="liquid",air="air",fluid="fluid",source="source",destroy="destroy",mayInteract="mayInteract",mayUse="mayUse",border="border",withinBorder="withinBorder",filledResult="filledResult",placedCriterion="placedCriterion",filledCriterion="filledCriterion";
        final Object waterBlock=BlockStateUtils.blockDataToBlockState(Material.WATER.createBlockData());
        final Object waterState=call(fluid,waterBlock);
    }
    private static Object call(String operation,Object target,Object... args) {
        Object[] values=new Object[args.length+(target==null?0:1)];if(target!=null)values[0]=target;System.arraycopy(args,0,values,target==null?0:1,args.length);
        return com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().waterOperation(operation,values);
    }
    private static boolean container(Object block){return (boolean)call("container",block);}
    private static boolean pickup(Object block){return (boolean)call("pickup",block);}
    private static Object pos(Location location) { return LocationUtils.toBlockPos(new BlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ())); }
    public static boolean permitted(Player player, Location location) {
        if (!Bukkit.isOwnedByCurrentRegion(player) || !owned(location)) return false;
        Object level = BukkitAdaptor.adapt(location.getWorld()).minecraftWorld(), position = pos(location);
        return Boolean.TRUE.equals(call(API.mayInteract, level, BukkitAdaptor.adapt(player).minecraftEntity(), position))
                && Boolean.TRUE.equals(call(API.withinBorder, call(API.border, level), position));
    }
    private static boolean owned(Location location) { return location.getBlockY() >= location.getWorld().getMinHeight() && location.getBlockY() < location.getWorld().getMaxHeight()
            && location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4) && Bukkit.isOwnedByCurrentRegion(location); }
    private static boolean inside(Object block, Object state, Object level, Object position, Object player, boolean sneaking) {
        boolean replace = Boolean.TRUE.equals(call(API.replaceable, state, FluidsProxy.WATER));
        boolean accepts = container(block) && Boolean.TRUE.equals(call(API.canPlace, block, player, level, position, state, FluidsProxy.WATER));
        return Boolean.TRUE.equals(call(API.air, state)) || !sneaking && (replace || accepts);
    }
    public static InteractionResult interact(Player player, EquipmentSlot hand, Location anchor, BlockFace face, BooleanSupplier valid) {
        ItemStack held = player.getInventory().getItem(hand);
        boolean filling = held.getType() == Material.BUCKET;
        if (!filling && held.getType() != Material.WATER_BUCKET || player.hasCooldown(held.getType())) return InteractionResult.FAIL;
        Location adjacent = anchor.clone().add(face.getModX(), face.getModY(), face.getModZ());
        if (!permitted(player, anchor) || !owned(adjacent)) return InteractionResult.FAIL;
        Object level = BukkitAdaptor.adapt(anchor.getWorld()).minecraftWorld(), actor = BukkitAdaptor.adapt(player).minecraftEntity();
        Object root = pos(anchor), direction = DirectionUtils.toNMSDirection(net.momirealms.craftengine.core.util.Direction.valueOf(face.name()));
        if (!Boolean.TRUE.equals(call(API.mayInteract, level, actor, root)) || !Boolean.TRUE.equals(call(API.mayUse, actor, pos(adjacent), direction, ItemStackUtils.wrap(held).minecraftItem()))) return InteractionResult.FAIL;
        Location target = anchor; Object position = root, state = BlockGetterProxy.INSTANCE.getBlockState(level, root), block = BlockStateUtils.getBlockOwner(state);
        if (filling) {
            if (!pickup(block) || !Boolean.TRUE.equals(call(API.source, call(API.fluid, state)))) return InteractionResult.FAIL;
        } else if (!inside(block, state, level, position, actor, player.isSneaking())) {
            target = adjacent; position = pos(target); state = BlockGetterProxy.INSTANCE.getBlockState(level, position); block = BlockStateUtils.getBlockOwner(state);
            if (!inside(block, state, level, position, actor, false)) return InteractionResult.FAIL;
        }
        if (!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player, filling ? net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT : net.kaleidoscope.lib.api.protection.ProtectionService.Action.PLACE, target)) return InteractionResult.FAIL;
        if (!Boolean.TRUE.equals(call(API.withinBorder, call(API.border, level), position))) return InteractionResult.FAIL;
        ItemStack before = held.clone();
        PlayerBucketEvent event = filling ? new PlayerBucketFillEvent(player, target.getBlock(), anchor.getBlock(), face, Material.BUCKET, new ItemStack(Material.WATER_BUCKET), hand)
                : new PlayerBucketEmptyEvent(player, target.getBlock(), anchor.getBlock(), face, Material.WATER_BUCKET, new ItemStack(Material.BUCKET), hand);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled() || !valid.getAsBoolean() || !Bukkit.isOwnedByCurrentRegion(player) || !owned(target)
                || BlockGetterProxy.INSTANCE.getBlockState(level, position) != state || !before.equals(player.getInventory().getItem(hand))) return InteractionResult.FAIL;
        held = player.getInventory().getItem(hand);
        ItemStack output = event.getItemStack() == null ? ItemStack.empty() : event.getItemStack().clone();
        Object outputNative = ItemStackUtils.wrap(output).minecraftItem(), nativeHeld = ItemStackUtils.wrap(held).minecraftItem(), taken = null;
        boolean evaporates = !filling && Boolean.TRUE.equals(call("evaporates",level,position));
        if (filling) {
            taken = call(API.take, block, actor, level, position, state);
            if (ItemStackUtils.asCraftMirror(taken).isEmpty()) return InteractionResult.FAIL;
        } else if (!evaporates) {
            if (container(block)) call(API.place, block, level, position, state, API.waterState);
            else {
                if (Boolean.TRUE.equals(call(API.replaceable, state, FluidsProxy.WATER)) && !Boolean.TRUE.equals(call(API.liquid, state))) call(API.destroy, level, position, true);
                if (!LevelWriterProxy.INSTANCE.setBlock(level, position, API.waterBlock, UpdateFlags.UPDATE_ALL_IMMEDIATE)
                        && !Boolean.TRUE.equals(call(API.source, call(API.fluid, state)))) return InteractionResult.FAIL;
            }
        }
        if (evaporates) {
            var random = ThreadLocalRandom.current();
            target.getWorld().playSound(target, Sound.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, .5f, 2.6f + (random.nextFloat() - random.nextFloat()) * .8f);
            for (int i = 0; i < 8; i++) player.spawnParticle(Particle.LARGE_SMOKE, target.clone().add(random.nextDouble(), random.nextDouble(), random.nextDouble()), 1, 0, 0, 0, 0);
        } else {
            target.getWorld().playSound(filling ? player.getLocation() : target.clone().add(.5, .5, .5), filling ? Sound.ITEM_BUCKET_FILL : Sound.ITEM_BUCKET_EMPTY,
                    filling ? SoundCategory.PLAYERS : SoundCategory.BLOCKS, 1, 1);
            target.getWorld().sendGameEvent(player, filling ? GameEvent.FLUID_PICKUP : GameEvent.FLUID_PLACE, target.clone().add(.5, .5, .5).toVector());
        }
        if (!filling) call(API.placedCriterion,actor,root,nativeHeld);
        player.incrementStatistic(Statistic.USE_ITEM, before.getType());
        // Avoid BucketItem's static result cache: each region keeps its own event's container result.
        boolean keepDefaultCreativeBucket = !filling && player.getGameMode() == GameMode.CREATIVE && output.equals(new ItemStack(Material.BUCKET));
        Object returned = keepDefaultCreativeBucket ? nativeHeld : call(API.filledResult, null, nativeHeld, actor, outputNative);
        if (filling) call(API.filledCriterion,actor,taken);
        player.getInventory().setItem(hand, ItemStackUtils.asCraftMirror(returned));
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
}
