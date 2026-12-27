package com.dirges.kaleidoscope.end.gardening;

import io.papermc.paper.event.entity.EntityInsideBlockEvent;
import com.dirges.kaleidoscope.runtime.block.NativeCropGrowth;
import com.dirges.kaleidoscope.runtime.compat.WorldGameRules;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.block.behavior.CropBlockBehavior;
import net.momirealms.craftengine.bukkit.item.BukkitItem;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.bukkit.world.BukkitWorld;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.behavior.BonemealableBlock;
import net.momirealms.craftengine.core.block.behavior.RandomTickBlock;
import net.momirealms.craftengine.core.block.property.IntegerProperty;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.context.ContextHolder;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Ravager;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.player.PlayerHarvestBlockEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Native random ticks only; mature plants have no ticking work or block entity. */
public final class EnderMintBehavior extends BukkitBlockBehavior implements BonemealableBlock, RandomTickBlock {
    public static final String ID = "kaleidoscope_end:ender_mint";

    private final IntegerProperty age;
    private final CropBlockBehavior bonemeal;

    public EnderMintBehavior(BlockDefinition block, ConfigSection section) {
        super(block);
        this.age = (IntegerProperty) block.<Integer>getProperty("age");
        this.bonemeal = CropBlockBehavior.FACTORY.create(block, section);
    }

