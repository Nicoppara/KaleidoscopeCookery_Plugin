package net.kaleidoscope.cookery.block.entity;

import java.util.function.Predicate;
import net.kaleidoscope.cookery.api.ItemTags;
import net.kaleidoscope.cookery.block.behavior.BambooTrayBehavior;
import net.kaleidoscope.cookery.block.behavior.ChoppingBoardBehavior;
import net.kaleidoscope.cookery.block.behavior.OilPotBehavior;
import net.kaleidoscope.cookery.block.behavior.TeapotBehavior;
import net.kaleidoscope.cookery.item.KitchenEnchantments;
import net.kaleidoscope.cookery.block.behavior.FruitBasketBehavior;
import net.kaleidoscope.cookery.block.behavior.KitchenShelfBehavior;
import net.kaleidoscope.cookery.block.behavior.PotBehavior;
import net.kaleidoscope.cookery.block.behavior.StockpotBehavior;
import net.kaleidoscope.cookery.item.FruitSkewer;
import net.kaleidoscope.cookery.item.ItemKeys;
import net.kaleidoscope.cookery.item.KitchenShovel;
import net.kaleidoscope.cookery.item.LunchBagContents;
import net.kaleidoscope.cookery.plugin.KaleidoscopeCookeryPlugin;
import net.kaleidoscope.cookery.recipe.ApplianceFoodRegistry;
import net.kaleidoscope.cookery.recipe.ApplianceType;
import net.kaleidoscope.cookery.recipe.SoupBaseRegistry;
import net.kaleidoscope.cookery.util.BlockStates;
import net.kaleidoscope.cookery.util.HeatSourceUtils;
import net.kaleidoscope.cookery.util.InventoryUtils;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.*;
import org.bukkit.block.data.Directional;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public final class KitchenAutomation implements Listener {
    private static final BlockFace[] INPUTS = {
        BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };
    static final Key BASKET = Key.of("kaleidoscopecookery:fruit_basket");

    private static final Key TEAPOT = Key.of("kaleidoscopecookery:teapot");
    private static final Key OIL_POT = Key.of("kaleidoscopecookery:oil_pot");

    static boolean readable(Block block) {
        var world = block.getWorld();
        int x = block.getX() >> 4, z = block.getZ() >> 4;
        return world.isChunkLoaded(x, z) && Bukkit.isOwnedByCurrentRegion(world, x, z);
    }

    private static BlockEntity entity(Block block) {
        if (!readable(block)) return null;
        return BukkitAdaptor.adapt(block.getWorld())
                .storageWorld()
                .getBlockEntityAtIfLoaded(new BlockPos(block.getX(), block.getY(), block.getZ()));
    }

    private static BlockEntityController controller(BlockEntity tile) {
        if (tile == null) return null;
        var behavior = tile.blockState.behavior();
        var pot = behavior.getFirst(PotBehavior.class);
        if (pot != null) return pot.controller(tile);
        var stock = behavior.getFirst(StockpotBehavior.class);
        if (stock != null) return stock.controller(tile);
        var basket = behavior.getFirst(FruitBasketBehavior.class);
        if (basket != null) return basket.controller(tile);
        var shelf = behavior.getFirst(KitchenShelfBehavior.class);
        if (shelf != null) return shelf.controller(tile);
        var tray = behavior.getFirst(BambooTrayBehavior.class);
        if (tray != null) return tray.controller(tile);
        var teapot = behavior.getFirst(TeapotBehavior.class);
        if (teapot != null) return teapot.controller(tile);
        var oil = behavior.getFirst(OilPotBehavior.class);
        if (oil != null) return oil.controller(tile);
        var board = behavior.getFirst(ChoppingBoardBehavior.class);
        return board == null ? null : board.controller(tile);
    }

    static Block block(BlockEntity tile) {
        return ((org.bukkit.World) tile.world.world().platformWorld())
                .getBlockAt(tile.pos.x(), tile.pos.y(), tile.pos.z());
    }

    static boolean powered(BlockEntity tile) {
        Block block = block(tile);
        return block.isBlockPowered() || block.isBlockIndirectlyPowered();
    }

    private static boolean hot(BlockEntity tile) {
        return HeatSourceUtils.isHeatSource(
                tile.world.world().minecraftWorld(),
                LocationUtils.below(LocationUtils.toBlockPos(tile.pos)));
    }

    private static boolean oil(Item input) {
        return input.id().equals(ItemKeys.OIL) || ItemTags.instance().matches(ItemKeys.OIL, input);
    }

    static boolean canPack(Item input) {
        return !input.isEmpty()
                && !input.id().equals(BASKET)
                && !LunchBagContents.isLunchBag(input)
                && !LunchBagContents.isEatingForm(input)
                && !ItemStackUtils.getBukkitStack(input).getType().name().endsWith("SHULKER_BOX");
    }

    private static boolean insert(BlockEntity tile, BlockEntityController target, Item one) {
        if (target instanceof KitchenShelfController shelf) return shelf.insert(one, 1) == 1;
        if (target instanceof FruitBasketController basket)
            return canPack(one) && basket.putOn(one) == 1;
        if (target instanceof BambooTrayController tray) return tray.insertOne(one);
        if (target instanceof OilPotController oilPot) return oilPot.acceptsOil(one) && oilPot.addOil(1) == 1;
        if (target instanceof TeapotController teapot) return teapot.addIngredient(one) == 1;
        if (target instanceof ChoppingBoardController board) return board.canChop(one) && board.place(one);
        if (target instanceof StockpotController stock) {
            return stock.stage() == StockpotStage.PUT_INGREDIENT
                    && ApplianceFoodRegistry.instance().isAllowed(ApplianceType.STOCKPOT, one.id())
                    && stock.addIngredient(one);
        }
        if (target instanceof PotController pot) {
            if (oil(one)) {
                if (pot.hasOil() || !hot(tile) || pot.stage() != PotStage.IDLE) return false;
                pot.setHasOil(true);
                return true;
            }
            return pot.hasOil()
                    && pot.stage() == PotStage.IDLE
                    && pot.addIngredient(one, hot(tile), null);
        }
        return false;
    }

    /**
     * Vanilla hoppers cannot address a CraftEngine virtual inventory. Transfer on the appliance's
     * owning tick.
     */
    private static boolean transferTick(Block block) {
        return (block.getWorld().getFullTime() + block.getX() + block.getZ()) % 8 == 0;
    }

    static void feedHoppers(Block block, Predicate<Item> accept) {
        if (!transferTick(block)) return;
        for (BlockFace face : INPUTS) {
            Block neighbor = block.getRelative(face);
            if (!readable(neighbor) || neighbor.getType() != Material.HOPPER) continue;
            var data = (org.bukkit.block.data.type.Hopper) neighbor.getBlockData();
            if (!data.isEnabled() || data.getFacing() != face.getOppositeFace()) continue;
            Hopper hopper = (Hopper) neighbor.getState(false);
            if (hopper.getTransferCooldown() > 0) continue;
            Inventory inventory = hopper.getInventory();
            for (int slot = 0; slot < inventory.getSize(); slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (stack == null || stack.getType().isAir()) continue;
                if (!accept.test(wrap(stack.asOne()))) continue;
                debit(inventory, slot);
                hopper.setTransferCooldown(8);
                break;
            }
        }
    }

    static void hoppers(BlockEntity tile, BlockEntityController target) {
        Block block = block(tile);
        if (!transferTick(block)) return;
        feedHoppers(block, one -> insert(tile, target, one));
        if (target instanceof PotController || target instanceof StockpotController) {
            var center = block.getLocation().add(.5, .8, .5);
            for (var drop :
                    block.getWorld()
                            .getNearbyEntitiesByType(
                                    org.bukkit.entity.Item.class, center, .46, .46, .46)) {
                if (!Bukkit.isOwnedByCurrentRegion(drop) || !drop.isValid()) continue;
                ItemStack stack = drop.getItemStack();
                Item one = wrap(stack.asOne());
                int inserted = 0;
                while (inserted < stack.getAmount() && insert(tile, target, one.copyWithCount(1)))
                    inserted++;
                if (inserted == stack.getAmount()) drop.remove();
                else if (inserted > 0)
                    drop.setItemStack(stack.asQuantity(stack.getAmount() - inserted));
            }
            return;
        }
        Block below = block.getRelative(BlockFace.DOWN);
        if (!readable(below)
                || below.getType() != Material.HOPPER
                || !((org.bukkit.block.data.type.Hopper) below.getBlockData()).isEnabled()) return;
        Hopper hopper = (Hopper) below.getState(false);
        if (hopper.getTransferCooldown() > 0) return;
        if (pullOutput(target, hopper.getInventory())) hopper.setTransferCooldown(8);
    }

    private static boolean pullOutput(BlockEntityController target, Inventory inventory) {
        if (target instanceof KitchenShelfController shelf && output(inventory, shelf.peekOne())) {
            shelf.removeOne();
            return true;
        }
        if (target instanceof FruitBasketController basket && output(inventory, basket.peekOne())) {
            basket.removeOne();
            return true;
        }
        if (target instanceof BambooTrayController tray) {
            int slot = tray.completedSlot();
            if (slot >= 0 && output(inventory, tray.item(slot))) {
                tray.take(slot, false);
                return true;
            }
        }
        if (target instanceof OilPotController pot && pot.oilCount() > 0
                && output(inventory, pot.oilItem())) {
            pot.removeOil(1);
            return true;
        }
        return false;
    }

    private static boolean output(Inventory inventory, Item item) {
        return !item.isEmpty() && inventory.addItem(ItemStackUtils.getBukkitStack(item.copyWithCount(1))).isEmpty();
    }

    private static Key applianceBlock(Item item) {
        Key id = item.id();
        if (id.equals(ItemKeys.OIL_POT_EMPTY)) return OIL_POT;
        return id.equals(BASKET) || id.equals(BambooTrayController.TRAY) || id.equals(TEAPOT) || id.equals(OIL_POT)
                ? id : null;
    }

    private static Item wrap(ItemStack stack) {
        return BukkitItemManager.instance().wrap(stack);
    }

    private static void debit(Inventory inventory, int slot) {
        ItemStack stack = inventory.getItem(slot);
        inventory.setItem(
                slot, stack.getAmount() == 1 ? null : stack.asQuantity(stack.getAmount() - 1));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        Block source = event.getBlock();
        if (source.getType() != Material.DISPENSER) return;
        BlockFace facing = ((Directional) source.getBlockData()).getFacing();
        Block target = source.getRelative(facing);
        if (!readable(target)) return;
        ItemStack sample = event.getItem().asOne();
        Key placement = target.getType().isAir() ? applianceBlock(wrap(sample)) : null;
        if (placement == null && controller(entity(target)) == null) return;
        event.setCancelled(true);
        // Vanilla restores its selected slot when the cancelled event returns.
        Bukkit.getRegionScheduler()
                .run(
                        KaleidoscopeCookeryPlugin.instance(),
                        source.getLocation(),
                        task -> {
                            if (source.getType() != Material.DISPENSER
                                    || ((Directional) source.getBlockData()).getFacing() != facing
                                    || !readable(target)) return;
                            Inventory inventory =
                                    ((Dispenser) source.getState(false)).getInventory();
                            for (int i = 0; i < inventory.getSize(); i++) {
                                ItemStack stack = inventory.getItem(i);
                                if (stack == null || !stack.isSimilar(sample)) continue;
                                Item one = wrap(stack.asOne());
                                if (placement != null) {
                                    if (!target.getType().isAir() || !place(target, placement, facing)) return;
                                    BlockEntity tile = entity(target);
                                    BlockEntityController placed = controller(tile);
                                    if (placed != null) {
                                        placed.loadCustomDataFromItem(one);
                                        tile.world.blockEntityChanged(tile.pos);
                                        debit(inventory, i);
                                    } else CraftEngineBlocks.remove(target);
                                    return;
                                }
                                BlockEntity tile = entity(target);
                                BlockEntityController machine = controller(tile);
                                if (machine == null) return;
                                operate(tile, machine, one, inventory, i, target, facing);
                                return;
                            }
                        });
    }

    private static boolean place(Block target, Key id, BlockFace facing) {
        var definition = CraftEngineBlocks.byId(id);
        if (definition == null) return false;
        var state = definition.defaultState();
        if (id.equals(TEAPOT)) {
            net.momirealms.craftengine.core.block.property.Property<net.momirealms.craftengine.core.util.Direction> property =
                    state.getProperty("facing");
            var direction = facing.getModY() == 0
                    ? net.momirealms.craftengine.core.util.Direction.valueOf(facing.name())
                    : net.momirealms.craftengine.core.util.Direction.NORTH;
            if (property != null) state = state.with(property, direction);
        }
        return CraftEngineBlocks.place(target.getLocation(), state, true);
    }

    private static void operate(
            BlockEntity tile,
            BlockEntityController machine,
            Item one,
            Inventory inventory,
            int slot,
            Block target,
            BlockFace facing) {
        if (machine instanceof ChoppingBoardController board) {
            var behavior = tile.blockState.behavior().getFirst(ChoppingBoardBehavior.class);
            if (behavior.isKnife(one)) {
                int level = KitchenEnchantments.level(inventory.getItem(slot), KitchenEnchantments.QUICK);
                board.cut(1 << level);
                return;
            }
        }
        Block output = target.getRelative(facing);
        if (!readable(output)) return;
        if (machine instanceof StockpotController stock) {
            if (SoupBaseRegistry.instance().isSoupBase(one.id())) {
                if (stock.addSoupBase(one.id(), hot(tile))) {
                    debit(inventory, slot);
                    give(inventory, target, new ItemStack(Material.BUCKET));
                }
                return;
            }
            var behavior = tile.blockState.behavior().getFirst(StockpotBehavior.class);
            if (one.id().equals(ItemKeys.STOCKPOT_LID)) {
                if (stock.addLid(one)) {
                    BlockStates.sync(
                            tile, tile.blockState.with(behavior.getHasLidProperty(), true));
                    debit(inventory, slot);
                }
                return;
            }
            if (stock.hasLid() && KitchenShovel.is(one, ItemKeys.KITCHEN_SHOVEL)) {
                Item lid = stock.removeLid();
                if (lid != null && !lid.isEmpty()) {
                    BlockStates.sync(
                            tile, tile.blockState.with(behavior.getHasLidProperty(), false));
                    deliver(output, lid);
                }
                return;
            }
            Item dish = stock.peekResult();
            if (!dish.isEmpty()) {
                Key carrier = stock.resultCarrier();
                boolean shovel = KitchenShovel.is(one, ItemKeys.KITCHEN_SHOVEL);
                if (dish.id().equals(FruitSkewer.SYRUP)) {
                    Key id = FruitSkewer.candied(one.id());
                    if (id == null || (dish = InventoryUtils.createOrEmpty(id)).isEmpty()) return;
                    carrier = one.id();
                }
                if (carrier == null ? !shovel : !one.id().equals(carrier)) return;
                if (stock.takeOutResult().isEmpty()) return;
                if (carrier != null) debit(inventory, slot);
                deliver(output, dish);
                return;
            }
        }
        if (machine instanceof PotController pot) {
            boolean shovel = KitchenShovel.is(one, ItemKeys.KITCHEN_SHOVEL);
            Item dish = pot.peekResult();
            if (!dish.isEmpty()) {
                Key carrier = pot.resultCarrier();
                if (carrier == null ? !shovel : !one.id().equals(carrier)) return;
                int count = carrier == null ? pot.resultCount() : 1;
                pot.consumeResult(count);
                if (carrier != null) debit(inventory, slot);
                for (int i = 0; i < count; i++) deliver(output, dish.copyWithCount(1));
                return;
            }
            if (shovel) {
                if (!KitchenShovel.hasOil(one, ItemKeys.KITCHEN_SHOVEL_OIL_MODEL)) {
                    pot.stirFry(hot(tile), null);
                } else if (!pot.hasOil() && pot.stage() == PotStage.IDLE && hot(tile)) {
                    pot.setHasOil(true);
                    Item clean =
                            KitchenShovel.isLegacy(one)
                                    ? InventoryUtils.createOrEmpty(ItemKeys.KITCHEN_SHOVEL)
                                    : one;
                    KitchenShovel.setHasOil(
                            clean,
                            false,
                            ItemKeys.KITCHEN_SHOVEL,
                            ItemKeys.KITCHEN_SHOVEL_OIL_MODEL);
                    debit(inventory, slot);
                    give(inventory, target, ItemStackUtils.getBukkitStack(clean));
                }
                return;
            }
        }
        if (insert(tile, machine, one)) debit(inventory, slot);
    }

    private static void deliver(Block destination, Item item) {
        ItemStack stack = ItemStackUtils.getBukkitStack(item);
        if (destination.getState(false) instanceof Container container)
            give(container.getInventory(), destination, stack);
        else destination.getWorld().dropItem(destination.getLocation().add(.5, .5, .5), stack);
    }

    private static void give(Inventory inventory, Block overflow, ItemStack stack) {
        for (ItemStack left : inventory.addItem(stack).values()) {
            overflow.getWorld().dropItem(overflow.getLocation().add(.5, .5, .5), left);
        }
    }
}
