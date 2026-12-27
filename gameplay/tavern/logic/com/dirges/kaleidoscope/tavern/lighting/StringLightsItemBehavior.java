package com.dirges.kaleidoscope.tavern.lighting;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.item.behavior.FurnitureItemBehavior;
import net.momirealms.craftengine.core.item.behavior.*;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.core.world.context.*;
import org.bukkit.Bukkit;
import org.bukkit.Location;

public final class StringLightsItemBehavior extends ItemBehavior implements FurnitureItem {
    private static final ThreadLocal<Boolean> PLACING = new ThreadLocal<>();
    private final KaleidoscopeTavernPlugin plugin;
    private final FurnitureItemBehavior delegate;
    public StringLightsItemBehavior(KaleidoscopeTavernPlugin plugin, FurnitureItemBehavior delegate) { this.plugin = plugin; this.delegate = delegate; }
    @Override public Key furniture() { return delegate.furniture(); }
    public static boolean placing() { return Boolean.TRUE.equals(PLACING.get()); }
    @Override public InteractionResult useOnBlock(UseOnContext context) {
        if (!plugin.isEnabled() || context.getPlayer() == null) return InteractionResult.FAIL;
        var actor = (org.bukkit.entity.Player) context.getPlayer().platformPlayer();
        if (!Bukkit.isOwnedByCurrentRegion(actor)) return InteractionResult.FAIL;
        var world = (org.bukkit.World) context.getLevel().platformWorld();
        if (actor.getWorld() != world || !readable(world, context.getClickedPos())) return InteractionResult.FAIL;
        var placement = new BlockPlaceContext(context);
        var target = placement.getClickedPos();
        if (!readable(world, target) || !placement.canPlace()) return InteractionResult.FAIL;
        if (StringLightsController.at(new Location(world, target.x(), target.y(), target.z())) != null)
            return InteractionResult.FAIL;
        return place(centerHit(context, target));
    }

    private static boolean readable(org.bukkit.World world, BlockPos pos) {
        int x = pos.x() >> 4, z = pos.z() >> 4;
        return pos.y() >= world.getMinHeight() && pos.y() < world.getMaxHeight()
                && Bukkit.isOwnedByCurrentRegion(world, x, z) && world.isChunkLoaded(x, z);
    }

    private static UseOnContext centerHit(UseOnContext source, BlockPos target) {
        var side = source.getClickedFace();
        var center = new Vec3d(target.x() + .5, target.y(), target.z() + .5);
        var hit = new BlockHitResult(center, side.stepY() == 0 ? side : Direction.UP,
                source.getClickedPos(), source.isInside());
        return new UseOnContext(source.getLevel(), source.getPlayer(), source.getHand(), source.getItem(), hit);
    }

    private InteractionResult place(UseOnContext context) {
        boolean outermost = !placing();
        if (outermost) PLACING.set(true);
        try {
            return delegate.place(context);
        } catch (StringLightsController.PlacementRejected failure) {
            failure.abort();
            return InteractionResult.FAIL;
        } finally {
            if (outermost) PLACING.remove();
        }
    }
}
