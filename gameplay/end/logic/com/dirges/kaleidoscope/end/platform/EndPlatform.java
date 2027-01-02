package com.dirges.kaleidoscope.end.platform;

import com.dirges.kaleidoscope.end.consumption.EndEffects;
import com.destroystokyo.paper.entity.ai.Goal;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import org.bukkit.Location;
import org.bukkit.block.BlockState;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Endermite;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;

import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * Strongly typed boundary between Paper-1.21.1-clean End main code and multi-version NMS/ByteBuddy compat adapters.
 */
public interface EndPlatform {
    interface ActiveHook extends AutoCloseable {
        void syncActive();

        @Override
        void close();
    }

    interface ArchaeologyBrushHook extends AutoCloseable {
        Object createAdapter(Object blockPos, Function<Object[], Boolean> brushCallback);

        @Override
        void close();
    }

    record FoodStats(int nutrition, float saturation, boolean alwaysEdible) { }

    static EndPlatform load() {
        return new com.dirges.kaleidoscope.end.platform.EndPlatformImpl();
    }

    boolean isFallDamage(DamageSource source);

    long levelGameTime(Object nativeLevel);

    void disableFallingDrop(Object nativeFallingBlockEntity);

    boolean canFitInsideContainer(ItemStack stack);

    ItemStack finishUsingItem(Player player, ItemStack single);

    FoodStats foodStats(ItemStack stack);

    void dropArchaeologyLoot(Location at, BlockState previous, Player actor, Direction face, Item loot);

    boolean boneMealTransactionAvailable(Object nativeServerLevel);

    Object useItemOn(Object nativeItemStack, Object nativeUseOnContext);

    void setCloudOwner(AreaEffectCloud cloud, Object nativeOwner);

    Goal<Endermite> attachEndermiteTemptGoal(Endermite mob, BooleanSupplier enabled);

    void removeEndermiteTemptGoal(Endermite mob, Goal<Endermite> goal);

    boolean isChangedDimensionRemoval(Entity entity);

    ArchaeologyBrushHook installArchaeologyHook(ModulePlugin plugin);

    AutoCloseable installConchHook();

    AutoCloseable installDragonBreathBucketHook(BiFunction<Object, Object, Boolean> collectCallback);


    ActiveHook installDreamHooks(EndEffects effects, java.util.Set<UUID> dreamPlayers, BooleanSupplier dreamActive);

    AutoCloseable installDragonToothSickleEnchanting(ModulePlugin plugin);
}