    public static EnderMintBehavior from(ImmutableBlockState state) {
        return state == null ? null : state.behavior().getFirst(EnderMintBehavior.class);
    }

    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        return state.with(this.age, 0);
    }

    @Override
    public boolean canRandomlyTick(ImmutableBlockState state) {
        return state.get(this.age) < 7;
    }

    @Override
    public boolean isValidBonemealTarget(Object block, Object[] args) {
        return this.bonemeal.isValidBonemealTarget(block, args);
    }

    @Override
    public boolean isBonemealSuccess(Object block, Object[] args) {
        return true;
    }

    @Override
    public void performBonemeal(Object block, Object[] args) {
        this.bonemeal.performBonemeal(block, args);
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        InteractionResult result = this.bonemeal.useOnBlock(context, state);
        // CE crop bonemeal returns PASS on a mature crop, including with an empty main hand.
        // CE only calls the source-style block useWithoutItem fallback for TRY_EMPTY_HAND.
        return result == InteractionResult.PASS && state.get(this.age) == 7 ? InteractionResult.TRY_EMPTY_HAND : result;
    }

    @Override
    public void randomTick(Object block, Object[] args) {
        NativeCropGrowth.randomTick(this.blockDefinition, this.age, args);
    }

    @Override
    public void entityInside(Object block, Object[] args) {
        Entity entity = EntityProxy.INSTANCE.getBukkitEntity(args[3]);
        if (!(entity instanceof Ravager)) {
            return;
        }
        BlockPos pos = LocationUtils.fromBlockPos(args[2]);
        World world = LevelProxy.INSTANCE.getWorld(args[1]);
        Location at = new Location(world, pos.x(), pos.y(), pos.z());
        if (!Bukkit.isOwnedByCurrentRegion(entity)
                || !Bukkit.isOwnedByCurrentRegion(at)
                || !entity.isValid()
                || entity.isDead()
                || entity.getWorld() != world) {
            return;
        }
        ImmutableBlockState state = BlockStateUtils.getNullableCustomBlockState(args[0]);
        if (from(state) != this || CraftEngineBlocks.getCustomBlockState(at.getBlock()) != state) {
            return;
        }
        if (!new EntityInsideBlockEvent(entity, at.getBlock()).callEvent()
                || !Bukkit.isOwnedByCurrentRegion(entity)
                || !Bukkit.isOwnedByCurrentRegion(at)
                || !entity.isValid()
                || entity.isDead()
                || entity.getWorld() != world
                || CraftEngineBlocks.getCustomBlockState(at.getBlock()) != state) {
            return;
        }
        EntityChangeBlockEvent event = new EntityChangeBlockEvent(entity, at.getBlock(), Material.AIR.createBlockData());
        event.setCancelled(!WorldGameRules.mobGriefing(world));
        event.callEvent();
        if (!event.isCancelled()
                && Bukkit.isOwnedByCurrentRegion(entity)
                && Bukkit.isOwnedByCurrentRegion(at)
                && entity.isValid()
                && !entity.isDead()
                && entity.getWorld() == world
                && CraftEngineBlocks.getCustomBlockState(at.getBlock()) == state) {
            LevelWriterProxy.INSTANCE.destroyBlock(args[1], args[2], true);
        }
    }

    @Override
    public InteractionResult useWithoutItem(UseOnContext context, ImmutableBlockState state) {
        net.momirealms.craftengine.core.entity.player.Player player = context.getPlayer();
        if (player == null || player.isAdventureMode() || state.get(this.age) != 7) {
            return InteractionResult.PASS;
        }
        if (context.getHand() != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        Player actor = (Player) player.platformPlayer();
        BlockPos pos = context.getClickedPos();
        net.momirealms.craftengine.core.world.World world = context.getLevel();
        Location location = new Location((World) world.platformWorld(), pos.x(), pos.y(), pos.z());
        if (!Bukkit.isOwnedByCurrentRegion(actor) || !Bukkit.isOwnedByCurrentRegion(location)) {
            return InteractionResult.FAIL;
        }
        if (Items.id(actor.getInventory().getItemInMainHand()).equals("kaleidoscopecookery:sickle")) {
            return InteractionResult.PASS;
        }
        return harvest(actor, location, false) ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.FAIL;
    }

    public boolean harvest(Player actor, Location location, boolean sickle) {
        if (!Bukkit.isOwnedByCurrentRegion(actor)
                || !Bukkit.isOwnedByCurrentRegion(location)
                || !actor.isValid()
                || actor.isDead()
                || actor.getGameMode() == GameMode.SPECTATOR
                || actor.getGameMode() == GameMode.ADVENTURE
                || actor.getWorld() != location.getWorld()) {
            return false;
        }
        ImmutableBlockState state = CraftEngineBlocks.getCustomBlockState(location.getBlock());
        if (from(state) != this || state.get(this.age) != 7) {
            return false;
        }
        BukkitWorld world = BukkitAdaptor.adapt(location.getWorld());
        net.momirealms.craftengine.core.entity.player.Player player = BukkitAdaptor.adapt(actor);
        BlockPos pos = new BlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ());
        Location before = actor.getLocation();
        if (!BukkitCraftEngine.instance().antiGriefProvider().test(actor, Flag.BREAK, location)
                || !unchanged(actor, before, location, state)) {
            return false;
        }
        if (!BukkitCraftEngine.instance().antiGriefProvider().test(actor, Flag.INTERACT, location)
                || !unchanged(actor, before, location, state)) {
            return false;
        }
        WorldPosition center = new WorldPosition(world, pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5);
        // Source hand harvest passes an empty tool, including creative; fortune only affects actual block breaking.
        List<Item> drops = state.getDrops(ContextHolder.builder()
                .withParameter(DirectContextParameters.POSITION, center)
                .withParameter(DirectContextParameters.CUSTOM_BLOCK_STATE, state)
                .withOptionalParameter(DirectContextParameters.PLAYER, player)
                .build(), world, player);
        List<ItemStack> harvested = new ArrayList<>(drops.size());
        for (Item drop : drops) {
            harvested.add(((BukkitItem) drop).getBukkitItem().clone());
        }
        PlayerHarvestBlockEvent event = new PlayerHarvestBlockEvent(actor, location.getBlock(), EquipmentSlot.HAND, harvested);
        if (!event.callEvent() || !unchanged(actor, before, location, state)) {
            return false;
        }
        if (!LevelWriterProxy.INSTANCE.setBlock(
                world.minecraftWorld(),
                LocationUtils.toBlockPos(pos),
                state.with(this.age, sickle ? 0 : 5).customBlockState().minecraftState(),
                sickle ? UpdateFlags.UPDATE_ALL : UpdateFlags.UPDATE_CLIENTS)) {
            return false;
        }
        if (WorldGameRules.blockDrops(location.getWorld())) {
            for (ItemStack drop : event.getItemsHarvested()) {
                if (drop != null && !drop.isEmpty()) {
                    world.dropItemNaturally(center, BukkitAdaptor.adapt(drop));
                }
            }
        }
        world.playBlockSound(center, Key.of("minecraft:block.crop.break"), 1, 1);
        actor.swingMainHand();
        return true;
    }

    private boolean unchanged(Player actor, Location before, Location location, ImmutableBlockState state) {
        return Bukkit.isOwnedByCurrentRegion(actor)
                && Bukkit.isOwnedByCurrentRegion(location)
                && actor.isValid()
                && !actor.isDead()
                && actor.getWorld() == location.getWorld()
                && actor.getLocation().distanceSquared(before) == 0
                && actor.getGameMode() != GameMode.SPECTATOR
                && actor.getGameMode() != GameMode.ADVENTURE
                && CraftEngineBlocks.getCustomBlockState(location.getBlock()) == state;
    }
}
