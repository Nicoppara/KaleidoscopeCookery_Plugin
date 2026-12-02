package net.kaleidoscope.cookery.chopping;

import net.kaleidoscope.cookery.render.CookeryEffects;
import net.kaleidoscope.cookery.wok.WokDrops;
import net.kaleidoscope.cookery.wok.render.ItemDisplayPackets;
import net.kaleidoscope.cookery.wok.render.ItemDisplaySet;
import net.kaleidoscope.cookery.wok.render.TrackedPlayers;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.function.Consumer;

final class ChoppingController extends BlockEntityController implements BlockEntityElement {
    private static final int PIECES = 3;
    private static final int CUT_TICKS = 4;
    private static final float BOARD_TOP = .125f;
    private static final float[][] GAP = {{0, 0, 0}, {-.064f, .02f, .02f}, {-.073f, -.006f, .078f}};
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final Key PAPER = Key.minecraft("paper");

    private final ChoppingAssets assets;
    private final ItemDisplaySet display = new ItemDisplaySet(PIECES);
    private final WorldPosition anchor;
    private final Quaternionf upright;
    private final Quaternionf flat;
    private final float rightX;
    private final float rightZ;
    private final Object[] spawn = new Object[PIECES];
    private final Item[] pieces = new Item[PIECES];
    private Item ingredient = Item.empty();
    private ChoppingAssets.Food food;
    private int cuts;
    private int lastCut = Integer.MIN_VALUE;

    ChoppingController(BlockEntity entity, ChoppingAssets assets, Direction facing) {
        super(entity);
        this.assets = assets;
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

    boolean use(Player player) {
        Item held = player.getItemInHand(HAND);
        if (!ingredient.isEmpty()) {
            if (held.isEmpty()) {
                Item taken = ingredient;
                ingredient = Item.empty();
                clearDisplay();
                changed();
                player.giveItem(taken, false);
            } else if (food != null && held.id().equals(ChoppingAssets.KNIFE)) {
                int tick = Bukkit.getCurrentTick();
                if (cuts == 2 || lastCut != Integer.MIN_VALUE && tick - lastCut < CUT_TICKS) {
                    return true;
                }
                lastCut = tick;
                cuts++;
                updatePieces();
                CookeryEffects.CHOP.play(blockEntity);
                changed();
            } else {
                return false;
            }
        } else {
            var next = held.isEmpty() ? null : assets.food(held.id());
            if (next == null) {
                return false;
            }
            ingredient = held.copyWithCount(1);
            food = next;
            cuts = 0;
            lastCut = Integer.MIN_VALUE;
            if (!player.canInstabuild()) {
                held.shrink(1);
            }
            preparePieces();
            flush();
            changed();
        }
        player.swingHand(HAND);
        return true;
    }

    private void preparePieces() {
        for (int i = 0; i < PIECES; i++) {
            if (spawn[i] == null) {
                spawn[i] = ItemDisplayPackets.at(anchor).spawn(display.id(i), display.uuid(i));
            }
            pieces[i] = Item.byId(PAPER).itemModel(food.modelId(i));
            display.setPackets(i, spawn[i], full(i));
        }
    }

    private void updatePieces() {
        for (int i = 0; i < PIECES; i++) {
            Object delta = translation(ItemDisplayPackets.builder(), i).interpolation(CUT_TICKS, 0).meta(display.id(i));
            display.updateMetadata(i, full(i), delta);
        }
        flush();
    }

    private Object full(int piece) {
        return translation(ItemDisplayPackets.builder(), piece).item(pieces[piece])
                .itemTransform((byte) 0).scale(food.pumpkin() ? .52f : .65f)
                .leftRotation(food.pumpkin() ? upright : flat).meta(display.id(piece));
    }

    private ItemDisplayPackets translation(ItemDisplayPackets packet, int piece) {
        float offset = GAP[cuts][piece];
        if (!food.pumpkin()) {
            offset += ChoppingAssets.center(piece) * .65f;
        }
        return packet.translation(rightX * offset, food.pumpkin() ? .26f : .024f, rightZ * offset);
    }

    private void clearDisplay() {
        cuts = 0;
        food = null;
        display.clearThrough(PIECES);
        flush();
    }

    private void flush() {
        TrackedPlayers.forEach(blockEntity, display::update);
    }

    private void changed() {
        blockEntity.world.blockEntityChanged(blockEntity.pos);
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
    public void onRemove() {
        if (!ingredient.isEmpty()) {
            var pos = blockEntity.pos;
            WokDrops.spawn(blockEntity.world.world().minecraftWorld(), pos.x() + .5, pos.y() + .21, pos.z() + .5, ingredient);
            ingredient = Item.empty();
            clearDisplay();
        }
        super.onRemove();
    }

    @Override
    public void saveCustomData(CompoundTag data) {
        if (!ingredient.isEmpty()) {
            data.put("board_ingredient", ingredient.toNBT());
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
        ingredient = ItemStackUtils.wrap(stack);
        if (!ingredient.isEmpty()) {
            food = assets.food(ingredient.id());
            if (food != null) {
                cuts = Math.clamp(data.getInt("board_cuts", 0), 0, 2);
                preparePieces();
            }
        }
    }
}
