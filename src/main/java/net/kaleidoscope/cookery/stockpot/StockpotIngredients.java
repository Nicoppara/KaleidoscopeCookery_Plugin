package net.kaleidoscope.cookery.stockpot;

import net.kaleidoscope.cookery.recipe.CookingRecipe;
import net.kaleidoscope.cookery.wok.render.ItemDisplayPackets;
import net.kaleidoscope.cookery.wok.render.ItemDisplaySet;
import net.kaleidoscope.cookery.wok.render.TrackedPlayers;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.WorldPosition;
import org.joml.Quaternionf;

import java.util.Arrays;
import java.util.List;

final class StockpotIngredients implements BlockEntityElement {
    private static final int SLOTS = CookingRecipe.MAX_PORTIONS;
    private static final int FALL_TICKS = 4;
    private static final Quaternionf[] ANGLES = new Quaternionf[SLOTS];

    static {
        for (int slot = 0; slot < SLOTS; slot++) {
            ANGLES[slot] = new Quaternionf().rotateY(slot * 1.17f).rotateX((float) (-Math.PI / 2));
        }
    }

    private final BlockEntity entity;
    private volatile ItemDisplaySet view;
    private final Item[] rendered = new Item[SLOTS];
    private final Object[] spawn = new Object[SLOTS];
    private final Object[] landing = new Object[SLOTS];
    private final float fromX;
    private final float fromZ;
    private int pending;
    private int next;
    // 一格对应未来一个 tick，合并同一 tick 落下的食材反馈
    private int splashes;
    private boolean visible;

    StockpotIngredients(BlockEntity entity, Direction facing) {
        this.entity = entity;
        fromX = facing.stepX() * .32f;
        fromZ = facing.stepZ() * .32f;
    }

    void reveal(List<Item> ingredients) {
        visible = true;
        refresh(ingredients);
    }

    void conceal() {
        visible = false;
        if (view == null) {
            return;
        }
        for (int i = 0; i < SLOTS; i++) {
            if (rendered[i] != null) {
                view.clear(i);
            }
        }
        Arrays.fill(rendered, null);
        pending = next = splashes = 0;
        flush();
    }

    void refresh(List<Item> ingredients) {
        if (!visible) {
            return;
        }
        boolean changed = false;
        for (int i = 0; i < SLOTS; i++) {
            Item item = i < ingredients.size() ? ingredients.get(i) : null;
            if (item == rendered[i]) {
                continue;
            }
            pending &= ~(1 << i);
            next &= ~(1 << i);
            rendered[i] = item;
            if (item == null) {
                view.clear(i);
            } else {
                prepare(i);
                view.setPackets(i, spawn[i], full(i, item, 0, 0, 0));
            }
            changed = true;
        }
        if (changed) {
            flush();
        }
    }

    void add(int slot, Item item) {
        prepare(slot);
        rendered[slot] = item;
        view.setPackets(slot, spawn[slot], full(slot, item, fromX, .40f, fromZ));
        pending |= 1 << slot;
        flush();
    }

    boolean active() {
        return (pending | next | splashes) != 0;
    }

    boolean advance() {
        boolean splash = (splashes & 1) != 0;
        splashes >>>= 1;
        int due = next;
        next = pending;
        pending = 0;
        if (due != 0) {
            for (int bits = due; bits != 0; bits &= bits - 1) {
                int slot = Integer.numberOfTrailingZeros(bits);
                view.updateMetadata(slot, full(slot, rendered[slot], 0, 0, 0), landing[slot]);
            }
            splashes |= 1 << (FALL_TICKS - 1);
            flush();
        }
        return splash;
    }

    private void prepare(int slot) {
        if (view == null) {
            view = new ItemDisplaySet(SLOTS);
        }
        if (spawn[slot] != null) {
            return;
        }
        var pos = entity.pos;
        double x = pos.x() + .5 + (slot % 3 - 1) * .17;
        double z = pos.z() + .5 + (slot / 3 - 1) * .17;
        var location = new WorldPosition(null, x, pos.y() + .429 + .004 * (slot % 3), z);
        spawn[slot] = ItemDisplayPackets.at(location).spawn(view.id(slot), view.uuid(slot));
        landing[slot] = ItemDisplayPackets.builder().translation(0, 0, 0)
                .interpolation(FALL_TICKS, 0).meta(view.id(slot));
    }

    private Object full(int slot, Item item, float x, float y, float z) {
        return ItemDisplayPackets.builder().item(item).itemTransform((byte) 8).scale(.39f)
                .leftRotation(ANGLES[slot]).translation(x, y, z).meta(view.id(slot));
    }

    private void flush() {
        TrackedPlayers.forEach(entity, view::update);
    }

    @Override
    public void show(Player player) {
        var current = view;
        if (current != null) {
            current.show(player);
        }
    }

    @Override
    public void update(Player player) {
        var current = view;
        if (current != null) {
            current.update(player);
        }
    }

    @Override
    public void hide(Player player) {
        var current = view;
        if (current != null) {
            current.hide(player);
        }
    }
}
