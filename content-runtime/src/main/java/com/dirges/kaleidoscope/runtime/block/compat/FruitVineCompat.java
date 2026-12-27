package com.dirges.kaleidoscope.runtime.block.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import com.dirges.kaleidoscope.runtime.compat.EntityClassResolver;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.block.UpdateFlags;
import org.bukkit.craftbukkit.event.CraftEventFactory;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Multi-version (1.21.1-26.4.1) native vine feedback and spread backend for {@link com.dirges.kaleidoscope.runtime.block.FruitVineBehavior}.
 */
public final class FruitVineCompat {
    private FruitVineCompat() {}

    // Adapt the two version-dependent signatures once. A trigger is published
    // together with its receiver, even if several regions shear simultaneously.
    private static volatile MethodHandle criterion;
    private static volatile MethodHandle sound;

    private static synchronized MethodHandle bindSound() throws ReflectiveOperationException {
        if (sound != null) return sound;
        var signature = MethodType.methodType(void.class, Entity.class, BlockPos.class,
                SoundEvent.class, SoundSource.class, float.class, float.class);
        var lookup = MethodHandles.publicLookup();
        try {
            sound = lookup.findVirtual(Level.class, "playSound", signature);
        } catch (NoSuchMethodException legacy) {
            var old = signature.changeParameterType(0, net.minecraft.world.entity.player.Player.class);
            sound = lookup.findVirtual(Level.class, "playSound", old)
                    .asType(signature.insertParameterTypes(0, Level.class));
        }
        return sound;
    }

    private static synchronized MethodHandle bindCriterion() throws ReflectiveOperationException {
        if (criterion != null) return criterion;
        Object receiver = EntityClassResolver.criteriaTriggers().getField("ITEM_USED_ON_BLOCK").get(null);
        var stack = net.minecraft.world.item.ItemStack.class;
        var instance = EntityClassResolver.resolveOptional("net.minecraft.world.item.ItemInstance");
        var signature = MethodType.methodType(void.class, ServerPlayer.class, BlockPos.class, stack);
        var lookup = MethodHandles.publicLookup();
        MethodHandle trigger;
        try {
            trigger = lookup.findVirtual(receiver.getClass(), "trigger",
                    instance == null ? signature : signature.changeParameterType(2, instance));
        } catch (NoSuchMethodException older) {
            if (instance == null) throw older;
            trigger = lookup.findVirtual(receiver.getClass(), "trigger", signature);
        }
        criterion = trigger.bindTo(receiver).asType(signature);
        return criterion;
    }

    private static void playSound(Level level, Entity except, BlockPos pos,
                                  SoundEvent event, SoundSource source, float volume, float pitch) {
        try {
            MethodHandle call = sound;
            if (call == null) call = bindSound();
            call.invokeExact(level, except, pos, event, source, volume, pitch);
        } catch (RuntimeException | Error error) {
            throw error;
        } catch (Throwable error) {
            throw new IllegalStateException("Cannot play vine sound", error);
        }
    }

    public static int randomAge(Object level) {
        return ((LevelAccessor) level).getRandom().nextInt(25);
    }

    public static double randomDouble(Object random) {
        return ((RandomSource) random).nextDouble();
    }

    public static float randomFloat(Object level) {
        return ((LevelAccessor) level).getRandom().nextFloat();
    }

    public static void handleSpread(Object level, Object sourcePos, Object targetPos, Object state) {
        CraftEventFactory.handleBlockSpreadEvent(
                (LevelAccessor) level, (BlockPos) sourcePos, (BlockPos) targetPos,
                (BlockState) state, UpdateFlags.UPDATE_ALL);
    }

    public static void harvested(Object rawLevel, Object rawPos, Player actor, Object rawReplacement, List<ItemStack> drops) {
        Level level = (Level) rawLevel;
        BlockPos pos = (BlockPos) rawPos;
        for (ItemStack drop : drops) {
            if (drop != null && !drop.isEmpty()) {
                Block.popResource(level, pos, CraftItemStack.asNMSCopy(drop));
            }
        }
        float pitch = 0.8f + level.getRandom().nextFloat() * 0.4f;
        playSound(level, null, pos, SoundEvents.CAVE_VINES_PICK_BERRIES, SoundSource.BLOCKS, 1.0f, pitch);
        changed(level, pos, actor, (BlockState) rawReplacement);
    }

    public static void beforeShear(Player actor, Object rawPos, ItemStack shears) {
        try {
            MethodHandle call = criterion;
            if (call == null) call = bindCriterion();
            ServerPlayer player = (ServerPlayer) BukkitAdaptor.adapt(actor).minecraftEntity();
            call.invokeExact(player, (BlockPos) rawPos, CraftItemStack.asNMSCopy(shears));
        } catch (RuntimeException | Error error) {
            throw error;
        } catch (Throwable error) {
            throw new IllegalStateException("Cannot trigger ITEM_USED_ON_BLOCK criterion", error);
        }
    }

    public static void sheared(Object rawLevel, Object rawPos, Player actor, Object rawReplacement, Object rawVisualBefore) {
        Level level = (Level) rawLevel;
        BlockPos pos = (BlockPos) rawPos;
        BlockState visualBefore = (BlockState) rawVisualBefore;
        boolean predicts = visualBefore.getBlock() instanceof GrowingPlantHeadBlock head && !head.isMaxAge(visualBefore);
        Entity except = predicts ? (Entity) BukkitAdaptor.adapt(actor).minecraftEntity() : null;
        playSound(level, except, pos, SoundEvents.GROWING_PLANT_CROP, SoundSource.BLOCKS, 1.0f, 1.0f);
        changed(level, pos, actor, (BlockState) rawReplacement);
    }

    private static void changed(Level level, BlockPos pos, Player actor, BlockState replacement) {
        Entity entity = actor == null ? null : (Entity) BukkitAdaptor.adapt(actor).minecraftEntity();
        level.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(entity, replacement));
    }
}
