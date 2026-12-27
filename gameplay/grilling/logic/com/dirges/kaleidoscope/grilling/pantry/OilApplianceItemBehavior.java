package com.dirges.kaleidoscope.grilling.pantry;

import net.momirealms.craftengine.bukkit.item.behavior.BlockItemBehavior;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import org.bukkit.inventory.ItemStack;
import java.util.UUID;

public final class OilApplianceItemBehavior extends BlockItemBehavior {
    private record Seed(UUID world, long pos) { }
    private static final ThreadLocal<Seed> PLACING = new ThreadLocal<>();
    private final boolean vat;
    private final com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin plugin;
    public OilApplianceItemBehavior(Key block, com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin plugin) { super(block); this.plugin = plugin; vat = block.asString().equals(VatData.ID); }
    public static boolean placing(BlockEntity entity) { Seed seed = PLACING.get(); return seed != null && seed.world.equals(entity.world.world().uuid()) && seed.pos == entity.pos.asLong(); }
    @Override public InteractionResult place(BlockPlaceContext context) {
        var pos = context.getClickedPos(); var world = (org.bukkit.World) context.getLevel().platformWorld();
        if (!plugin.isEnabled() || !org.bukkit.Bukkit.isOwnedByCurrentRegion(new org.bukkit.Location(world, pos.x(), pos.y(), pos.z()))
                || context.getPlayer() != null && !org.bukkit.Bukkit.isOwnedByCurrentRegion((org.bukkit.entity.Player) context.getPlayer().platformPlayer())) return InteractionResult.FAIL;
        if (vat) try { VatData.read(((ItemStack) context.getItem().platformItem()).asOne()); }
        catch (IllegalArgumentException invalid) { return InteractionResult.FAIL; }
        Seed previous = PLACING.get(); PLACING.set(new Seed(context.getLevel().uuid(), context.getClickedPos().asLong()));
        try { return super.place(context); } finally { if (previous == null) PLACING.remove(); else PLACING.set(previous); }
    }
}
