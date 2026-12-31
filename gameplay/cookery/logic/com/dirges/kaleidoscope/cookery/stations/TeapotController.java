package com.dirges.kaleidoscope.cookery.stations;

import com.dirges.kaleidoscope.runtime.compat.CraftEnginePackets;
import com.dirges.kaleidoscope.cookery.messages.MessageKeys;
import com.dirges.kaleidoscope.cookery.world.BlockEntityNbt;
import com.dirges.kaleidoscope.cookery.world.BlockStates;
import com.dirges.kaleidoscope.cookery.stations.tea.TeapotBehavior;
import com.dirges.kaleidoscope.cookery.stations.display.PacketBundles;
import com.dirges.kaleidoscope.cookery.stations.display.Particles;
import com.dirges.kaleidoscope.cookery.stations.display.TrackedPlayers;
import com.dirges.kaleidoscope.cookery.ingredients.ItemKeys;
import com.dirges.kaleidoscope.cookery.cooking.FoodRecipeRegistry;
import com.dirges.kaleidoscope.cookery.stations.tea.TeapotLiquid;
import com.dirges.kaleidoscope.cookery.cooking.CookingPlan;
import com.dirges.kaleidoscope.cookery.cooking.FoodRecipeResult;
import com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import com.dirges.kaleidoscope.cookery.interaction.DropUtils;
import com.dirges.kaleidoscope.cookery.world.HeatSourceUtils;
import com.dirges.kaleidoscope.cookery.interaction.InventoryUtils;
import com.dirges.kaleidoscope.cookery.messages.Localization;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.sound.SoundSource;
import net.momirealms.craftengine.core.util.AdventureHelper;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.ItemUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.libraries.adventure.text.Component;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.libraries.nbt.Tag;
import net.momirealms.craftengine.core.plugin.config.Config;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

public final class TeapotController extends BlockEntityController implements KitchenInlet.Target {
    private KitchenInlet inputPort;
    @Override public Object inlet(){
        if(inputPort==null)inputPort=new KitchenInlet(this);
        return inputPort.handle;
    }
    @Override public boolean insertHopper(Item item){return addIngredient(null,item);}

    public static final int PUT_INGREDIENT = 0;
    public static final int PROCESSING = 1;
    public static final int FINISHED = 2;

    private static final String DATA_KEY = "kaleidoscopecookery:teapot";
    private static final String K_STATUS = "status";
    private static final String K_CURRENT_TICK = "current_tick";
    private static final String K_FLUID = "fluid";
    private static final String K_INPUT = "input";
    private static final String K_RESULT = "result";
    private static final String K_SERVINGS = "servings";
    private static final String K_PLAN = "cooking_plan";
    private static final String K_BLOCKED = "completion_blocked";
    private static final int INGREDIENT_TIME = 200;
    private static final int CHECK_INTERVAL = 23;
    // 热源判定要读相邻方块状态 缓存周期
    private static final int HEAT_CHECK_INTERVAL = 20;
    private static final int FINISH_INTERVAL = 11;
    private static final int ANIM_INTERVAL = 3;
    private static final float LID_RISE = 0.5f;
    private static final float BODY_RISE = 0.25f;
    private static final Key CRACKLE = Key.of("minecraft:block.fire.extinguish");
    private static final Key BUCKET_EMPTY = Key.of("minecraft:item.bucket.empty");
    private static final Key BUCKET_EMPTY_LAVA = Key.of("minecraft:item.bucket.empty_lava");
    private static final Key[] TEAPOT_SOUNDS = {
            Key.of("kaleidoscopecookery:teapot_0"),
            Key.of("kaleidoscopecookery:teapot_1"),
            Key.of("kaleidoscopecookery:teapot_2"),
            Key.of("kaleidoscopecookery:teapot_3"),
            Key.of("kaleidoscopecookery:teapot_4"),
    };

    private final TeapotBehavior behavior;
    private final TeapotElement element;

