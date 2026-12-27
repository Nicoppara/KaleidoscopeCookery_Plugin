package com.dirges.kaleidoscope.cookery.stations.hearth;

import com.dirges.kaleidoscope.cookery.kitchen.KitchenExtension;
import com.dirges.kaleidoscope.cookery.kitchen.KaleidoscopeAdvancements;
import com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import com.dirges.kaleidoscope.cookery.stations.StockpotController;
import com.dirges.kaleidoscope.cookery.stations.StockpotStage;
import com.dirges.kaleidoscope.cookery.stations.display.TrackedPlayers;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.DirectionUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.SupportTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.SignalGetterProxy;
import org.bukkit.Location;
import net.momirealms.craftengine.core.entity.player.Player;
import org.bukkit.inventory.ItemStack;
import com.dirges.kaleidoscope.cookery.world.HeatSourceUtils;
import com.dirges.kaleidoscope.cookery.world.SupportStateUtils;
import com.dirges.kaleidoscope.cookery.interaction.BehaviorConfig;
import com.dirges.kaleidoscope.cookery.interaction.Hands;
import com.dirges.kaleidoscope.cookery.interaction.InteractGuard;
import com.dirges.kaleidoscope.cookery.interaction.InventoryUtils;
import com.dirges.kaleidoscope.cookery.messages.Localization;
import com.dirges.kaleidoscope.cookery.messages.MessageKeys;
import com.dirges.kaleidoscope.cookery.ingredients.ItemKeys;
import com.dirges.kaleidoscope.cookery.dining.FruitSkewer;
import com.dirges.kaleidoscope.cookery.ingredients.ItemMatch;
import com.dirges.kaleidoscope.cookery.ingredients.ItemNames;
import com.dirges.kaleidoscope.cookery.cooking.ApplianceType;
import com.dirges.kaleidoscope.cookery.cooking.FlexFoodRecipe;
import com.dirges.kaleidoscope.cookery.cooking.ApplianceFoodRegistry;
import com.dirges.kaleidoscope.cookery.cooking.FoodRecipeRegistry;
import com.dirges.kaleidoscope.cookery.cooking.SoupBaseRegistry;
import com.dirges.kaleidoscope.cookery.interaction.RecipeUtils;
import com.dirges.kaleidoscope.cookery.ingredients.RecipeBinder;
import com.dirges.kaleidoscope.cookery.stations.events.StockpotExtractDishEvent;
import com.dirges.kaleidoscope.cookery.interaction.EventUtils;
import java.util.List;

public final class StockpotBehavior extends BukkitBlockBehavior implements EntityBlock, net.momirealms.craftengine.core.block.behavior.WorldlyContainerHolder {
    @Override public Object getContainer(Object block,Object[] args) {
        return com.dirges.kaleidoscope.cookery.stations.KitchenInlet.lookup(args,StockpotController.class,controllerId);
    }


    private static final AtomicBoolean CHAIN_SUPPORT_WARNED = new AtomicBoolean();
    public static final BlockBehaviorFactory<StockpotBehavior> FACTORY = new Factory();
    private int controllerId;
    private Property<Boolean> hasLidProperty;
    private Property<Boolean> hasBaseProperty;
    private Property<Boolean> hasChainsProperty;
    private Property<Direction> facingProperty;

    public int animChunkRadius = TrackedPlayers.DEFAULT_ANIM_CHUNK_RADIUS;
    public int particleInterval = 20;
    public int particleCount = 3;
    public int cookingTime = 400;
    public Key lidItem = ItemKeys.STOCKPOT_LID;
    public Key bowlItem = ItemKeys.BOWL;
    public Key recipeItemNoRecipe = ItemKeys.RECIPE_ITEM_NO_RECIPE;
    public Key recipeItemHasRecipe = ItemKeys.RECIPE_ITEM_HAS_RECIPE;
    // 没配出菜的产物与它的盛出容器 容器写 minecraft:air 表示空手就能盛
    // 原版谜之炖菜自带 use_remainder 吃完会自己退碗 别再登记进 dish_carrier 否则退两个
    public Key failedResultItem = ItemKeys.SUSPICIOUS_STEW;
    public Key failedResultCarrier = ItemKeys.BOWL;

