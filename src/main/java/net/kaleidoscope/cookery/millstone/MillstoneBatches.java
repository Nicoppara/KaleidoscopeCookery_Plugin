package net.kaleidoscope.cookery.millstone;

import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.libraries.nbt.ListTag;
import net.momirealms.craftengine.libraries.nbt.Tag;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.function.Consumer;

final class MillstoneBatches {
    static final int POSITIONS = 8;
    static final int PER_POSITION = 8;
    static final int CAPACITY = POSITIONS * PER_POSITION;
    static final Item[] EMPTY_VIEW = new Item[POSITIONS];

    private final ArrayDeque<Batch> batches = new ArrayDeque<>();
    private int occupied;
    private Item[] views = EMPTY_VIEW;

    Batch first() { return batches.peekFirst(); }

    Item[] views() { return views; }

    int offer(Item item, MillstoneRecipes.Recipe recipe, boolean grinding) {
        Batch tail = batches.peekLast();
        boolean merge = tail != null && (!grinding || tail != batches.peekFirst()) && tail.sample.isSimilar(item);
        int free = (POSITIONS - occupied) * PER_POSITION;
        if (merge) free += tail.positions() * PER_POSITION - tail.count;
        int taken = Math.min(item.count(), free);
        if (taken <= 0) return 0;
        if (merge) {
            int previous = tail.positions();
            tail.count += taken;
            int extra = tail.positions() - previous;
            if (extra != 0) {
                extend(tail.sample, extra);
            }
        } else {
            Item result = Item.byId(recipe.output());
            if (result == null || result.isEmpty()) return 0;
            add(new Batch(item.copyWithCount(1), taken, result, recipe.count(), recipe.steps()));
        }
        return taken;
    }

    private void add(Batch batch) {
        batches.addLast(batch);
        extend(batch.sample, batch.positions());
    }

    private void extend(Item item, int count) {
        Item[] next = views.clone();
        Arrays.fill(next, occupied, occupied + count, item);
        occupied += count;
        views = next;
    }

    void finish() {
        Batch batch = batches.removeFirst();
        int freed = batch.positions();
        occupied -= freed;
        Item[] next = occupied == 0 ? EMPTY_VIEW : new Item[POSITIONS];
        if (occupied != 0) System.arraycopy(views, freed, next, 0, occupied);
        views = next;
    }

    void drain(Consumer<Item> destination) {
        for (Batch batch : batches) {
            for (int count = batch.count; count > 0; count -= batch.sample.maxStackSize()) {
                destination.accept(batch.sample.copyWithCount(Math.min(count, batch.sample.maxStackSize())));
            }
        }
        batches.clear();
        views = EMPTY_VIEW;
        occupied = 0;
    }

    ListTag save() {
        var list = new ListTag();
        for (Batch batch : batches) {
            var tag = new CompoundTag();
            tag.put("input", batch.inputTag());
            tag.putInt("count", batch.count);
            tag.put("result", batch.outputTag());
            tag.putInt("units", batch.units);
            tag.putInt("steps", batch.steps);
            list.add(tag);
        }
        return list;
    }

    void load(ListTag list, int version) {
        for (var element : list) {
            if (!(element instanceof CompoundTag tag) || occupied == POSITIONS) break;
            restore(MillstoneController.item(tag, "input", version), tag.getInt("count", 0),
                    MillstoneController.item(tag, "result", version), tag.getInt("units", 1),
                    tag.getInt("steps", MillstoneTrack.STEPS));
        }
    }

    void restore(Item sample, int count, Item result, int units, int steps) {
        int capped = Math.min(count, (POSITIONS - occupied) * PER_POSITION);
        if (!sample.isEmpty() && !result.isEmpty() && capped > 0) {
            add(new Batch(sample.count() == 1 ? sample : sample.copyWithCount(1), capped, result,
                    Math.clamp(units, 1, 64), Math.clamp(steps, MillstoneTrack.STEPS, MillstoneTrack.STEPS * 16)));
        }
    }

    static final class Batch {
        final Item sample;
        final Item result;
        final int units;
        final int steps;
        int count;
        Object particle;
        private Tag inputTag, outputTag;

        // 样品与成品模板均不会原地改动，保存进度时复用物品标签
        private Tag inputTag() {
            if (inputTag == null) inputTag = sample.toNBT();
            return inputTag;
        }

        Tag cachedOutputTag() {
            return outputTag;
        }

        private Tag outputTag() {
            if (outputTag == null) outputTag = result.toNBT();
            return outputTag;
        }

        private Batch(Item sample, int count, Item result, int units, int steps) {
            this.sample = sample;
            this.count = count;
            this.result = result;
            this.units = units;
            this.steps = steps;
        }

        private int positions() { return Math.ceilDiv(count, PER_POSITION); }
    }
}