    private int status = PUT_INGREDIENT;
    private Key fluid;
    private Item input = Item.empty();
    private Item result = Item.empty();
    private int servings;
    private int currentTick = -1;
    private CookingPlan cookingPlan;
    private boolean completionBlocked;
    private boolean progressDirty;
    private int dirtyTick;

    private boolean boilFlip;
    private int animTick;
    private boolean heatedCache;
    private boolean heatCacheInitialized;
    private boolean textShown;
    private boolean creativeBreak;
    private boolean pickedUp;

    public void markCreativeBreak() {
        this.creativeBreak = true;
    }

    public TeapotController(BlockEntity blockEntity, TeapotBehavior behavior) {
        super(blockEntity);
        this.behavior = behavior;
        this.dirtyTick = Math.floorMod(blockEntity.pos.x() * 31 + blockEntity.pos.z(), 20);
        this.element = new TeapotElement(this);
    }

    public BlockPos getPos() {
        return blockEntity.pos;
    }

    public CEWorld getWorld() {
        return blockEntity.world;
    }

    public float facingYaw() {
        var facingProperty = behavior.getFacingProperty();
        Direction d = BlockStates.value(blockEntity.blockState, facingProperty, facingProperty.defaultValue());
        return switch (d) {
            case SOUTH -> 0f;
            case EAST -> 90f;
            case WEST -> -90f;
            default -> 180f;
        };
    }

    void preview(KitchenPreview view) {
        if (status==FINISHED) view.add(result,servings,100);
        else view.add(input);
    }

    public int getStatus() {
        return status;
    }

    // 满液体桶倒入
    public boolean addFluidBucket(Player player, InteractionHand hand, Item bucket, Key fluidType) {
        if (status != PUT_INGREDIENT || fluid != null) {
            return false;
        }
        fluid = fluidType;
        playSound(fluidType.equals(ItemKeys.LAVA) ? BUCKET_EMPTY_LAVA : BUCKET_EMPTY, 1.0f);
        if (player!=null && !player.canInstabuild()) {
            InventoryUtils.shrinkHeld(player, bucket, 1);
            InventoryUtils.giveOrHold(player, hand, InventoryUtils.createOrEmpty(ItemKeys.BUCKET));
        }
        markChanged();
        refreshDisplay();
        return true;
    }

    // 空桶取出液体
    public boolean drainToBucket(Player player, InteractionHand hand, Item emptyBucket) {
        if (status != PUT_INGREDIENT || fluid == null || !input.isEmpty()) {
            return false;
        }
        Key back;
        if (fluid.equals(ItemKeys.WATER)) {
            back = ItemKeys.WATER_BUCKET;
        } else if (fluid.equals(Key.of("minecraft:milk"))) {
            back = Key.of("minecraft:milk_bucket");
        } else if (fluid.equals(ItemKeys.LAVA)) {
            back = ItemKeys.LAVA_BUCKET;
        } else {
            return false;
        }
        fluid = null;
        currentTick = -1;
        cookingPlan = null;
        completionBlocked = false;
        if (!player.canInstabuild()) {
            InventoryUtils.shrinkHeld(player, emptyBucket, 1);
            InventoryUtils.giveOrHold(player, hand, InventoryUtils.createOrEmpty(back));
        }
        markChanged();
        refreshDisplay();
        return true;
    }

    @Override public boolean acceptsHopper(Item held) {
        if(status != PUT_INGREDIENT || fluid == null || !input.isEmpty()) return false;
        var plan = planTea(held);
        return plan.valid() && plan.matched();
    }

    private static final Key MYSTERY_TEA = Key.of("kaleidoscopecookery:mystery_tea");

