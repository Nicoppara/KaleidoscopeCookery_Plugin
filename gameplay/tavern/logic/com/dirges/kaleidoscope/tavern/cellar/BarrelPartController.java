package com.dirges.kaleidoscope.tavern.cellar;

import net.kaleidoscope.lib.api.client.StationPreview;

import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.world.CEWorld;

/** Structural parts never own inventory or emit loot. */
public final class BarrelPartController extends BlockEntityController implements StationPreview {
    private final AddonPlugin plugin;
    private int checks;
    public BarrelPartController(BlockEntity entity, AddonPlugin plugin) { super(entity); this.plugin = plugin; }
    @Override public void onRemove() {
        BarrelBehavior behavior = blockEntity.blockState.behavior().getFirst(BarrelBehavior.class);
        if (behavior != null) {
            var world = (org.bukkit.World) blockEntity.world.world().platformWorld();
            var root = BarrelBehavior.origin(blockEntity.pos, blockEntity.blockState);
            var entity = BarrelBehavior.owned(world, root) ? blockEntity.world.getBlockEntityAtIfLoaded(root, false) : null;
            var controller = entity == null ? null : entity.controller.get(BarrelController.class, 0);
            behavior.removeOthers(world, blockEntity.pos, blockEntity.blockState, controller == null || !controller.dropsSuppressed());
        }
    }
    private void tick() {
        if (++checks % 97 != 0 || !plugin.isEnabled()) return;
        var world = (org.bukkit.World) blockEntity.world.world().platformWorld();
        var root = BarrelBehavior.origin(blockEntity.pos, blockEntity.blockState);
        if (!BarrelBehavior.owned(world, root)) return;
        var state = CraftEngineBlocks.getCustomBlockState(world.getBlockAt(root.x(), root.y(), root.z()));
        if (state == null || state.behavior().getFirst(BarrelBehavior.class)==null || !BarrelBehavior.root(state) || !BarrelBehavior.formed(state)) {
            CraftEngineBlocks.remove(world.getBlockAt(blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z()), null, false, false, false);
        }
    }
    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState state) {
        return createTickerHelper((BlockEntityTicker<BarrelPartController>) (level, pos, block, controller) -> controller.tick());
    }

    @Override public String preview(org.bukkit.entity.Player viewer, Output out) {
        if (!blockEntity.isValid() || blockEntity.world == null || !BarrelBehavior.formed(blockEntity.blockState)) return "";
        var world = (org.bukkit.World) blockEntity.world.world().platformWorld();
        var root = BarrelBehavior.origin(blockEntity.pos, blockEntity.blockState);
        if (!BarrelBehavior.owned(world,root) || !plugin.context().protection().allowed(viewer,
                net.kaleidoscope.lib.api.protection.ProtectionService.Action.OPEN_CONTAINER,
                new org.bukkit.Location(world,root.x(),root.y(),root.z()))) return "";
        var entity = blockEntity.world.getBlockEntityAtIfLoaded(root,false);
        var controller = entity == null ? null : entity.controller.get(BarrelController.class,0);
        return controller == null ? "" : controller.preview(viewer,out);
    }
}