    public StockpotBehavior(BlockDefinition blockDefinition) {
        super(blockDefinition);
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }

        CEWorld world = context.getLevel().storageWorld();
        BlockEntity blockEntity = world.getBlockEntityAtIfLoaded(context.getClickedPos());
        if (blockEntity == null) {
            return InteractionResult.PASS;
        }

        StockpotController controller = blockEntity.controller.get(StockpotController.class, this.controllerId);
        if (controller == null) {
            return InteractionResult.PASS;
        }

        World level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (!InteractGuard.canInteract(player, level, pos)) {
            return InteractionResult.PASS;
        }

        // 只处理主手那次调用 避免主副手各触发一次
        if (context.getHand() == InteractionHand.OFF_HAND) {
            return InteractionResult.PASS;
        }
        InteractionHand mainHand = InteractionHand.MAIN_HAND;
        Item mainItem = player.getItemInHand(mainHand);

        // 锅盖与食谱本 工具副手优先
        InteractionHand toolHand = Hands.toolHand(player, this::isStockpotTool);
        Item toolItem = player.getItemInHand(toolHand);

        // 盖上锅盖 工具
        InteractionResult result = handleAddLid(context, state, controller, player, toolHand, toolItem);
        if (result != InteractionResult.PASS) {
            return result;
        }

        // 取下锅盖 空手 只认主手
        result = handleRemoveLid(context, state, controller, player, mainHand, mainItem);
        if (result != InteractionResult.PASS) {
            return result;
        }

        // 无锅盖时处理汤底/食材/食谱
        if (!state.get(hasLidProperty)) {
            // 汤底 只认主手
            result = handleSoupBase(context, controller, player, mainHand, mainItem);
            if (result != InteractionResult.PASS) {
                return result;
            }

            // 食谱本 工具
            result = handleRecipe(controller, player, toolHand, toolItem);
            if (result != InteractionResult.PASS) {
                return result;
            }

            // 食材 只认主手
            result = handleIngredient(controller, player, mainHand, mainItem, level, pos);
            if (result != InteractionResult.PASS) {
                return result;
            }
        }

        // 盛出成品 只认主手
        result = handleExtractDish(state, controller, player, mainHand, mainItem, pos, world);
        if (result != InteractionResult.PASS) {
            return result;
        }