    private CookingPlan planTea(Item held) {
        var recipes = FoodRecipeRegistry.instance();
        var normal = recipes.planTeapot(fluid, held.id());
        if (!normal.valid() || normal.matched() || !fluid.equals(Key.of("minecraft:water"))) return normal;
        if (!(held.platformItem() instanceof org.bukkit.inventory.ItemStack stack)) return normal;
        boolean food = stack.getType().isEdible() || (stack.hasItemMeta() && stack.getItemMeta().hasFood());
        if (!food) return normal;
        return new CookingPlan(true, true, MYSTERY_TEA, 2400, 1, null,
                java.util.List.of(new CookingPlan.Output(MYSTERY_TEA, 1, java.util.List.of(), null)), java.util.List.of());
    }

    public boolean addIngredient(Player player, Item held) {
        if (status != PUT_INGREDIENT || fluid == null || !input.isEmpty()) {
            return false;
        }
        CookingPlan plan = planTea(held);
        if (!plan.valid() || !plan.matched()) {
            return false;
        }
        // 模糊配方 放多少算多少 上限为配方要求量 产量随后按比例
        int added = Math.min(held.count(), Math.max(1, plan.ingredientCount()));
        input = held.copyWithCount(added);
        cookingPlan = plan;
        completionBlocked = false;
        currentTick = INGREDIENT_TIME;
        if (player!=null) InventoryUtils.shrinkHeld(player, held, added);
        markChanged();
        refreshDisplay();
        return true;
    }

    public boolean removeIngredient(Player player, InteractionHand hand) {
        if (status != PUT_INGREDIENT || input.isEmpty()) {
            return false;
        }
        InventoryUtils.giveOrHold(player, hand, input.copy());
        input = Item.empty();
        currentTick = -1;
        cookingPlan = null;
        completionBlocked = false;
        progressDirty = false;
        markChanged();
        refreshDisplay();
        return true;
    }

    // 空手取走整壶
    public boolean takeTeapot(Player player, InteractionHand hand) {
        if (status == PROCESSING) {
            return false;
        }
        Item teapot = buildDroppedTeapot();
        if (ItemUtils.isEmpty(teapot)) {
            return false;
        }
        if (!input.isEmpty()) {
            DropUtils.dropAtCenter(blockEntity, input);
            input = Item.empty();
        }
        pickedUp = true;
        InventoryUtils.giveOrHold(player, hand, teapot);
        removeBlock();
        return true;
    }

    private void removeBlock() {
        World world = (World) blockEntity.world.world().platformWorld();
        Block block = world.getBlockAt(blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z());
        CraftEngineBlocks.remove(block);
    }

