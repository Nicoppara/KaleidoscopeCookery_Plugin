package net.kaleidoscope.cookery.chopping;

import net.kaleidoscope.cookery.chopping.ChoppingAssets.Slice;
import net.kaleidoscope.cookery.item.ItemDrops;
import net.kaleidoscope.cookery.render.CookeryEffect;
import net.kaleidoscope.cookery.render.TrackedPlayers;
import net.kaleidoscope.cookery.render.packet.ItemDisplayPackets;
import net.kaleidoscope.cookery.render.packet.ItemDisplaySet;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.block.entity.tick.SleepingBlockEntityTicker;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class ChoppingController extends BlockEntityController implements BlockEntityElement {
    private static final CookeryEffect CHOP = new CookeryEffect("minecraft:block.wood.hit", .68f, 1.24f, CookeryEffect.Particles.INSTANCE.crit(), 2, .035f, .24);
    private static final int FINAL_CUT = 3;
    private static final int PIECES = 3;
    private static final int SETTLE_TICKS = 2;
    private static final int CLICK_INTERVAL = 4;
    private static final float BOARD_TOP = .125f;
    private static final float FLAT_SCALE = .65f;
    private static final float PUMPKIN_SCALE = .52f;
    private static final float HALF_GAP = .018f;
    private static final float IMPACT_SHIFT = .026f;
    private static final float IMPACT_LIFT = .038f;
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    private final ChoppingAssets assets;
    private final ItemDisplaySet display;
    private final WorldPosition anchor;
    private final Quaternionf upright;
    private final Quaternionf flat;
    private final float rightX;
    private final float rightZ;
    private final Object[] spawn = new Object[PIECES];
    private final SleepingBlockEntityTicker<ChoppingController> ticker =
            new SleepingBlockEntityTicker<>((world, pos, state, controller) -> controller.advanceMotion());
    private Item ingredient = Item.empty();
    private CompoundTag ingredientTag;
    private ChoppingAssets.Food food;
    private int cuts;
    private int motionTicks;
    private List<Player> settlingViewers;
    private int lastCut = Integer.MIN_VALUE;

    ChoppingController(BlockEntity entity, ChoppingAssets assets, Direction facing) {
        super(entity);
        display = new ItemDisplaySet(entity, PIECES);
        this.assets = assets;
        ticker.sleep();
        float yaw = (float) Math.atan2(facing.stepX(), facing.stepZ());
        upright = new Quaternionf().rotateY(yaw);
        flat = new Quaternionf(upright).rotateX((float) (-Math.PI / 2));
        // ItemDisplay 自带半圈翻转，裁片在模型里向右对应实体局部负 X
        var right = upright.transform(new Vector3f(-1, 0, 0));
        rightX = right.x;
        rightZ = right.z;
        var pos = entity.pos;
        anchor = new WorldPosition(null, pos.x() + .5, pos.y() + BOARD_TOP, pos.z() + .5);
    }

    Location location() {
        var pos = blockEntity.pos;
        return new Location((World) blockEntity.world.world().platformWorld(), pos.x(), pos.y(), pos.z());
    }

    boolean use(Player player, Item held) {
        if (!ingredient.isEmpty()) {
            if (held.isEmpty()) {
                Item taken = ingredient;
                setIngredient(Item.empty());
                clearDisplay();
                flush();
                changed();
                player.giveItem(taken, false);
            } else if (food != null && held.id().equals(ChoppingAssets.KNIFE)) {
                int tick = Bukkit.getCurrentTick();
                if (lastCut != Integer.MIN_VALUE && tick - lastCut < CLICK_INTERVAL) {
                    return true;
                }
                lastCut = tick;
                float seam = ChoppingAssets.seam(++cuts) * scale();
                if (cuts < FINAL_CUT) {
                    showSplit(true);
                } else {
                    setIngredient(Item.empty());
                    clearDisplay();
                }
                flushCut(seam);
                changed();
            } else {
                return false;
            }
        } else {
            var next = held.isEmpty() ? null : assets.food(held.id());
            if (next == null) {
                return false;
            }
            setIngredient(held.copyWithCount(1));
            food = next;
            cuts = 0;
            lastCut = Integer.MIN_VALUE;
            if (!player.canInstabuild()) {
                held.shrink(1);
            }
            showWhole();
            flush();
            changed();
        }
        player.swingHand(HAND);
        return true;
    }

    private void showWhole() {
        var pose = pose(ingredient, 0, 0, scale()).leftRotation(rotation());
        display.setPackets(0, spawn(0), pose.meta(display.id(0)));
    }

    private void showSplit(boolean impact) {
        var frame = display.editFrame();
        if (cuts == 1 || !impact) {
            showSlice(frame, 0, Slice.LEFT, -HALF_GAP, impact ? -IMPACT_SHIFT * .4f : 0, 0, impact);
        }
        if (cuts == 1) {
            showSlice(frame, 1, Slice.RIGHT, HALF_GAP, impact ? IMPACT_SHIFT : 0, impact ? IMPACT_LIFT : 0, false);
        } else {
            showSlice(frame, 1, Slice.MIDDLE, HALF_GAP, 0, 0, impact);
            showSlice(frame, 2, Slice.END, 3 * HALF_GAP, impact ? IMPACT_SHIFT : 0, impact ? IMPACT_LIFT : 0, false);
        }
        frame.publish();
        if (impact) {
            settlingViewers = null;
            motionTicks = 2;
            ticker.wakeUp();
        }
    }

    private void showSlice(ItemDisplaySet.FrameUpdate frame, int slot, Slice slice, float separation,
                           float kick, float lift, boolean visibleBefore) {
        Item item = food.display(slice);
        // 裁过的平面贴图铺满切片模型，绕展示实体中心缩回原图宽度
        float offset = food.pumpkin() ? separation : separation + slice.center * FLAT_SCALE;
        float width = food.pumpkin() ? PUMPKIN_SCALE : slice.width * FLAT_SCALE;
        int id = display.id(slot);
        var stable = pose(item, offset, 0, width);
        Object stableDelta = visibleBefore ? stable.snapshotMeta(id) : null;
        Object stableFull = stable.leftRotation(rotation()).meta(id);
        if (kick == 0 && lift == 0) {
            frame.setPackets(slot, spawn(slot), stableFull, stableDelta);
            return;
        }
        var impact = pose(item, offset + kick, lift, width);
        Object impactDelta = visibleBefore ? impact.snapshotMeta(id) : null;
        Object settle = ItemDisplayPackets.builder()
                .interpolation(SETTLE_TICKS, 0)
                .translation(rightX * offset, height(), rightZ * offset)
                .meta(id);
        frame.setMotion(slot, spawn(slot), stableFull, stableDelta,
                impact.leftRotation(rotation()).meta(id), impactDelta, settle);
    }

    private Object spawn(int slot) {
        if (spawn[slot] == null) {
            spawn[slot] = ItemDisplayPackets.at(anchor).spawn(display.id(slot), display.uuid(slot));
        }
        return spawn[slot];
    }

    private ItemDisplayPackets pose(Item item, float offset, float lift, float width) {
        return ItemDisplayPackets.builder()
                .translation(rightX * offset, height() + lift, rightZ * offset)
                .item(item).scale(width, scale(), scale());
    }

    private Quaternionf rotation() {
        return food.pumpkin() ? upright : flat;
    }

    private float height() {
        return food.pumpkin() ? PUMPKIN_SCALE / 2 : .024f;
    }

    private void advanceMotion() {
        if (--motionTicks > 0) {
            return;
        }
        var viewers = settlingViewers;
        finishMotion();
        if (viewers != null) {
            for (Player viewer : viewers) {
                if (display.hasViewer(viewer)) {
                    display.update(viewer);
                }
            }
        }
    }

    private void finishMotion() {
        ticker.sleep();
        motionTicks = 0;
        settlingViewers = null;
        display.finishMotions();
    }

    private float scale() {
        return food.pumpkin() ? PUMPKIN_SCALE : FLAT_SCALE;
    }

    private void clearDisplay() {
        finishMotion();
        cuts = 0;
        food = null;
        display.clearThrough(PIECES);
    }

    private void flushCut(float seam) {
        List<Object> effects = null;
        for (Player viewer : TrackedPlayers.snapshot(blockEntity)) {
            if (TrackedPlayers.withinAnimationRange(blockEntity, viewer)) {
                if (effects == null) {
                    effects = new ArrayList<>(2);
                    CHOP.append(blockEntity, effects, rightX * seam, rightZ * seam);
                }
                // 只有实际收到抬起帧的观众才需要两刻后的回落
                if (display.update(viewer, effects, true)) {
                    if (settlingViewers == null) {
                        settlingViewers = new ArrayList<>();
                    }
                    settlingViewers.add(viewer);
                }
            } else {
                display.update(viewer);
            }
        }
    }

    private void flush() {
        TrackedPlayers.forEach(blockEntity, display::update);
    }

    private void setIngredient(Item next) {
        ingredient = next;
        ingredientTag = null;
    }

    private void changed() {
        blockEntity.world.blockEntityChanged(blockEntity.pos);
    }

    @Override
    public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState state) {
        return createTickerHelper(ticker);
    }

    @Override
    public boolean hasElement() {
        return true;
    }

    @Override
    public void gatherElements(Consumer<BlockEntityElement> elements) {
        elements.accept(this);
    }

    @Override
    public void show(Player player) {
        display.update(player);
    }

    @Override
    public void hide(Player player) {
        display.hide(player);
    }

    @Override
    public void update(Player player) {
        display.update(player);
    }

    @Override
    public void onUnload() {
        finishMotion();
        super.onUnload();
    }

    @Override
    public void onRemove() {
        if (!ingredient.isEmpty()) {
            var pos = blockEntity.pos;
            ItemDrops.spawn(blockEntity.world.world().minecraftWorld(), pos.x() + .5, pos.y() + .21, pos.z() + .5, ingredient);
            setIngredient(Item.empty());
            clearDisplay();
            flush();
        }
        super.onRemove();
    }

    @Override
    public void saveCustomData(CompoundTag data) {
        if (!ingredient.isEmpty()) {
            if (ingredientTag == null) ingredientTag = ingredient.toNBT();
            data.put("board_ingredient", ingredientTag);
            data.putInt("board_cuts", cuts);
            data.putInt("board_data_version", VersionHelper.WORLD_VERSION);
        }
    }

    @Override
    public void loadCustomData(CompoundTag data) {
        var saved = data.get("board_ingredient");
        if (saved == null) {
            return;
        }
        Object stack = ItemStackUtils.parseMinecraftItem(saved,
                data.getInt("board_data_version", Config.itemDataFixerUpperFallbackVersion()));
        if (stack == null) {
            return;
        }
        setIngredient(ItemStackUtils.wrap(stack));
        if (!ingredient.isEmpty()) {
            food = assets.food(ingredient.id());
            if (food != null) {
                cuts = Math.clamp(data.getInt("board_cuts", 0), 0, FINAL_CUT - 1);
                if (cuts == 0) {
                    showWhole();
                } else {
                    showSplit(false);
                }
            }
        }
    }
}
