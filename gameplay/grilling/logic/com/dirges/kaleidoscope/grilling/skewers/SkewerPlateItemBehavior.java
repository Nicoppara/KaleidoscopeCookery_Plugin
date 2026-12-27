package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.item.behavior.BlockItemBehavior;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.entity.player.*;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.core.world.context.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes;
import java.util.*;

public final class SkewerPlateItemBehavior extends BlockItemBehavior {
    private record Seed(UUID world, long pos, ItemStack plate) { }
    private static final ThreadLocal<Seed> PLACING = new ThreadLocal<>();
    private final KaleidoscopeGrillingPlugin plugin;
    private final boolean packed;
    public SkewerPlateItemBehavior(KaleidoscopeGrillingPlugin plugin, boolean packed) { super(Key.of(SkewerPlateData.ID)); this.plugin = plugin; this.packed = packed; }
    public static ItemStack prepared(BlockEntity entity) {
        Seed seed = PLACING.get(); return seed != null && seed.pos == entity.pos.asLong() && seed.world.equals(entity.world.world().uuid()) ? seed.plate.asOne() : null;
    }
    @Override public InteractionResult use(World world, net.momirealms.craftengine.core.entity.player.Player user, InteractionHand hand) {
        if (!plugin.isEnabled()) return InteractionResult.FAIL;
        Player player = (Player) user.platformPlayer(); ItemStack held = player.getInventory().getItem(hand == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND);
        if (!packed) {
            if(!player.hasActiveItem())plugin.skewerEating().hydrate(held);
            var food=com.dirges.kaleidoscope.runtime.item.component.Components.get(held,DataComponentTypes.FOOD);
            return user.isSecondaryUseActive()||food==null||!food.canAlwaysEat()&&player.getFoodLevel()>=20?InteractionResult.FAIL:InteractionResult.PASS;
        }
        if (user.isSecondaryUseActive() || SkewerPlateData.read(held, plugin).isEmpty()
                || !plugin.getConfig().getBoolean("skewers.allow-full-hunger", true) && player.getFoodLevel() >= 20) return InteractionResult.FAIL;
        player.startUsingItem(hand == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND); return InteractionResult.SUCCESS_AND_CANCEL;
    }
    @Override public InteractionResult useOnBlock(UseOnContext context) {
        if (!plugin.isEnabled()) return InteractionResult.FAIL;
        if (!context.isSecondaryUseActive()) {
            if (context.getPlayer() != null)
                return use(context.getLevel(), context.getPlayer(), context.getHand());
            return InteractionResult.PASS;
        }
        if (context.getClickedFace() != Direction.UP) return InteractionResult.PASS;
        var pos = context.getClickedPos(); var world = (org.bukkit.World) context.getLevel().platformWorld();
        org.bukkit.Location location = new org.bukkit.Location(world, pos.x(), pos.y(), pos.z());
        if (!org.bukkit.Bukkit.isOwnedByCurrentRegion(location) || !org.bukkit.Bukkit.isOwnedByCurrentRegion(location.clone().add(0, 1, 0))) return InteractionResult.FAIL;
        var state = CraftEngineBlocks.getCustomBlockState(location.getBlock());
        boolean table = plugin.cookeryTable(state);
        if (table && !plugin.getConfig().getBoolean("skewers.intercept-kitchen-table", true)) return InteractionResult.PASS;
        if (!table) {
            var boxes = location.getBlock().getCollisionShape().getBoundingBoxes();
            if (boxes.size() != 1) return InteractionResult.PASS;
            var box = boxes.iterator().next();
            if (box.getMinX() != 0 || box.getMinY() != 0 || box.getMinZ() != 0 || box.getMaxX() != 1 || box.getMaxY() != 1 || box.getMaxZ() != 1) return InteractionResult.PASS;
        }
        return place(new BlockPlaceContext(context));
    }
    @Override public InteractionResult place(BlockPlaceContext context) {
        ItemStack source = (ItemStack) context.getItem().platformItem();
        if (packed && SkewerPlateData.read(source, plugin).isEmpty()) return InteractionResult.PASS;
        ItemStack plate = packed ? SkewerPlateData.write(source, SkewerPlateData.read(source, plugin), plugin) : SkewerPlateData.create(List.of(source.asOne()), plugin);
        if (plate == null) return InteractionResult.FAIL;
        Seed previous = PLACING.get(); PLACING.set(new Seed(context.getLevel().uuid(), context.getClickedPos().asLong(), plate));
        try { return super.place(context); } finally { if (previous == null) PLACING.remove(); else PLACING.set(previous); }
    }
}
