package com.dirges.kaleidoscope.tavern.vineyard;

import com.dirges.kaleidoscope.runtime.util.Items;
import io.papermc.paper.event.block.PlayerShearBlockEvent;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.UseOnContext;

import net.momirealms.craftengine.proxy.bukkit.craftbukkit.block.CraftBlockProxy;
import com.dirges.kaleidoscope.runtime.compat.CropGrowthEvents;
import net.momirealms.craftengine.proxy.minecraft.core.HolderProxy;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.util.RandomSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockStateProxy;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import java.lang.reflect.Method;
import java.util.*;

final class GrapeAccess {
    private static final Method INT = method(RandomSourceProxy.CLASS, "nextInt", int.class);
    private static final Method FLOAT = method(RandomSourceProxy.CLASS, "nextFloat");
    private static final Method DOUBLE = method(RandomSourceProxy.CLASS, "nextDouble");
    private static final Method TEMPERATURE = method(type("net.minecraft.world.level.biome.Biome"), "getBaseTemperature");
    private static final Method SPREAD = method(type("org.bukkit.craftbukkit.event.CraftEventFactory"), "handleBlockSpreadEvent",
            type("net.minecraft.world.level.LevelAccessor"), BlockPosProxy.CLASS, BlockPosProxy.CLASS, BlockStateProxy.CLASS, int.class);
    private GrapeAccess() { }
    static int randomInt(Object random, int bound) { return (int) invoke(INT, random, bound); }
    static float randomFloat(Object random) { return (float) invoke(FLOAT, random); }
    static double randomDouble(Object random) { return (double) invoke(DOUBLE, random); }
    static float temperature(Object level, Object pos) { return (float) invoke(TEMPERATURE, HolderProxy.INSTANCE.value(LevelReaderProxy.INSTANCE.getBiome(level, pos))); }
    static Object offset(Object pos, int x, int y, int z) {
        var p = LocationUtils.fromBlockPos(pos); return LocationUtils.toBlockPos(p.x() + x, p.y() + y, p.z() + z);
    }
    static boolean readable(Object level, Object pos) {
        if (LevelHeightAccessorProxy.INSTANCE.isOutsideBuildHeight(level, pos)) return false;
        if (!LevelProxy.CLASS.isInstance(level)) return true;
        var p = LocationUtils.fromBlockPos(pos); World world = LevelProxy.INSTANCE.getWorld(level);
        return world.isChunkLoaded(p.x() >> 4, p.z() >> 4) && Bukkit.isOwnedByCurrentRegion(new Location(world, p.x(), p.y(), p.z()));
    }
    static boolean outside(Object level, Object pos) { return LevelHeightAccessorProxy.INSTANCE.isOutsideBuildHeight(level, pos); }
    static Object raw(Object level, Object pos) { return BlockGetterProxy.INSTANCE.getBlockState(level, pos); }
    static ImmutableBlockState state(Object level, Object pos) { return BlockStateUtils.getOptionalCustomBlockState(raw(level, pos)).orElse(null); }
    static com.dirges.kaleidoscope.tavern.vineyard.GrapeData data(Object level,Object pos){
        if(!LevelProxy.CLASS.isInstance(level)||!readable(level,pos))return null;
        var world=LevelProxy.INSTANCE.getWorld(level);var point=LocationUtils.fromBlockPos(pos);
        var entity=net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(point,true);
        return entity==null?null:entity.controller.get(com.dirges.kaleidoscope.tavern.vineyard.GrapeData.class,0);
    }
    static boolean changeData(Object level,Object pos,com.dirges.kaleidoscope.tavern.vineyard.GrapeData data,Runnable change){
        var world=LevelProxy.INSTANCE.getWorld(level);var p=LocationUtils.fromBlockPos(pos);var block=world.getBlockAt(p.x(),p.y(),p.z());
        var before=state(level,pos);var event=new org.bukkit.event.block.BlockGrowEvent(block,block.getState());
        if(!event.callEvent()||!readable(level,pos)||state(level,pos)!=before||data(level,pos)!=data)return false;
        if(!event.getNewState().getBlockData().equals(block.getBlockData()))return false;
        change.run();return true;
    }
    static ImmutableBlockState defaultState(Key id) {
        var definition = CraftEngineBlocks.byId(id);
        if (definition == null) throw new IllegalStateException("Missing grape block " + id);
        return definition.defaultState();
    }
    static boolean set(Object level, Object pos, ImmutableBlockState next) { return LevelWriterProxy.INSTANCE.setBlock(level, pos, next.customBlockState().minecraftState(), UpdateFlags.UPDATE_ALL); }
    static boolean grow(Object level, Object pos, ImmutableBlockState next) {
        return CropGrowthEvents.grow(level, pos, next, UpdateFlags.UPDATE_ALL);
    }
    static boolean spread(Object level, Object source, Object target, ImmutableBlockState next) {
        return (boolean) invoke(SPREAD, null, level, source, target, next.customBlockState().minecraftState(), UpdateFlags.UPDATE_ALL);
    }
    static Player player(UseOnContext context) {
        if (context.getPlayer() == null) return null;
        Player player = (Player) context.getPlayer().platformPlayer();
        var p = context.getClickedPos(); var world = (World) context.getLevel().platformWorld();
        var location = new Location(world, p.x(), p.y(), p.z());
        if (player.getGameMode() == GameMode.SPECTATOR || !Bukkit.isOwnedByCurrentRegion(player) || !Bukkit.isOwnedByCurrentRegion(location)
                || !com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player, net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT, location)) return null;
        return player;
    }
    static EquipmentSlot slot(UseOnContext context) { return context.getHand() == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND; }
    static boolean shears(UseOnContext context) { return context.getItem().vanillaId().equals(Key.of("minecraft:shears")); }
    static boolean shear(UseOnContext context, ImmutableBlockState before, ImmutableBlockState next, List<ItemStack> drops, String sound) {
        Player player = player(context); if (player == null) return false;
        EquipmentSlot hand = slot(context); ItemStack tool = player.getInventory().getItem(hand), original = tool.clone();
        if (tool.getType() != Material.SHEARS) return false;
        Object level = context.getLevel().minecraftWorld(), pos = LocationUtils.toBlockPos(context.getClickedPos());
        var block = CraftBlockProxy.INSTANCE.at(level, pos);
        var event = new PlayerShearBlockEvent(player, block, tool, hand, new ArrayList<>(drops));
        if (!event.callEvent() || !Bukkit.isOwnedByCurrentRegion(player) || player.getWorld() != block.getWorld()
                || state(level, pos) != before || !original.equals(player.getInventory().getItem(hand))) return false;
        // Pruning compact vines changes their entity data, not their shared native state.
        boolean changed = next == before || (next == null ? LevelWriterProxy.INSTANCE.setBlock(level, pos, BlockStateUtils.blockDataToBlockState(Material.AIR.createBlockData()), UpdateFlags.UPDATE_ALL) : set(level, pos, next));
        if (!changed) return false;
        if (Boolean.TRUE.equals(block.getWorld().getGameRuleValue(GameRule.DO_TILE_DROPS)))
            for (ItemStack drop : event.getDrops()) if (drop != null && !drop.isEmpty()) block.getWorld().dropItemNaturally(block.getLocation().add(.5,.5,.5), drop);
        if (player.getGameMode() != GameMode.CREATIVE) player.damageItemStack(hand, 1);
        player.playSound(player.getLocation(), sound, 1, 1);
        return true;
    }
    static ItemStack item(String id, int count) {
        ItemStack stack = Items.create(id, count);
        if (stack == null) throw new IllegalStateException("Missing grape item " + id);
        return stack;
    }
    private static Class<?> type(String name) {
        try { return Class.forName(name); } catch (ClassNotFoundException e) { throw new IllegalStateException(e); }
    }
    private static Method method(Class<?> type, String name, Class<?>... parameters) {
        try { return type.getMethod(name, parameters); } catch (ReflectiveOperationException e) { throw new IllegalStateException("Missing grape API " + name, e); }
    }
    private static Object invoke(Method method, Object target, Object... args) {
        try { return method.invoke(target, args); } catch (ReflectiveOperationException e) { throw new IllegalStateException("Grape API failed: " + method.getName(), e); }
    }
}
