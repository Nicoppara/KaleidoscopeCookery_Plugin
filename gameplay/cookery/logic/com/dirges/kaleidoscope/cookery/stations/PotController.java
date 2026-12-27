package com.dirges.kaleidoscope.cookery.stations;

import com.dirges.kaleidoscope.cookery.stations.events.PotShovelHitEvent;
import com.dirges.kaleidoscope.cookery.kitchen.KitchenExtension;
import com.dirges.kaleidoscope.cookery.kitchen.KaleidoscopeAdvancements;
import com.dirges.kaleidoscope.cookery.messages.MessageKeys;
import com.dirges.kaleidoscope.cookery.stations.hearth.PotBehavior;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.sound.SoundSource;
import net.momirealms.craftengine.core.util.ItemUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import com.dirges.kaleidoscope.cookery.world.BlockStates;
import com.dirges.kaleidoscope.cookery.world.HeatSourceUtils;
import com.dirges.kaleidoscope.cookery.world.BlockEntityNbt;
import com.dirges.kaleidoscope.cookery.interaction.DropUtils;
import com.dirges.kaleidoscope.cookery.interaction.InventoryUtils;
import com.dirges.kaleidoscope.cookery.stations.display.TrackedPlayers;
import com.dirges.kaleidoscope.cookery.cooking.ApplianceType;
import com.dirges.kaleidoscope.cookery.cooking.ApplianceFoodRegistry;
import com.dirges.kaleidoscope.cookery.cooking.FoodRecipeRegistry;
import com.dirges.kaleidoscope.cookery.cooking.FoodRecipeResult;
import com.dirges.kaleidoscope.cookery.cooking.CookingPlan;
import com.dirges.kaleidoscope.cookery.messages.Localization;
import com.dirges.kaleidoscope.cookery.interaction.EventUtils;
import com.dirges.kaleidoscope.cookery.interaction.FoliaUtil;
import com.dirges.kaleidoscope.cookery.ingredients.ItemKeys;
import com.dirges.kaleidoscope.cookery.ingredients.ItemNames;
import com.dirges.kaleidoscope.cookery.kitchen.PotCookConditions;
import com.dirges.kaleidoscope.cookery.stations.events.PotStirFryEvent;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;