        return InteractionResult.PASS;
    }

    // 高汤锅的工具类物品 锅盖 食谱本 走副手优先
    private boolean isStockpotTool(Item item) {
        return ItemMatch.is(item, lidItem)
                || ItemMatch.is(item, recipeItemNoRecipe)
                || ItemMatch.is(item, recipeItemHasRecipe) || RecipeBinder.matches(item);
    }

    // 盖上锅盖
    private InteractionResult handleAddLid(UseOnContext context, ImmutableBlockState state, StockpotController controller,
                                           Player player,
                                           InteractionHand hand, Item itemInHand) {
        if (ItemMatch.is(itemInHand, lidItem) && !state.get(hasLidProperty)) {
            if (controller.addLid(itemInHand)) {
                InventoryUtils.shrinkHeld(player, itemInHand, 1);
                KaleidoscopeAdvancements.recordEvent(player, "use_lid_on_stockpot");
                player.swingHand(hand);
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
        }
        return InteractionResult.PASS;
    }

    // 取下锅盖
    private InteractionResult handleRemoveLid(UseOnContext context, ImmutableBlockState state, StockpotController controller,
                                              Player player,
                                              InteractionHand hand, Item itemInHand) {
        if (itemInHand.isEmpty() && state.get(hasLidProperty)) {
            if (!InteractGuard.pickupAllowed(player, context.getLevel(), context.getClickedPos())) return InteractionResult.FAIL;
            Item lid = controller.removeLid();
            if (lid != null) {
                InventoryUtils.giveOrHold(player, hand, lid);
                player.swingHand(hand);
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
        }
        return InteractionResult.PASS;
    }

    // 放入/舀出汤底
    private InteractionResult handleSoupBase(UseOnContext context, StockpotController controller,
                                             Player player,
                                             InteractionHand hand, Item itemInHand) {
        // 放入汤底
        if (SoupBaseRegistry.instance().isSoupBase(itemInHand.id())) {
            if (controller.addSoupBase(itemInHand.id(), HeatSourceUtils.isHeatSourceBelow(context))) {
                KaleidoscopeAdvancements.recordEvent(player, "put_soup_base_in_stockpot");
                InventoryUtils.shrinkHeld(player, itemInHand, 1);
                InventoryUtils.giveOrHold(player, hand, InventoryUtils.createOrEmpty(ItemKeys.BUCKET));
                player.swingHand(hand);
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
        }

        // 舀出汤底
        if (ItemMatch.is(itemInHand, ItemKeys.BUCKET)) {
            if (controller.stage() == StockpotStage.PUT_INGREDIENT && controller.ingredients().isEmpty()) {
                if (!InteractGuard.pickupAllowed(player, context.getLevel(), context.getClickedPos())) return InteractionResult.FAIL;
                Item extractedSoup = controller.extractSoupBase();
                if (extractedSoup != null) {
                    InventoryUtils.shrinkHeld(player, itemInHand, 1);
                    InventoryUtils.giveOrHold(player, hand, extractedSoup);
                    player.swingHand(hand);
                    return InteractionResult.SUCCESS_AND_CANCEL;
                }
            }
            return InteractionResult.SUCCESS_AND_CANCEL;
        }

        return InteractionResult.PASS;
    }

    // 食谱 一键投料 / 记录食谱
    private InteractionResult handleRecipe(StockpotController controller,
                                           Player player,
                                           InteractionHand hand, Item itemInHand) {
        var handled = KitchenExtension.active().recipeUse(controller, player, hand, itemInHand, false,
                recipeItemNoRecipe, recipeItemHasRecipe);
        if (handled != null) return handled;
        if (!ItemMatch.is(itemInHand, recipeItemNoRecipe) && !ItemMatch.is(itemInHand, recipeItemHasRecipe) && !RecipeBinder.matches(itemInHand)) {
            return InteractionResult.PASS;
        }

        ItemStack bukkitStack = ItemStackUtils.getBukkitStack(itemInHand.minecraftItem());

        if (RecipeBinder.matches(itemInHand)) {
            bukkitStack = RecipeBinder.selected(bukkitStack);
            if (bukkitStack == null) return InteractionResult.FAIL;
        }
        if (RecipeUtils.hasRecipe(bukkitStack)) {
            // 一键投料
            if (controller.stage() == StockpotStage.PUT_INGREDIENT && controller.ingredients().isEmpty()) {
                boolean filled = RecipeUtils.tryAutoFill(
                        (org.bukkit.entity.Player) player.platformPlayer(),
                        bukkitStack,
                        controller::addIngredient
                );
                if (filled) {
                    player.swingHand(hand);

                }
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            return InteractionResult.PASS;
        }

        // 记录食谱
        List<Key> ingredientIds = null;
        if (!controller.ingredients().isEmpty()
                && controller.stage() == StockpotStage.PUT_INGREDIENT) {
            ingredientIds = controller.ingredients().stream().map(Item::id).toList();
        } else if (controller.stage() == StockpotStage.FINISHED
                && !controller.lastCookedIngredients().isEmpty()) {
            ingredientIds = controller.lastCookedIngredients();
        }
        // 锅里没料也没有上一次的记录 什么都没发生 交回原版
        if (ingredientIds == null) {
            return InteractionResult.PASS;
        }
        FlexFoodRecipe matchedRecipe = FoodRecipeRegistry.instance()
                .findBestFlexRecipe(ApplianceType.STOCKPOT, ingredientIds, controller.soupBaseId())
                .orElse(null);
        if (matchedRecipe == null) {
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        Item hasRecipeItem = InventoryUtils.createOrEmpty(recipeItemHasRecipe);
        ItemStack recorded = ItemStackUtils.getBukkitStack(hasRecipeItem.minecraftItem());
        RecipeUtils.setRecipeItem(recorded, matchedRecipe.id(), "flex", ingredientIds, controller.soupBaseId(), ((org.bukkit.entity.Player) player.platformPlayer()).getWorld().getSeed());
        InventoryUtils.shrinkHeld(player, itemInHand, 1);
        Item ceRecorded = BukkitItemManager.instance().wrap(recorded);
        InventoryUtils.giveOrHold(player, hand, ceRecorded);
        player.swingHand(hand);
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    // 加入/取出食材
    private InteractionResult handleIngredient(StockpotController controller,
                                               Player player,
                                               InteractionHand hand, Item itemInHand, World level, BlockPos pos) {
        var handled = KitchenExtension.active().ingredientUse(controller, player, hand, itemInHand, false);
        if (handled != null) return handled;
        // 加入食材
        if (!itemInHand.isEmpty()
                && ApplianceFoodRegistry.instance().isAllowed(ApplianceType.STOCKPOT, itemInHand.id())
                && controller.ingredients().size() < StockpotController.MAX_INGREDIENTS) {
            if (controller.addIngredient(itemInHand.copyWithCount(1))) {
                InventoryUtils.shrinkHeld(player, itemInHand, 1);
                player.swingHand(hand);
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
        }

        // 取出食材
        if (itemInHand.isEmpty()) {
            if (!InteractGuard.pickupAllowed(player, level, pos)) return InteractionResult.FAIL;
            Item extracted = controller.extractIngredient(player);
            if (!extracted.isEmpty()) {
                InventoryUtils.giveOrHold(player, hand, extracted);
                player.swingHand(hand);
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
        }

        return InteractionResult.PASS;
    }

    // 盛出成品
    private InteractionResult handleExtractDish(ImmutableBlockState state, StockpotController controller,
                                                Player player, InteractionHand hand, Item itemInHand,
                                                BlockPos pos, CEWorld world) {
        if (controller.stage() != StockpotStage.FINISHED || state.get(hasLidProperty)) {
            return InteractionResult.PASS;
        }
        Item preview = controller.peekResult();
        if (preview.isEmpty()) return InteractionResult.PASS;

        Key carrier = controller.resultCarrier();
        if (ItemMatch.is(preview, FruitSkewer.SYRUP)) {
            Key candied = itemInHand.isEmpty() ? null : FruitSkewer.candied(itemInHand.id());
            if (candied == null) {
                player.sendActionBar(Localization.component(MessageKeys.STOCKPOT_USE_SKEWER));
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            preview = InventoryUtils.createOrEmpty(candied);
            if (preview.isEmpty()) return InteractionResult.SUCCESS_AND_CANCEL;
            carrier = itemInHand.id();
        } else if (carrier == null ? !itemInHand.isEmpty() : !ItemMatch.is(itemInHand, carrier)) {
            if (carrier != null) player.sendActionBar(Localization.componentWithReplacement(MessageKeys.STOCKPOT_USE_BOWL, "%s",
                            ItemNames.displayName(carrier)));
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        // 先预览再发事件 事件取消时不能已经扣掉份数 否则监听器一取消这份汤就没了
        if (!InteractGuard.pickupAllowed(player, world.world(), pos)) return InteractionResult.FAIL;
        ItemStack dish = ItemStackUtils.getBukkitStack(preview.minecraftItem());
        Location loc = new Location((org.bukkit.World) world.world().platformWorld(), pos.x, pos.y, pos.z);
        StockpotExtractDishEvent event = new StockpotExtractDishEvent(
                (org.bukkit.entity.Player) player.platformPlayer(), loc, dish);
        int servings = controller.takeoutCount();
        if (!EventUtils.allowExtraction(controller.blockEntity(), event)
                || controller.takeoutCount() != servings || event.dish() == null || event.dish().isEmpty()) {
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        // 事件已经发出去了 监听器可能已有副作用 这里不能再返回 PASS 让原版接管
        Item held = player.getItemInHand(hand);
        if ((carrier == null ? !held.isEmpty() : !ItemMatch.is(held, carrier))
                || controller.takeOutResult().isEmpty()) return InteractionResult.SUCCESS_AND_CANCEL;
        Item finalResult = BukkitItemManager.instance().wrap(event.dish());
        // 空手盛出的菜不扣任何东西
        if (carrier != null) {
            InventoryUtils.shrinkHeld(player, held, 1);
        }
        InventoryUtils.giveOrHold(player, hand, finalResult);
        player.swingHand(hand);
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    @Override
    public void neighborChanged(Object thisBlock, Object[] args) {
        var state = BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);
        if (state == null || state.isEmpty() || !state.get(hasLidProperty)) return;
        var world = BukkitAdaptor.adapt(LevelProxy.INSTANCE.getWorld(args[1]));
        if (world == null || world.storageWorld() == null) return;
        var entity = world.storageWorld().getBlockEntityAtIfLoaded(LocationUtils.fromBlockPos(args[2]), false);
        if (entity == null || !entity.isValid()) return;
        var pot = entity.controller.get(StockpotController.class, controllerId);
        if (pot != null) pot.lidSignal(SignalGetterProxy.INSTANCE.hasNeighborSignal(args[1], args[2]));
    }

    @Override
    public Object updateShape(Object thisBlock, Object[] args) {
        Object blockState = args[0];
        Object level = args[updateShape$level];
        Object blockPos = args[updateShape$blockPos];
        Object direction = args[updateShape$direction];
        Object neighborState = args[updateShape$neighborState];

        ImmutableBlockState customState = BlockStateUtils.getOptionalCustomBlockState(blockState).orElse(null);
        if (customState == null || customState.isEmpty()) return blockState;

        Direction nmsDirection = DirectionUtils.fromNMSDirection(direction);

        if (nmsDirection == Direction.DOWN) {
            Object belowPos = LocationUtils.below(blockPos);
            Object belowState = BlockGetterProxy.INSTANCE.getBlockState(level, belowPos);
            boolean hasChains = customState.get(this.hasChainsProperty);
            boolean shouldHaveBase = !SupportStateUtils.isSturdyUp(level, belowPos, belowState) && !hasChains;
            if (customState.get(this.hasBaseProperty) != shouldHaveBase) {
                return customState.with(this.hasBaseProperty, shouldHaveBase)
                        .customBlockState().minecraftState();
            }
        }

        if (nmsDirection == Direction.UP) {
            Object abovePos = LocationUtils.above(blockPos);
            Object aboveState = BlockGetterProxy.INSTANCE.getBlockState(level, abovePos);
            boolean shouldHaveChains = canHangChains(level, abovePos, aboveState);
            Object belowPos = LocationUtils.below(blockPos);
            Object belowState = BlockGetterProxy.INSTANCE.getBlockState(level, belowPos);
            boolean shouldHaveBase = !SupportStateUtils.isSturdyUp(level, belowPos, belowState) && !shouldHaveChains;
            if (customState.get(this.hasChainsProperty) != shouldHaveChains
                    || customState.get(this.hasBaseProperty) != shouldHaveBase) {
                return customState
                        .with(this.hasChainsProperty, shouldHaveChains)
                        .with(this.hasBaseProperty, shouldHaveBase)
                        .customBlockState().minecraftState();
            }
        }

        return blockState;
    }

    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        Object level = context.getLevel().minecraftWorld();
        Object clickedPos = LocationUtils.toBlockPos(context.getClickedPos());

        ImmutableBlockState newState = state;

        Object abovePos = LocationUtils.above(clickedPos);
        Object aboveState = BlockGetterProxy.INSTANCE.getBlockState(level, abovePos);
        boolean shouldHaveChains = canHangChains(level, abovePos, aboveState);

        Object belowPos = LocationUtils.below(clickedPos);
        Object belowState = BlockGetterProxy.INSTANCE.getBlockState(level, belowPos);
        boolean shouldHaveBase = !SupportStateUtils.isSturdyUp(level, belowPos, belowState) && !shouldHaveChains;

        newState = newState
                .with(this.hasChainsProperty, shouldHaveChains)
                .with(this.hasBaseProperty, shouldHaveBase);

        return newState;
    }

    private boolean canHangChains(Object level, Object abovePos, Object aboveState) {
        try {
            return BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isFaceSturdy(
                    aboveState, level, abovePos, DirectionProxy.DOWN, SupportTypeProxy.CENTER);
        } catch (Exception e) {
            if (!CHAIN_SUPPORT_WARNED.compareAndSet(false, true)) {
                return false;
            }
            KaleidoscopeCookeryPlugin.instance().getLogger().log(Level.WARNING,
                    "无法检查方块能否挂链子 汤锅链子外观将不显示", e);
            return false;
        }
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity blockEntity) {
        return KitchenExtension.active().wrap(new StockpotController(blockEntity, this));
    }

    @Override
    public void initControllerId(int id) {
        this.controllerId = id;
    }

    public Property<Boolean> getHasLidProperty() {
        return hasLidProperty;
    }

    public Property<Boolean> getHasBaseProperty() {
        return hasBaseProperty;
    }

    public Property<Boolean> getHasChainsProperty() {
        return hasChainsProperty;
    }

    public Property<Direction> getFacingProperty() {
        return facingProperty;
    }

    private static class Factory implements BlockBehaviorFactory<StockpotBehavior> {
        @Override
        public StockpotBehavior create(BlockDefinition block, ConfigSection section) {
            StockpotBehavior behavior = new StockpotBehavior(block);
            behavior.hasLidProperty = BlockBehaviorFactory.getProperty(section.path(), block, "has_lid", Boolean.class);
            behavior.hasBaseProperty = BlockBehaviorFactory.getProperty(section.path(), block, "has_base", Boolean.class);
            behavior.hasChainsProperty = BlockBehaviorFactory.getProperty(section.path(), block, "has_chains", Boolean.class);
            behavior.facingProperty = BlockBehaviorFactory.getProperty(section.path(), block, "facing", Direction.class);

            behavior.animChunkRadius = BehaviorConfig.getInt(section, behavior.animChunkRadius, "animation_view_distance", "animation-view-distance");
            behavior.particleInterval = BehaviorConfig.getInt(section, behavior.particleInterval, "particle_interval", "particle-interval");
            behavior.particleCount = BehaviorConfig.getInt(section, behavior.particleCount, "particle_count", "particle-count");
            behavior.cookingTime = BehaviorConfig.getInt(section, behavior.cookingTime, "cooking_time", "cooking-time");
            behavior.lidItem = Key.of(BehaviorConfig.getString(section, behavior.lidItem.asString(), "lid_item", "lid-item"));
            behavior.bowlItem = Key.of(BehaviorConfig.getString(section, behavior.bowlItem.asString(), "bowl_item", "bowl-item"));
            behavior.recipeItemNoRecipe = Key.of(BehaviorConfig.getString(section, behavior.recipeItemNoRecipe.asString(), "recipe_item_no_recipe", "recipe-item-no-recipe"));
            behavior.recipeItemHasRecipe = Key.of(BehaviorConfig.getString(section, behavior.recipeItemHasRecipe.asString(), "recipe_item_has_recipe", "recipe-item-has-recipe"));
            behavior.failedResultItem = BehaviorConfig.getKey(section, behavior.failedResultItem, "failed_result_item", "failed-result-item");
            behavior.failedResultCarrier = BehaviorConfig.getCarrier(section, behavior.failedResultCarrier, "failed_result_carrier", "failed-result-carrier");
            return behavior;
        }
    }
}