    @Override
    public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState blockState) {
        return createTickerHelper((w, pos, state, controller) -> tick());
    }

    private void tick() {
        if ((status == PUT_INGREDIENT || status == PROCESSING) && !input.isEmpty()
                && cookingPlan == null && (status == PUT_INGREDIENT || result.isEmpty())) {
            cookingPlan = planTea(input);
            if (status == PROCESSING) cookingPlan = cookingPlan.withWorkRequired(Math.max(1, currentTick));
            markChanged();
        }
        if (++dirtyTick >= 20) {
            dirtyTick = 0;
            flushProgress();
        }
        long gameTime = ((World) blockEntity.world.world().platformWorld()).getGameTime();
        // 热源判定要读相邻方块状态 缓存 20 tick
        if (!heatCacheInitialized || Math.floorMod(gameTime + posStagger(), HEAT_CHECK_INTERVAL) == 0) {
            heatedCache = heated();
            heatCacheInitialized = true;
        }
        boolean heated = heatedCache;

        if (heated && fluid != null && Math.floorMod(gameTime + posStagger(), behavior.particleInterval) == 0) {
            emitSteam(behavior.particleCount);
        }

        if (status == PUT_INGREDIENT || status == PROCESSING) {
            if (fluid == null || !heated) {
                flushProgress();
                return;
            }
            if (Math.floorMod(gameTime + posStagger(), CHECK_INTERVAL) == 0) onProcessingEffects();
            if (status == PUT_INGREDIENT) {
                tickPutIngredient();
            } else {
                tickProcessing();
            }
            return;
        }

        if (status == FINISHED) {
            driveBoiling(heated);
            if (heated && Math.floorMod(gameTime + posStagger(), FINISH_INTERVAL) == 0) {
                onBoilingEffects();
            }
        }
    }

    private void tickPutIngredient() {
        if (input.isEmpty() || completionBlocked) {
            return;
        }
        if (cookingPlan == null || !cookingPlan.valid() || !cookingPlan.matched()) {
            blockCompletion();
            return;
        }
        if (currentTick > 0) {
            currentTick--;
            progressDirty = true;
            if (currentTick > 0) return;
        }
        servings = MYSTERY_TEA.equals(cookingPlan.recipeId()) ? 4 : servingsFor(input.count(), cookingPlan.ingredientCount());
        currentTick = cookingPlan.workRequired();
        status = PROCESSING;
        progressDirty = false;
        markChanged();
        refreshDisplay();
    }

    private void tickProcessing() {
        if (completionBlocked) return;
        // 旧版本在 PROCESSING 开始时已经构建结果，原结果及份数继续使用。
        if ((cookingPlan != null && !cookingPlan.valid()) || (cookingPlan == null && result.isEmpty())) {
            blockCompletion();
            return;
        }
        if (currentTick > 0) {
            currentTick--;
            progressDirty = true;
            if (currentTick > 0) return;
        }
        if (result.isEmpty()) {
            Optional<FoodRecipeResult> recipeResult = cookingPlan.matched() ? cookingPlan.buildResult() : Optional.empty();
            if (recipeResult.isEmpty()) {
                blockCompletion();
                return;
            }
            FoodRecipeResult cooked = recipeResult.get();
            result = cooked.item().copyWithCount(Math.max(1, cooked.count()));
        }
        status = FINISHED;
        currentTick = -1;
        input = Item.empty();
        progressDirty = false;
        markChanged();
        refreshDisplay();
    }

    private void flushProgress() {
        if (progressDirty) {
            progressDirty = false;
            markChanged();
        }
    }

    private void blockCompletion() {
        completionBlocked = true;
        progressDirty = false;
        markChanged();
        var plugin = KaleidoscopeCookeryPlugin.instance();
        if (plugin != null) plugin.getLogger().warning("Teapot cooking paused at " + blockEntity.pos
                + ": saved recipe or result is unavailable; input retained.");
    }

    // 煮开抖动
    private void driveBoiling(boolean heated) {
        if (!heated) {
            if (animTick != 0) {
                animTick = 0;
                // 熄火复位是一次性终态 必须发给全部追踪玩家 只发视距内会让远处茶壶永远卡在抖动中位
                broadcastAll(element.lidBounceMeta(0f, ANIM_INTERVAL));
                broadcastAll(element.bodyBounceMeta(0f, ANIM_INTERVAL));
            }
            return;
        }
        if (++animTick % ANIM_INTERVAL != 0) {
            return;
        }
        boilFlip = !boilFlip;
        // 两个包合批发送 快照也只取一次 别每个包各算一遍收件人
        Object bundle = PacketBundles.of(List.of(
                element.lidBounceMeta(boilFlip ? LID_RISE : 0f, ANIM_INTERVAL),
                element.bodyBounceMeta(boilFlip ? 0f : BODY_RISE, ANIM_INTERVAL)));
        broadcast(bundle);
    }

    private void broadcast(Object packet) {
        for (Player p : TrackedPlayers.snapshotInRange(blockEntity, behavior.animChunkRadius)) {
            CraftEnginePackets.send(p, packet);
        }
    }

    private void broadcastAll(Object packet) {
        TrackedPlayers.forEach(blockEntity, p -> CraftEnginePackets.send(p, packet));
    }

    // 模糊配方产量 加入量/要求量 * 满格 整数除法向下取整 有加就最少 1 格
    private static int servingsFor(int added, int required) {
        if (required <= 0) {
            return TeapotBar.CELLS;
        }
        return Math.max(1, TeapotBar.CELLS * added / required);
    }

    private boolean heated() {
        Object level = blockEntity.world.world().minecraftWorld();
        Object belowPos = LocationUtils.below(LocationUtils.toBlockPos(blockEntity.pos));
        return HeatSourceUtils.isHeatSource(level, belowPos);
    }

    private int posStagger() {
        return blockEntity.pos.x() * 31 + blockEntity.pos.z();
    }

    private void markChanged() {
        blockEntity.world.blockEntityChanged(blockEntity.pos);
    }


    private void onProcessingEffects() {
        playSound(TEAPOT_SOUNDS[ThreadLocalRandom.current().nextInt(TEAPOT_SOUNDS.length)], 0.6f);
    }

    private void onBoilingEffects() {
        playSound(CRACKLE, 0.4f);
    }

    private void playSound(Key sound, float volume) {
        float pitch = 0.8f + ThreadLocalRandom.current().nextFloat() * 0.2f;
        blockEntity.world.world().playSound(Vec3d.atCenterOf(blockEntity.pos), sound, volume, pitch, SoundSource.BLOCK);
    }

    private void emitSteam(int count) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double x = blockEntity.pos.x() + 0.5 + (r.nextDouble() - 0.5) * 0.4;
        double y = blockEntity.pos.y() + 0.9 + r.nextDouble() / 3;
        double z = blockEntity.pos.z() + 0.5 + (r.nextDouble() - 0.5) * 0.4;
        Particles.emit(blockEntity.world, Particle.CLOUD, x, y, z, count, 0.05, 0.05, 0.05, 0.02, null);
    }


    private String statusMsg() {
        return switch (status) {
            case PROCESSING -> MessageKeys.TEAPOT_PROCESSING;
            case FINISHED -> MessageKeys.TEAPOT_FINISHED;
            default -> MessageKeys.TEAPOT_PUT;
        };
    }

    private Component statusComponent() {
        Component head = Localization.component(statusMsg());
        if (status == FINISHED) {
            return head.append(Component.newline()).append(itemComponent(result, servings));
        }
        Component line = fluidComponent();
        if (!input.isEmpty()) {
            line = line.append(Component.text(" ")).append(itemComponent(input, input.count()));
        }
        return head.append(Component.newline()).append(line);
    }

    private Component fluidComponent() {
        if (fluid == null) {
            return Localization.component("kaleidoscopecookery.message.teapot.empty");
        }
        TeapotLiquid liquid = FoodRecipeRegistry.instance().getTeapotLiquid(fluid);
        if (liquid != null && liquid.displayName() != null && !liquid.displayName().isEmpty()) {
            return Localization.component(liquid.displayName());
        }
        return Component.text(fluid.value());
    }

    private Component itemComponent(Item item, int count) {
        if (item.isEmpty()) {
            return Localization.component("kaleidoscopecookery.message.teapot.none");
        }
        Component name = item.hoverNameComponent().orElse(Component.text(item.id().value()));
        return Component.empty().append(name).append(Component.text(" x" + count));
    }

    private void initDisplay() {
        boolean visible = fluid != null || status != PUT_INGREDIENT;
        element.setText(visible ? statusComponent() : Component.empty(), visible);
        textShown = visible;
    }

    private void refreshDisplay() {
        boolean visible = fluid != null || status != PUT_INGREDIENT;
        Object data = element.setText(visible ? statusComponent() : Component.empty(), visible);
        if (blockEntity.world == null) {
            textShown = visible;
            return;
        }
        if (visible) {
            if (!textShown) {
                broadcastAll(element.textSpawnPacket());
                textShown = true;
            }
            broadcastAll(data);
        } else if (textShown) {
            broadcastAll(element.textRemovePacket());
            textShown = false;
        }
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
        if (pickedUp) {
            return;
        }
        if (!input.isEmpty()) {
            DropUtils.dropOnRemove(blockEntity, input);
        }
        if (creativeBreak) {
            return;
        }
        Item teapot = buildDroppedTeapot();
        if (!ItemUtils.isEmpty(teapot)) {
            DropUtils.dropOnRemove(blockEntity, teapot);
        }
    }

    private Item buildDroppedTeapot() {
        Key blockId = blockEntity.blockState.owner().value().id();
        Item teapot = InventoryUtils.createOrEmpty(blockId);
        if (ItemUtils.isEmpty(teapot)) {
            return teapot;
        }
        CompoundTag data = new CompoundTag();
        if (status != PROCESSING && fluid != null) {
            data.putString(K_FLUID, fluid.asString());
        }
        String barStr;
        if (status == FINISHED && !result.isEmpty()) {
            data.putInt(K_STATUS, FINISHED);
            BlockEntityNbt.putItem(data, K_RESULT, result);
            data.putInt(K_SERVINGS, servings);
            barStr = TeapotBar.build(fluid, servings);
        } else if (status != PROCESSING && fluid != null) {
            barStr = TeapotBar.build(fluid);
        } else {
            barStr = TeapotBar.build(null);
        }
        teapot.setSparrowTag(data, TeapotBar.ITEM_DATA_KEY);
        teapot.loreComponent(List.of(
                AdventureHelper.miniMessage().deserialize("<!i>" + barStr)));
        return teapot;
    }

    @Override
    public void loadCustomDataFromItem(Item item) {
        Tag tag = item.getSparrowTag(TeapotBar.ITEM_DATA_KEY);
        if (tag instanceof CompoundTag data) {
            String fluidStr = data.getString(K_FLUID);
            fluid = (fluidStr == null || fluidStr.isEmpty()) ? null : Key.of(fluidStr);
            status = data.getInt(K_STATUS, PUT_INGREDIENT);
            servings = data.getInt(K_SERVINGS, 0);
            Tag resultTag = data.get(K_RESULT);
            if (resultTag != null) {
                Object nms = ItemStackUtils.parseMinecraftItem(resultTag, Config.itemDataFixerUpperFallbackVersion());
                result = nms == null ? Item.empty() : ItemStackUtils.wrap(nms);
            }
        }
        initDisplay();
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        CompoundTag data = new CompoundTag();
        data.putInt(K_STATUS, status);
        data.putInt(K_CURRENT_TICK, currentTick);
        if (cookingPlan != null) data.put(K_PLAN, cookingPlan.save());
        data.putBoolean(K_BLOCKED, completionBlocked);
        if (fluid != null) {
            data.putString(K_FLUID, fluid.asString());
        }
        BlockEntityNbt.putItem(data, K_INPUT, input);
        BlockEntityNbt.putItem(data, K_RESULT, result);
        data.putInt(K_SERVINGS, servings);
        tag.put(DATA_KEY, data);
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        progressDirty = false;
        heatCacheInitialized = false;
        CompoundTag data = tag.getCompound(DATA_KEY);
        if (data == null) {
            return;
        }
        status = data.getInt(K_STATUS, PUT_INGREDIENT);
        currentTick = data.getInt(K_CURRENT_TICK, -1);
        cookingPlan = data.containsKey(K_PLAN) ? CookingPlan.load(data.getCompound(K_PLAN)) : null;
        completionBlocked = data.getBoolean(K_BLOCKED, false);
        String fluidStr = data.getString(K_FLUID);
        fluid = (fluidStr == null || fluidStr.isEmpty()) ? null : Key.of(fluidStr);
        servings = data.getInt(K_SERVINGS, 0);
        int version = Config.itemDataFixerUpperFallbackVersion();
        input = BlockEntityNbt.getItem(data, K_INPUT, version);
        result = BlockEntityNbt.getItem(data, K_RESULT, version);
        initDisplay();
    }
}
