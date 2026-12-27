package com.dirges.kaleidoscope.cookery.stations;
import com.dirges.kaleidoscope.cookery.stations.events.ChoppingBoardCutEvent;
import com.dirges.kaleidoscope.cookery.kitchen.KitchenExtension;
import com.dirges.kaleidoscope.cookery.world.BlockEntityNbt;
import com.dirges.kaleidoscope.cookery.world.BlockStates;
import com.dirges.kaleidoscope.cookery.stations.cut.ChoppingBoardBehavior;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.libraries.nbt.Tag;
import com.dirges.kaleidoscope.cookery.interaction.DropUtils;
import com.dirges.kaleidoscope.cookery.stations.display.TrackedPlayers;
import com.dirges.kaleidoscope.cookery.cooking.ApplianceType;
import com.dirges.kaleidoscope.cookery.cooking.ApplianceFoodRegistry;
import com.dirges.kaleidoscope.cookery.cooking.CookingPlan;
import com.dirges.kaleidoscope.cookery.cooking.FoodRecipeRegistry;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public class ChoppingBoardController extends BlockEntityController {
    private static final float DISPLAY_HEIGHT = 0.625f;
    private static final float DROP_HEIGHT = DISPLAY_HEIGHT + 0.1f;
    private static final String DATA_KEY = "kaleidoscopecookery:chopping_board";
    private static final String K_BLOCK_ENTITY_TAG = "BlockEntityTag";
    private static final String K_DATA_VERSION = "data_version";
    private static final String K_STAGE = "stage";
    private static final String K_ITEM = "item";
    private static final String K_PROCESSING_PLAN = "processing_plan";
    private static final String K_PROCESSING_BLOCKED = "processing_blocked";

    private final ChoppingBoardBehavior behavior;
    private final ChoppingBoardElement element;
    private Item placedItem = Item.empty();
    // 当前切割阶段
    private int currentStage = 0;
    private CookingPlan cookingPlan;
    private boolean processingBlocked;

    public ChoppingBoardController(BlockEntity blockEntity, ChoppingBoardBehavior behavior) {
        super(blockEntity);
        this.behavior = behavior;
        // 展示实体置于方块中心上方
        this.element = new ChoppingBoardElement(this, new WorldPosition(
                null, (float) super.blockEntity.pos.x() + 0.5f,
                (float) super.blockEntity.pos.y() + DISPLAY_HEIGHT,
                (float) super.blockEntity.pos.z() + 0.5f
        ));
    }

    public float facingYawRadians() {
        var facingProperty = behavior.getFacingProperty();
        if (facingProperty == null) {
            return 0f;
        }
        Direction f = BlockStates.value(super.blockEntity.blockState, facingProperty, facingProperty.defaultValue());
        int data2D = switch (f) {
            case WEST -> 1;
            case NORTH -> 2;
            case EAST -> 3;
            default -> 0;
        };
        float yaw = (float) Math.toRadians(data2D * 90);
        if (f == Direction.NORTH || f == Direction.SOUTH) {
            yaw += (float) Math.PI;
        }
        return yaw;
    }

    @Override
    public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(
            CEWorld world, ImmutableBlockState blockState) {
        return null;
    }

    public void refreshDynamicElement(BiConsumer<ChoppingBoardElement, Player> consumer) {
        TrackedPlayers.forEach(super.blockEntity, trackedPlayer -> consumer.accept(this.element, trackedPlayer));
    }

    public void refreshElementState() {
        if (element.prepareUpdate()) refreshDynamicElement(ChoppingBoardElement::update);
    }

    public boolean isEmpty() {
        return currentStage == 0 || placedItem.isEmpty();
    }

    // 该物品是否允许放上砧板
    public boolean canChop(Item food) {
        return ApplianceFoodRegistry.instance().isAllowed(ApplianceType.CHOPPING_BOARD, food.id());
    }

    public Item placedItem() {
        return placedItem;
    }

    public int currentStage() {
        return currentStage;
    }

    // 当前阶段的展示模型 无料或配方没给模型时返回 null
    // 返回 null 不代表不显示 调用方会退回展示放上去的物品本身
    public String currentStageModel() {
        if (isEmpty()) {
            return null;
        }
        CookingPlan plan = cookingPlan;
        if (plan == null || !plan.valid() || !plan.matched()) {
            return null;
        }
        int idx = Math.min(currentStage, plan.workRequired()) - 1;
        if (idx < 0 || idx >= plan.choppingValues().size()) {
            return null;
        }
        return plan.choppingValues().get(idx);
    }

    public boolean place(Item food) {
        if (!isEmpty() || !canChop(food)) {
            return false;
        }
        this.placedItem = food.copyWithCount(1);
        this.currentStage = 1;
        this.cookingPlan = FoodRecipeRegistry.instance().planChopping(food.id());
        this.processingBlocked = false;
        refreshElementState();
        super.blockEntity.world.blockEntityChanged(super.blockEntity.pos);
        return true;
    }

    public boolean ready() {
        return !processingBlocked && !isEmpty() && cookingPlan != null && cookingPlan.valid()
                && cookingPlan.matched() && currentStage >= cookingPlan.workRequired();
    }

    public CutResult cut() {
        return cut(0);
    }

    public CutResult cut(int quickKnifeLevel) {
        return cut(quickKnifeLevel, null, null);
    }

    public CutResult cut(int quickKnifeLevel, Player user, org.bukkit.inventory.ItemStack tool) {
        if (isEmpty() || processingBlocked) {
            return CutResult.NOTHING;
        }
        if (cookingPlan == null) cookingPlan = FoodRecipeRegistry.instance().planChopping(placedItem.id());
        if (!cookingPlan.valid()) {
            blockProcessing();
            return CutResult.NOTHING;
        }
        if (!cookingPlan.matched()) {
            return CutResult.NOTHING;
        }

        var actor = user == null ? null : (org.bukkit.entity.Player) user.platformPlayer();
        var pos = blockEntity.pos;
        var at = new org.bukkit.Location((org.bukkit.World) blockEntity.world.world().platformWorld(), pos.x(), pos.y(), pos.z());
        if (tool != null && !new ChoppingBoardCutEvent.Pre(actor, at, tool).callEvent()) return CutResult.NOTHING;
        CutResult result = commitCut(quickKnifeLevel);
        if (tool != null && result != CutResult.NOTHING) new ChoppingBoardCutEvent.Post(actor, at, tool).callEvent();
        return result;
    }

    private CutResult commitCut(int quickKnifeLevel) {
        if (currentStage < cookingPlan.workRequired()) {
            currentStage = QuickKnife.advance(currentStage, cookingPlan.workRequired(), quickKnifeLevel);
            refreshElementState();
            super.blockEntity.world.blockEntityChanged(super.blockEntity.pos);
            return CutResult.ADVANCED;
        }

        var outputs = cookingPlan.buildOutputs();
        if (outputs.isEmpty()) {
            blockProcessing();
            return CutResult.NOTHING;
        }
        Runnable committed = KitchenExtension.active().captureChop(this);
        for (Item result : outputs.get()) {
            if (!result.isEmpty()) {
                DropUtils.dropAtHeight(super.blockEntity, result, DROP_HEIGHT);
            }
        }
        clearBoard();
        if (committed != null) committed.run();
        return CutResult.FINISHED;
    }

    private void blockProcessing() {
        if (processingBlocked) return;
        processingBlocked = true;
        java.util.logging.Logger.getLogger(ChoppingBoardController.class.getName()).warning(
                "砧板配方快照无效或产物不可用，保留原料并暂停：" + blockEntity.pos);
        blockEntity.world.blockEntityChanged(blockEntity.pos);
    }

    public Item takeBack() {
        if (isEmpty() || currentStage > 1 && !processingBlocked) {
            return Item.empty();
        }
        Item ret = placedItem;
        clearBoard();
        return ret;
    }

    private void clearBoard() {
        this.placedItem = Item.empty();
        this.currentStage = 0;
        this.cookingPlan = null;
        this.processingBlocked = false;
        refreshElementState();
        super.blockEntity.world.blockEntityChanged(super.blockEntity.pos);
    }

    // 切割结果
    public enum CutResult { NOTHING, ADVANCED, FINISHED }

    @Override
    public boolean hasElement() {
        return true;
    }

    @Override
    public void gatherElements(Consumer<BlockEntityElement> consumer) {
        consumer.accept(element);
    }

    @Override
    public void onRemove() {
        Item drop = placedItem;
        placedItem = Item.empty();
        DropUtils.dropOnRemove(blockEntity, drop);
        super.onRemove();
    }

    @Override
    public void loadCustomDataFromItem(Item item) {
        Object nmsItem = item.minecraftItem();
        Tag tag = ItemStackUtils.saveMinecraftItemStackAsTag(nmsItem);
        if (tag instanceof CompoundTag compoundTag && compoundTag.containsKey(K_BLOCK_ENTITY_TAG)) {
            loadCustomData(compoundTag.getCompound(K_BLOCK_ENTITY_TAG));
        }
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        if (isEmpty()) {
            return;
        }
        CompoundTag data = new CompoundTag();
        data.putInt(K_DATA_VERSION, VersionHelper.WORLD_VERSION);
        data.putInt(K_STAGE, currentStage);
        BlockEntityNbt.putItem(data, K_ITEM, placedItem);
        if (cookingPlan != null) data.put(K_PROCESSING_PLAN, cookingPlan.save());
        data.putBoolean(K_PROCESSING_BLOCKED, processingBlocked);
        tag.put(DATA_KEY, data);
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        CompoundTag data = tag.getCompound(DATA_KEY);
        if (data == null) {
            return;
        }
        this.currentStage = data.getInt(K_STAGE, 0);
        this.placedItem = BlockEntityNbt.getItem(data, K_ITEM, BlockEntityNbt.dataVersion(data));
        if (this.placedItem.isEmpty()) {
            this.currentStage = 0;
        }
        cookingPlan = data.containsKey(K_PROCESSING_PLAN) ? CookingPlan.load(data.getCompound(K_PROCESSING_PLAN))
                : (placedItem.isEmpty() ? null : FoodRecipeRegistry.instance().planChopping(placedItem.id()));
        processingBlocked = data.getBoolean(K_PROCESSING_BLOCKED, false);
        this.element.refreshPackets();
    }
}
