package com.dirges.kaleidoscope.cookery.stations;

import com.dirges.kaleidoscope.cookery.interaction.InteractGuard;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.world.context.UseOnContext;

public final class KitchenDeviceBehavior extends BukkitBlockBehavior implements EntityBlock,
        net.momirealms.craftengine.core.block.behavior.WorldlyContainerHolder {
    @Override public Object getContainer(Object block, Object[] args) {
        return "tray".equals(kind) ? KitchenInlet.lookup(args, KitchenDevice.class, index) : null;
    }
    public static final BlockBehaviorFactory<KitchenDeviceBehavior> FACTORY = (block, section) -> new KitchenDeviceBehavior(block, section.getString("device", "shelf"));

    private final String kind;
    private int index;
    private KitchenDeviceBehavior(BlockDefinition definition, String kind) {
        super(definition);
        this.kind = kind;
    }
    @Override public void neighborChanged(Object block,Object[] args) {
        if(!"shelf".equals(kind))return;
        var world=net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy.INSTANCE.getWorld(args[1]);
        var pos=net.momirealms.craftengine.bukkit.util.LocationUtils.fromBlockPos(args[2]);
        var storage=net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt(world).storageWorld();
        var entity=storage==null?null:storage.getBlockEntityAtIfLoaded(pos,false);
        if(entity==null || !entity.isValid())return;
        var device=entity.controller.get(KitchenDevice.class,index);
        if(device==null)return;
        device.signal(net.momirealms.craftengine.proxy.minecraft.world.level.SignalGetterProxy.INSTANCE.hasNeighborSignal(args[1],args[2]));
    }
    @Override public void randomTick(Object block,Object[] args) {
        if (!"tree".equals(kind) && !"eggplant".equals(kind)) return;
        var world=net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy.INSTANCE.getWorld(args[1]);
        var pos=net.momirealms.craftengine.bukkit.util.LocationUtils.fromBlockPos(args[2]);
        var entity=net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(pos,false);
        if(entity==null)return;
        var tree=entity.controller.get(KitchenDevice.class,index);
        if(tree!=null)tree.randomGrowth();
    }
    @Override public void initControllerId(int id) { index = id; }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return new KitchenDevice(entity, kind);
    }
    @Override public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext ctx, ImmutableBlockState state) {
        return true;
    }
    @Override public InteractionResult useOnBlock(UseOnContext ctx, ImmutableBlockState state) {
        var player = ctx.getPlayer();
        var pos = ctx.getClickedPos();
        if (player == null || ctx.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        // A stale CE handler must not transfer an item after the owning module stopped.
        var plugin = com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin.instance();
        if (plugin == null || !plugin.isEnabled()) return InteractionResult.SUCCESS_AND_CANCEL;
        if (!InteractGuard.canOpenContainer(player, ctx.getLevel(), pos)) return InteractionResult.SUCCESS_AND_CANCEL;
        var entity = ctx.getLevel().storageWorld().getBlockEntityAtIfLoaded(pos);
        if (entity == null) return InteractionResult.PASS;
        var device = entity.controller.get(KitchenDevice.class, index);
        if (device == null) return InteractionResult.PASS;
        if ("tray".equals(kind)) {
            if (ctx.getClickedFace() != net.momirealms.craftengine.core.util.Direction.UP) return InteractionResult.PASS;
            var hit = ctx.getClickedLocation();
            int slot = BambooTrayRules.slot(hit.x() - pos.x(), hit.z() - pos.z());
            return device.useTray(player, slot) ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.PASS;
        }
        return device.use(player) ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.PASS;
    }
}