import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public class PotController extends BlockEntityController implements KitchenInlet.Target {
    private KitchenInlet inputPort;
    @Override public Object inlet(){
        if(inputPort==null)inputPort=new KitchenInlet(this);
        return inputPort.handle;
    }
    @Override public boolean acceptsHopper(Item item){
        if(!result.isEmpty() || animating || stage!=PotStage.IDLE || processingBlocked || ingredients.size()>=MAX_INGREDIENTS)return false;
        return item.id().equals(ItemKeys.OIL) ? !hasOil() && hasHeatBelow()
                : hasOil() && ApplianceFoodRegistry.instance().isAllowed(ApplianceType.POT,item.id());
    }
    @Override public boolean insertHopper(Item item){
        if(!acceptsHopper(item))return false;
        if(!item.id().equals(ItemKeys.OIL))return addIngredient(item,false,null);
        setHasOil(true);
        return true;
    }

    static final int MAX_INGREDIENTS = 9;
    private static final String DATA_KEY = "kaleidoscopecookery:cooking_pot";
    private static final String K_DATA_VERSION = "data_version";
    private static final String K_SEED = "seed";
    private static final String K_HAS_OIL = "has_oil";
    private static final String K_STIR_FRY_COUNT = "stir_fry_count";
    private static final String K_COOKING_STATUS = "cooking_status";
    private static final String K_CURRENT_TICK = "current_tick";
    private static final String K_INGREDIENTS = "ingredients";
    private static final String K_RESULTS = "results";
    private static final String K_CARRIER = "carrier";
    private static final String K_COOKED_ING = "cooked_ing";
    private static final String K_COOKED_DISH = "cooked_dish";
    private static final String K_PROCESSING_PLAN = "processing_plan";
    private static final String K_STIR_ANIMATION_TICKS = "stir_animation_ticks";
    private static final String K_PROCESSING_BLOCKED = "processing_blocked";
    private static final int STIR_ANIMATION_TICKS = 24;
    private static final Key DAMAGE_GENERIC = Key.of("minecraft:generic");
    private static final Key SOUND_FIRE_AMBIENT = Key.of("minecraft:block.fire.ambient");

    private PotStage stage = PotStage.IDLE;
    private int currentTick = 0;
    // 一锅只出一种成品 count 为可盛出的份数
    private Item result = Item.empty();
    // 这锅成品的盛装容器 null 表示空手就能取 出锅提示与盛出判定都看它
    private Key resultCarrier = null;
    private final List<Item> ingredients = new ArrayList<>();
    private final List<Item> ingredientsView = Collections.unmodifiableList(ingredients);
    private final PotElement element;
    private boolean animating = false;
    private boolean handlingStir;
    private int stirAnimationTicks;
    private CookingPlan cookingPlan;
    private boolean processingBlocked;
    private boolean hasOil = false;
    private int stirFryCount = 0;
    private long seed = System.currentTimeMillis();
    private int lastSentBrightness = -1;
    private static final int PREPARATION_TICKS = 1200;
    private int cookedIngredientCount = 0;
    private int cookedDishCount = 0;
    private BiConsumer<Player, PotController> onStirFryCallback;

    private final PotBehavior behavior;

    public PotController(BlockEntity entity, PotBehavior behavior) {
        super(entity);
        this.behavior = behavior;
        this.element = new PotElement(this, new WorldPosition(
                null, (float) entity.pos.x() + 0.5f, (float) entity.pos.y() + 0.1f, (float) entity.pos.z() + 0.5f
        ));
    }

    @Override
    public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState blockState) {
        return createTickerHelper((w, pos, state, controller) -> this.tick());
    }

    public int animChunkRadius() {
        return behavior.animChunkRadius;
    }

    public void refreshDynamicElement(BiConsumer<PotElement, Player> consumer) {
        TrackedPlayers.forEach(blockEntity, player -> consumer.accept(element, player));
    }

    public void tick() {
        if (processingBlocked || (stage == PotStage.IDLE && !hasOil)) return;

        if (stirAnimationTicks > 0 && --stirAnimationTicks == 0) {
            animating = false;
            blockEntity.world.blockEntityChanged(blockEntity.pos);
        }
        if (stage == PotStage.COOKING) {
            ensureCookingPlan();
            if (!cookingPlan.valid()) {
                blockProcessing();
                return;
            }
            // Batch saved before independent cook times were introduced.
            if (cookingPlan.cookingTicks() == 0) {
                if (!animating && stirFryCount >= cookingPlan.workRequired()) completeCooking();
                return;
            }
        }
        if (currentTick <= 0 || !hasHeatBelow()) return;
        currentTick--;
        if (currentTick % 20 == 0) {
            playCookingSound();
            if (stage == PotStage.BURNT) {
                int newBrightness = PotElement.burntBrightness(currentTick, behavior.burntToCharcoalTime);
                if (newBrightness != lastSentBrightness) {
                    lastSentBrightness = newBrightness;
                    element.updateBrightness(newBrightness);
                }
            }
        }

        if (currentTick == 0) {
            if (stage == PotStage.IDLE) {
                if (ingredients.isEmpty()) resetPot();
                else {
                    ensureCookingPlan();
                    if (!cookingPlan.valid()) blockProcessing();
                    else beginCooking();
                }
            } else if (stage == PotStage.COOKING) {
                completeCooking();
            } else if (stage == PotStage.DONE) {
                burnDish();
            } else if (stage == PotStage.BURNT) {
                dropCharcoal();
                resetPot();
            }
        }
    }

    // 盛出窗口过点烧焦成黑暗料理
    private void beginCooking() {
        stage = PotStage.COOKING;
        currentTick = cookingPlan.cookingTicks();
        blockEntity.world.blockEntityChanged(blockEntity.pos);
    }

    private void burnDish() {
        int prevCount = result.isEmpty() ? 0 : result.count();
        Item dark = InventoryUtils.createOrEmpty(behavior.burntResultItem);
        result = ItemUtils.isEmpty(dark) ? Item.empty() : dark.count(Math.max(1, prevCount));
        resultCarrier = result.isEmpty() ? null : behavior.burntResultCarrier;
        cookedIngredientCount = ingredients.size();
        cookedDishCount = Math.max(1, prevCount);

        stage = PotStage.BURNT;
        currentTick = behavior.burntToCharcoalTime;
        lastSentBrightness = -1;
        updateBlockState();
        blockEntity.updateConstantRenderers();
        element.refreshPackets();
        blockEntity.world.blockEntityChanged(blockEntity.pos);
    }

    public void setOnStirFryCallback(BiConsumer<Player, PotController> callback) {
        this.onStirFryCallback = callback;
    }

    // 起炒条件 内置规则是在火上且已倒油 可用 PotCookConditions 整条覆写
    // 翻炒与一键投料共用起炒判定；无自定义条件时不构造快照
    public PotCookConditions.Verdict cookVerdict(boolean hasHeatSource, Player player) {
        if (player != null && PotCookConditions.instance().hasConditions()) {
            PotCookConditions.Verdict custom = PotCookConditions.instance().evaluate(
                    (org.bukkit.entity.Player) player.platformPlayer(), potState(hasHeatSource));
            if (custom != null) {
                return custom;
            }
        }
        if (!hasHeatSource) {
            return PotCookConditions.Verdict.deny(MessageKeys.POT_NEED_HEAT);
        }
        if (!hasOil) {
            return PotCookConditions.Verdict.deny(MessageKeys.POT_NEED_OIL_FIRST);
        }
        return PotCookConditions.Verdict.ALLOW;
    }

    private PotCookConditions.PotState potState(boolean hasHeatSource) {
        List<ItemStack> stacks = new ArrayList<>(ingredients.size());
        for (Item item : ingredients) {
            stacks.add(ItemStackUtils.getBukkitStack(item.minecraftItem()));
        }
        Location loc = new Location((World) blockEntity.world.world().platformWorld(),
                blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z());
        return new PotCookConditions.PotState(loc, hasOil, hasHeatSource, List.copyOf(stacks), stirFryCount);
    }

    // 翻炒结果 IDLE 表示锅里没得炒 交回主手逻辑 DENIED 表示起炒条件没满足 已经提示过玩家
    public enum StirResult { OK, IDLE, DENIED }

    public StirResult stirFry(boolean hasHeatSource, Player player) {
        return stirFry(hasHeatSource, player, null);
    }

    public StirResult stirFry(boolean hasHeatSource, Player player, org.bukkit.inventory.ItemStack tool) {
        if (stage == PotStage.DONE || stage == PotStage.BURNT || ingredients.isEmpty()) {
            return StirResult.IDLE;
        }
        // One animation per pot, shared by both hands, all players and automation.
        // Reject before events, durability, audio and animation scheduling.
        if (processingBlocked || handlingStir || animating || stirAnimationTicks > 0) return StirResult.DENIED;
        if (stage == PotStage.COOKING) {
            ensureCookingPlan();
            if (!cookingPlan.valid()) {
                blockProcessing();
                return StirResult.DENIED;
            }
            if (stirFryCount >= cookingPlan.workRequired()) return StirResult.DENIED;
        }
        handlingStir = true;
        try {
            return performStir(hasHeatSource, player, tool);
        } finally {
            handlingStir = false;
        }
    }

    private StirResult performStir(boolean hasHeatSource, Player player, org.bukkit.inventory.ItemStack tool) {

        // 起炒条件不满足就彻底拦下 不播动画不挥手 只提示 想改规则走 PotCookConditions
        PotCookConditions.Verdict verdict = cookVerdict(hasHeatSource, player);
        if (!verdict.allowed()) {
            if (player != null && verdict.message() != null) {
                player.sendActionBar(Localization.component(verdict.message()));
            }
            return StirResult.DENIED;
        }

        var actor = player == null ? null : (org.bukkit.entity.Player) player.platformPlayer();
        Location stirLoc = new Location((World) blockEntity.world.world().platformWorld(), blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z());
        if (tool != null && !new PotShovelHitEvent.Pre(actor, stirLoc, tool).callEvent()) return StirResult.DENIED;
        if (player != null) {
            PotStirFryEvent event = new PotStirFryEvent((org.bukkit.entity.Player) player.platformPlayer(), stirLoc, stirFryCount + 1);
            if (EventUtils.fireAndCheckCancel(event)) return StirResult.IDLE;
        }

        ensureCookingPlan();
        if (!cookingPlan.valid()) {
            blockProcessing();
            return StirResult.DENIED;
        }

        this.animating = true;
        this.stirAnimationTicks = STIR_ANIMATION_TICKS;
        this.seed = System.currentTimeMillis();

        if (onStirFryCallback != null && player != null) {
            onStirFryCallback.accept(player, this);
        }
        if (stage == PotStage.IDLE) beginCooking();
        if (stirFryCount < cookingPlan.workRequired()) stirFryCount++;

        element.refreshPackets();
        element.playStirFryAnimation();
        blockEntity.world.blockEntityChanged(blockEntity.pos);
        if (tool != null) new PotShovelHitEvent.Post(actor, stirLoc, tool).callEvent();
        return StirResult.OK;
    }

    private void ensureCookingPlan() {
        if (cookingPlan == null) {
            cookingPlan = FoodRecipeRegistry.instance().planFlex(ApplianceType.POT,
                    ingredients.stream().map(Item::id).toList(), null, Math.max(1, behavior.stirFryCount), ((World) blockEntity.world.world().platformWorld()).getSeed());
            // 旧档已翻炒的批次仍沿用原厨具默认阈值。
            if (stage == PotStage.COOKING && currentTick <= 0) {
                // Old saves without any stored plan used the block's stir count.
                cookingPlan = new CookingPlan(cookingPlan.valid(), cookingPlan.matched(), cookingPlan.recipeId(),
                        Math.max(1, behavior.stirFryCount), cookingPlan.ingredientCount(), cookingPlan.carrier(),
                        cookingPlan.outputs(), cookingPlan.choppingValues());
            }
        }
    }

    private void blockProcessing() {
        if (processingBlocked) return;
        processingBlocked = true;
        animating = false;
        stirAnimationTicks = 0;
        java.util.logging.Logger.getLogger(PotController.class.getName()).warning(
                "炒锅配方快照无效或产物不可用，保留原料并暂停：" + blockEntity.pos);
        blockEntity.world.blockEntityChanged(blockEntity.pos);
    }

    private void completeCooking() {
        ensureCookingPlan();
        if (!cookingPlan.valid()) {
            blockProcessing();
            return;
        }
        boolean success = cookingPlan.matched() && stirFryCount >= cookingPlan.workRequired();
        FoodRecipeResult fr = success ? cookingPlan.buildResult().orElse(null) : null;
        if (success && fr == null) {
            blockProcessing();
            return;
        }

        Item failed;
        try {
            failed = fr == null ? InventoryUtils.createOrEmpty(behavior.failedResultItem) : Item.empty();
        } catch (RuntimeException unavailableOutput) {
            blockProcessing();
            return;
        }
        if (fr == null && ItemUtils.isEmpty(failed)) {
            blockProcessing();
            return;
        }

        this.stirFryCount = 0;
        this.animating = false;
        this.stirAnimationTicks = 0;
        this.hasOil = false;

        if (fr != null) {
            result = fr.item().count(Math.min(fr.count(), fr.item().maxStackSize()));
            resultCarrier = fr.carrier();
        } else {
            result = failed.count(1);
            resultCarrier = result.isEmpty() ? null : behavior.failedResultCarrier;
        }
        stage = PotStage.DONE;
        currentTick = behavior.cookDoneTime;
        result = KitchenExtension.active().prepared(this, result);
        cookingPlan = null;
        cookedIngredientCount = ingredients.size();
        cookedDishCount = result.isEmpty() ? 0 : result.count();

        updateBlockState();
        blockEntity.updateConstantRenderers();
        element.refreshPackets();
        blockEntity.world.blockEntityChanged(blockEntity.pos);
    }


    // 返回是否真的收下 一键投料据此决定扣不扣背包 拒收还扣就是凭空销毁材料
    public boolean addIngredient(Item item, boolean hasHeatSource, Player player) {
        if (KitchenExtension.active().guarded(this, KitchenExtension.Mutation.ADD)) return false;
        if (!ApplianceFoodRegistry.instance().isAllowed(ApplianceType.POT, item.id())) {
            return false;
        }
        if (stage != PotStage.IDLE || processingBlocked || !hasOil || ingredients.size() >= MAX_INGREDIENTS) {
            return false;
        }
        stirFryCount = 0;
        cookingPlan = null;
        processingBlocked = false;
        int index = ingredients.size();
        ingredients.add(item);
        element.refreshSlotPacket(index);
        refreshDynamicElement((el, p) -> el.showIndex(p, index));
        blockEntity.world.blockEntityChanged(blockEntity.pos);
        return true;
    }

    public Item extractItem(Player player) {
        if (KitchenExtension.active().guarded(this, KitchenExtension.Mutation.TAKE)) return Item.empty();
        if (stage == PotStage.DONE || stage == PotStage.BURNT || stage == PotStage.COOKING && !processingBlocked
                || animating || ingredients.isEmpty()) return null;
        if (processingBlocked) {
            stage = PotStage.IDLE;
            currentTick = hasOil ? PREPARATION_TICKS : 0;
        }
        if (this.hasOil && player != null) {
            org.bukkit.entity.Player bukkitPlayer = (org.bukkit.entity.Player) player.platformPlayer();
            double health = bukkitPlayer.getHealth() + bukkitPlayer.getAbsorptionAmount();
            player.damage(2, DAMAGE_GENERIC, null);
            if (bukkitPlayer.getHealth() + bukkitPlayer.getAbsorptionAmount() < health) {
                KaleidoscopeAdvancements.recordEvent(player, "hurt_when_takeout_from_pot");
            }
        }
        stirFryCount = 0;
        cookingPlan = null;
        processingBlocked = false;
        int index = ingredients.size() - 1;
        Item extracted = ingredients.remove(index);
        element.refreshSlotPacket(index);
        refreshDynamicElement((el, p) -> el.hideIndex(p, index));
        blockEntity.world.blockEntityChanged(blockEntity.pos);
        return extracted;
    }

    public void resetPot() {
        element.deactivate();
        animating = false;
        stirAnimationTicks = 0;
        cookingPlan = null;
        processingBlocked = false;
        ingredients.clear();
        hasOil = false;
        stirFryCount = 0;
        result = Item.empty();
        resultCarrier = null;
        stage = PotStage.IDLE;
        currentTick = 0;
        lastSentBrightness = -1;
        cookedIngredientCount = 0;
        cookedDishCount = 0;
        updateBlockState();
        blockEntity.updateConstantRenderers();
        element.refreshPackets();
        refreshDynamicElement(PotElement::hideAll);
        blockEntity.world.blockEntityChanged(blockEntity.pos);
        KitchenExtension.active().reset(this);
    }

    // 盛出后按剩余份数等比例回收食材 无论食材有没有跟着减都必须落盘
    // 只在 changed 时标脏会漏掉部分取出 区块卸载后成品数回滚可无限盛
    private void syncIngredientsToResult() {
        if (result.isEmpty()) {
            resetPot();
            return;
        }
        int remainingDishes = result.count();
        int target = cookedDishCount <= 0 ? ingredients.size()
                : Math.round((float) cookedIngredientCount * remainingDishes / cookedDishCount);

        boolean changed = false;
        while (ingredients.size() > target && !ingredients.isEmpty()) {
            final int idx = ingredients.size() - 1;
            ingredients.remove(idx);
            refreshDynamicElement((el, p) -> el.hideIndex(p, idx));
            changed = true;
        }
        if (changed) {
            element.refreshPackets();
        }
        blockEntity.world.blockEntityChanged(blockEntity.pos);
    }

    public void setHasOil(boolean hasOil) {
        if (this.hasOil != hasOil) {
            this.hasOil = hasOil;
            if (stage == PotStage.IDLE) currentTick = hasOil ? PREPARATION_TICKS : 0;
            updateBlockState();
            blockEntity.world.blockEntityChanged(blockEntity.pos);
        }
    }

    private boolean hasHeatBelow() {
        Object level = blockEntity.world.world().minecraftWorld();
        Object belowPos = LocationUtils.below(LocationUtils.toBlockPos(blockEntity.pos));
        return HeatSourceUtils.isHeatSource(level, belowPos);
    }

    private void updateBlockState() {
        var hasOilProperty = behavior.getHasOilProperty();
        if (hasOilProperty == null) return;
        ImmutableBlockState state = blockEntity.blockState;
        ImmutableBlockState newState = BlockStates.with(state, hasOilProperty, hasOil);
        var hasBaseProperty = behavior.getHasBaseProperty();
        if (hasBaseProperty != null) {
            newState = BlockStates.with(
                    newState,
                    hasBaseProperty,
                    BlockStates.value(state, hasBaseProperty, hasBaseProperty.defaultValue())
            );
        }
        var facingProperty = behavior.getFacingProperty();
        if (facingProperty != null) {
            newState = BlockStates.with(
                    newState,
                    facingProperty,
                    BlockStates.value(state, facingProperty, facingProperty.defaultValue())
            );
        }
        BlockStates.sync(blockEntity, newState);
    }

    private void dropCharcoal() {
        DropUtils.dropAtCenter(blockEntity, InventoryUtils.createOrEmpty(ItemKeys.CHARCOAL)
                .count(ThreadLocalRandom.current().nextInt(1, 4)));
    }

    private void playCookingSound() {
        float volume = 0.5f + ThreadLocalRandom.current().nextFloat() * 0.5f;
        float pitch = 0.8f + ThreadLocalRandom.current().nextFloat() * 0.5f;
        blockEntity.world.world().playSound(Vec3d.atCenterOf(blockEntity.pos), SOUND_FIRE_AMBIENT, volume, pitch, SoundSource.BLOCK);
    }

    public PotStage stage() {
        return stage;
    }

    public boolean hasOil() {
        return hasOil;
    }

    // 可盛出的份数
    // null 表示空手就能取
    public Key resultCarrier() {
        return resultCarrier;
    }

    public int resultCount() {
        return result.isEmpty() ? 0 : result.count();
    }

    // 只看不扣 供调用方在发可取消事件前预览
    public Item peekResult() {
        return result.isEmpty() ? Item.empty() : KitchenExtension.active().serve(this, result.copyWithCount(1));
    }

    // 盛出后统一扣份数并落盘 别把 result 暴露出去让调用方自己改
    public void consumeResult(int amount) {
        if (amount <= 0 || result.isEmpty()) {
            return;
        }
        result.shrink(Math.min(amount, result.count()));
        syncIngredientsToResult();
    }

    public boolean isAnimating() { return animating; }
    public boolean isProcessingBlocked() { return processingBlocked; }

    public List<Item> ingredients() {
        return ingredientsView;
    }

    public long seed() {
        return seed;
    }

    public int currentTick() {
        return currentTick;
    }

    public int burntToCharcoalTime() {
        return behavior.burntToCharcoalTime;
    }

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
        element.deactivate();
        animating = false;
        stirAnimationTicks = 0;
        var drops = new ArrayList<>(ingredients);
        KitchenExtension.active().beforeDrop(this, drops);
        ingredients.clear();
        result = Item.empty();
        drops.forEach(item -> DropUtils.dropOnRemove(blockEntity, item));
        super.onRemove();
    }

    @Override
    public void onUnload() {
        element.deactivate();
        super.onUnload();
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        CompoundTag data = new CompoundTag();
        data.putInt(K_DATA_VERSION, VersionHelper.WORLD_VERSION);
        data.putLong(K_SEED, seed);
        data.putBoolean(K_HAS_OIL, hasOil);
        data.putInt(K_STIR_FRY_COUNT, stirFryCount);
        data.putInt(K_COOKING_STATUS, stage.ordinal());
        data.putInt(K_CURRENT_TICK, currentTick);
        data.putInt(K_STIR_ANIMATION_TICKS, stirAnimationTicks);
        data.putBoolean(K_PROCESSING_BLOCKED, processingBlocked);
        if (cookingPlan != null) data.put(K_PROCESSING_PLAN, cookingPlan.save());
        data.put(K_INGREDIENTS, BlockEntityNbt.saveItems(ingredients));
        // 继续使用列表格式以兼容旧存档中的多成品数据
        data.put(K_RESULTS, BlockEntityNbt.saveItems(result.isEmpty() ? List.of() : List.of(result)));
        if (resultCarrier != null) {
            data.putString(K_CARRIER, resultCarrier.asString());
        }
        data.putInt(K_COOKED_ING, cookedIngredientCount);
        data.putInt(K_COOKED_DISH, cookedDishCount);
        tag.put(DATA_KEY, data);
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        if (KitchenExtension.active().guarded(this, KitchenExtension.Mutation.LOAD)) return;
        CompoundTag data = tag.getCompound(DATA_KEY);
        if (data == null) return;

        int dataVersion = data.getInt(K_DATA_VERSION, Config.itemDataFixerUpperFallbackVersion());
        BlockEntityNbt.loadItems(data, K_INGREDIENTS, dataVersion, ingredients);
        List<Item> loadedResults = new ArrayList<>(1);
        BlockEntityNbt.loadItems(data, K_RESULTS, dataVersion, loadedResults);
        result = loadedResults.isEmpty() ? Item.empty() : loadedResults.get(0);
        String carrier = data.getString(K_CARRIER, null);
        resultCarrier = carrier == null || carrier.isEmpty() ? null : Key.of(carrier);

        seed = data.getLong(K_SEED, System.currentTimeMillis());
        hasOil = data.getBoolean(K_HAS_OIL, false);
        stirFryCount = data.getInt(K_STIR_FRY_COUNT, 0);
        stage = PotStage.fromOrdinal(data.getInt(K_COOKING_STATUS, 0));
        currentTick = data.getInt(K_CURRENT_TICK, 0);
        if (stage == PotStage.IDLE && hasOil && currentTick <= 0) currentTick = PREPARATION_TICKS;
        stirAnimationTicks = stage == PotStage.COOKING
                ? Math.max(0, Math.min(STIR_ANIMATION_TICKS, data.getInt(K_STIR_ANIMATION_TICKS, 0))) : 0;
        animating = stirAnimationTicks > 0;
        processingBlocked = data.getBoolean(K_PROCESSING_BLOCKED, false);
        cookingPlan = data.containsKey(K_PROCESSING_PLAN) ? CookingPlan.load(data.getCompound(K_PROCESSING_PLAN)) : null;
        cookedIngredientCount = data.getInt(K_COOKED_ING, ingredients.size());
        cookedDishCount = data.getInt(K_COOKED_DISH, 0);
        element.refreshPackets();
    }
}
