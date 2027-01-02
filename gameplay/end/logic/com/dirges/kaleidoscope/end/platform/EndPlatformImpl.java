package com.dirges.kaleidoscope.end.platform;

import com.dirges.kaleidoscope.end.consumption.EndEffects;
import com.dirges.kaleidoscope.runtime.compat.GameRegistryAccess;
import com.dirges.kaleidoscope.runtime.util.CapturedBlockWrite;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.PathfinderMob;
import com.destroystokyo.paper.entity.ai.Goal;
import com.destroystokyo.paper.entity.ai.GoalType;
import com.destroystokyo.paper.entity.ai.GoalKey;
import java.util.EnumSet;
import org.bukkit.Bukkit;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.damage.CraftDamageSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackProxy;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.BlockState;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.event.CraftEventFactory;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Endermite;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;

import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;

/** Multi-version (1.21.1-26.3) NMS and ByteBuddy adapter for Kaleidoscope End. */
public final class EndPlatformImpl implements EndPlatform {
    private static final Attribute TEMPT_RANGE = GameRegistryAccess.attribute("tempt_range", "generic.tempt_range");

    private static final GoalKey<Endermite> AMETHYST_TEMPTATION = GoalKey.of(Endermite.class,
            new NamespacedKey("kaleidoscope_end", "amethyst_temptation"));

    /** Use the vanilla targeting and pathfinding checks through Paper's goal lifecycle. */
    private record Temptation(TemptGoal vanilla) implements Goal<Endermite> {
        @Override public GoalKey<Endermite> getKey() { return AMETHYST_TEMPTATION; }
        @Override public EnumSet<GoalType> getTypes() { return EnumSet.of(GoalType.MOVE, GoalType.LOOK); }
        @Override public boolean shouldActivate() { return vanilla.canUse(); }
        @Override public boolean shouldStayActive() { return vanilla.canContinueToUse(); }
        @Override public void start() { vanilla.start(); }
        @Override public void tick() { vanilla.tick(); }
        @Override public void stop() { vanilla.stop(); }
    }

    @Override
    public boolean isFallDamage(DamageSource source) {
        return ((net.minecraft.world.damagesource.DamageSource) CraftDamageSourceProxy.INSTANCE.getHandle(source))
                .is(DamageTypeTags.IS_FALL);
    }

    @Override
    public long levelGameTime(Object nativeLevel) {
        return ((Level) nativeLevel).getGameTime();
    }

    @Override
    public void disableFallingDrop(Object nativeFallingBlockEntity) {
        ((FallingBlockEntity) nativeFallingBlockEntity).disableDrop();
    }

    @Override
    public boolean canFitInsideContainer(ItemStack stack) {
        return ((net.minecraft.world.item.Item) ItemStackProxy.INSTANCE.getItem(ItemStackUtils.unwrap(stack)))
                .canFitInsideContainerItems();
    }

    @Override
    public ItemStack finishUsingItem(Player player, ItemStack single) {
        return com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().finishUsingItem(player, single);
    }

    @Override
    public FoodStats foodStats(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        net.minecraft.world.item.ItemStack raw = (net.minecraft.world.item.ItemStack) ItemStackUtils.unwrap(stack);
        net.minecraft.world.food.FoodProperties props = raw.get(net.minecraft.core.component.DataComponents.FOOD);
        return props == null ? null : new FoodStats(props.nutrition(), props.saturation(), props.canAlwaysEat());
    }

    @Override
    public void dropArchaeologyLoot(Location at, BlockState previous, Player actor, Direction face, Item loot) {
        Location point = at.clone().add(face.stepX() + 0.5, face.stepY() + 0.625, face.stepZ() + 0.5);
        Level level = (Level) BukkitAdaptor.adapt(at.getWorld()).minecraftWorld();
        ItemEntity entity = new ItemEntity(level, point.getX(), point.getY(), point.getZ(),
                (net.minecraft.world.item.ItemStack) loot.minecraftItem());
        entity.setDeltaMovement(Vec3.ZERO);
        ServerPlayer nativePlayer = (ServerPlayer) ((CraftEntity) actor).getHandle();
        CraftEventFactory.handleBlockDropItemEvent(at.getBlock(), previous, nativePlayer, List.of(entity));
    }

    @Override
    public boolean boneMealTransactionAvailable(Object nativeServerLevel) {
        return !VersionHelper.hasFoliaPatch || CapturedBlockWrite.activeStates(nativeServerLevel)==null;
    }

    @Override
    public Object useItemOn(Object nativeItemStack, Object nativeUseOnContext) {
        return ((net.minecraft.world.item.ItemStack) nativeItemStack).useOn((UseOnContext) nativeUseOnContext);
    }

    @Override
    public void setCloudOwner(AreaEffectCloud cloud, Object nativeOwner) {
        ((net.minecraft.world.entity.AreaEffectCloud) BukkitAdaptor.adapt(cloud).minecraftEntity())
                .setOwner((net.minecraft.world.entity.LivingEntity) nativeOwner);
    }

    @Override
    public Goal<Endermite> attachEndermiteTemptGoal(Endermite mob, BooleanSupplier enabled) {
        Attribute range = TEMPT_RANGE;
        if (range == null) {
            throw new IllegalStateException("Missing native temptation range attribute");
        }
        if (mob.getAttribute(range) == null) {
            mob.registerAttribute(range);
            mob.getAttribute(range).setBaseValue(10);
        }
        PathfinderMob raw = (PathfinderMob) BukkitAdaptor.adapt(mob).minecraftEntity();
        TemptGoal goal = new TemptGoal(
                raw,
                1.25d,
                stack -> enabled.getAsBoolean()
                        && stack.getItem() == Items.AMETHYST_SHARD
                        && com.dirges.kaleidoscope.runtime.util.Items.id(ItemStackUtils.asCraftMirror(stack)).equals("minecraft:amethyst_shard"),
                false
        );
        var temptation = new Temptation(goal);
        Bukkit.getMobGoals().addGoal(mob, 3, temptation);
        return temptation;
    }

    @Override
    public void removeEndermiteTemptGoal(Endermite mob, Goal<Endermite> goal) {
        Bukkit.getMobGoals().removeGoal(mob, goal);
    }

    @Override
    public boolean isChangedDimensionRemoval(Entity entity) {
        return ((CraftEntity) entity).getHandle().getRemovalReason()
                == net.minecraft.world.entity.Entity.RemovalReason.CHANGED_DIMENSION;
    }

    @Override
    public ArchaeologyBrushHook installArchaeologyHook(ModulePlugin plugin) {
        return new ArchaeologyNative(plugin);
    }

    @Override
    public AutoCloseable installConchHook() {
        ConchEnchantingCompat enchanting = new ConchEnchantingCompat();
        return new ConchMenuHook(enchanting::modify);
    }

    @Override
    public AutoCloseable installDragonBreathBucketHook(BiFunction<Object, Object, Boolean> collectCallback) {
        return new DragonBreathBucketHook(collectCallback);
    }

    @Override
    public ActiveHook installDreamHooks(EndEffects effects, java.util.Set<UUID> dreamPlayers, BooleanSupplier dreamActive) {
        return new DreamEffectHooks(effects, dreamPlayers, dreamActive);
    }

    @Override
    public AutoCloseable installDragonToothSickleEnchanting(ModulePlugin plugin) {
        return new DragonSickleEnchanting(plugin);
    }
}
