package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.World;

import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.BlockHitResultProxy;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import org.bukkit.Location;
import org.bukkit.entity.Player;

public final class DrinkBehavior extends WaterloggedBlockBehavior implements EntityBlock {
    private final KaleidoscopeTavernPlugin plugin;
    public final int maxCount;
    public final boolean bottled;
    public final String storedItem;
    private final boolean populateDefault;
    private final boolean collisionFurniture;

    public DrinkBehavior(BlockDefinition definition, KaleidoscopeTavernPlugin plugin, int maxCount, boolean bottled, String storedItem, boolean populateDefault) {
        this(definition, plugin, maxCount, bottled, storedItem, populateDefault, true);
    }

    @SuppressWarnings("unchecked")
    public DrinkBehavior(BlockDefinition definition, KaleidoscopeTavernPlugin plugin, int maxCount, boolean bottled, String storedItem, boolean populateDefault, boolean collisionFurniture) {
        super(definition, (Property<Boolean>) definition.getProperty("waterlogged"));
        if (maxCount < 1 || maxCount > 4) throw new IllegalArgumentException("Drink group size must be 1..4");
        this.plugin = plugin; this.maxCount = maxCount; this.bottled = bottled;
        this.storedItem = storedItem.isEmpty() ? definition.id().asString() : Key.of(storedItem).asString();
        this.populateDefault = populateDefault;
        this.collisionFurniture = collisionFurniture;
    }
    public boolean usesCollisionFurniture() { return collisionFurniture; }
    @Override public void initControllerId(int id) { }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) { return new DrinkController(entity, plugin, maxCount, bottled, storedItem, populateDefault, collisionFurniture); }
    @Override public Item itemToPickup(World world, BlockPos pos, ImmutableBlockState state,
                                       net.momirealms.craftengine.core.entity.player.Player player) {
        if (!plugin.isEnabled() || !org.bukkit.Bukkit.isOwnedByCurrentRegion(
                (org.bukkit.World) world.platformWorld(), pos.x() >> 4, pos.z() >> 4)) return null;
        var storage = world.storageWorld();
        if (storage == null) return null;
        BlockEntity entity = storage.getBlockEntityAtIfLoaded(pos, false);
        if (entity == null || !entity.isValid() || entity.blockState != state || entity.controller == null) return null;
        var drink = entity.controller.get(DrinkController.class, 0);
        return drink == null ? null : drink.itemToPickup();
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        if (!storedItem.equals(context.getItem().id().asString())) return null;
        ImmutableBlockState next = super.updateStateForPlacement(context, state);
        if (next == null) return null;
        return next.getProperty("facing")==null?next:next.with(next.<Direction>getProperty("facing"), context.getHorizontalDirection().opposite());
    }
    @Override public void placeMultiState(Object block,Object[] args){
        com.dirges.kaleidoscope.runtime.block.PlacementFacing.apply(args,DrinkController.class,DrinkController::facing,plugin.getLogger());
    }
    @Override public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) { return true; }
    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (!plugin.isEnabled() || context.getPlayer() == null) return InteractionResult.PASS;
        Player player = (Player) context.getPlayer().platformPlayer();
        if (player.getGameMode() == org.bukkit.GameMode.SPECTATOR) return InteractionResult.FAIL;
        // As in DrinkBlockItem, offer the matching stack to this group before
        // letting secondary use place another block. Success consumes the click.
        var pos = context.getClickedPos(); var world = (org.bukkit.World) context.getLevel().platformWorld();
        if(!org.bukkit.Bukkit.isOwnedByCurrentRegion(player)||!org.bukkit.Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4))return InteractionResult.FAIL;
        if (!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player, net.kaleidoscope.lib.api.protection.ProtectionService.Action.forHand(context.getPlayer().getItemInHand(context.getHand()).isEmpty()), new Location(world, pos.x(), pos.y(), pos.z()))) return InteractionResult.FAIL;
        BlockEntity entity = context.getLevel().storageWorld().getBlockEntityAtIfLoaded(pos);
        DrinkController controller = entity == null ? null : entity.controller.get(DrinkController.class, 0);
        return controller != null && controller.interact(player, context.getHand()) ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.PASS;
    }
    @Override public Object playerWillDestroy(Object block, Object[] args) {
        Player player = ServerPlayerProxy.INSTANCE.getBukkitEntity(args[3]);
        if (player.getGameMode() == org.bukkit.GameMode.CREATIVE) {
            var pos = LocationUtils.fromBlockPos(args[1]);
            BlockEntity entity = BukkitAdaptor.adapt(LevelProxy.INSTANCE.getWorld(args[0])).storageWorld().getBlockEntityAtIfLoaded(pos);
            DrinkController controller = entity == null ? null : entity.controller.get(DrinkController.class, 0);
            if (controller != null) controller.suppressDrops();
        }
        return args[2];
    }
    @Override public void onProjectileHit(Object block, Object[] args) {
        if (!plugin.isEnabled()) return;
        var pos = LocationUtils.fromBlockPos(BlockHitResultProxy.INSTANCE.getBlockPos(args[2]));
        if (!com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge()
                .projectileMayInteract(args[3], args[0], LocationUtils.toBlockPos(pos))) return;
        var world = LevelProxy.INSTANCE.getWorld(args[0]);
        var projectile = (org.bukkit.entity.Projectile) EntityProxy.INSTANCE.getBukkitEntity(args[3]);
        DrinkEvents.shatter(plugin, projectile, world.getBlockAt(pos.x(), pos.y(), pos.z()));
    }
}
