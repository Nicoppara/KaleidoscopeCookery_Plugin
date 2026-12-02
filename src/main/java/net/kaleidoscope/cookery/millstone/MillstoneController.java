package net.kaleidoscope.cookery.millstone;

import net.kaleidoscope.cookery.item.ItemDrops;
import net.kaleidoscope.cookery.message.CookeryMessages;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;
import net.momirealms.craftengine.core.entity.furniture.element.FurnitureElement;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.block.Block;

import java.util.function.Consumer;

final class MillstoneController extends FurnitureController {
    private static final Key LEAD = Key.of("minecraft:lead");
    private static final Key SHEARS = Key.of("minecraft:shears");
    private static final Key CHEST = Key.of("minecraft:chest");
    private static final Key WHEAT = Key.of("minecraft:wheat");
    private static final Key FLOUR = Key.of("kaleidoscopecookery:flour");
    private static final String DATA = "kaleidoscopecookery:millstone_trial";
    private static final int CAPACITY = 8;

    private final CookeryMessages messages;
    private final MillstoneTicker ticker;
    private final MillstoneRecipes recipes;
    private final WorldPosition center;
    private final MillstoneTrack track;
    private final MillstoneVisual visual;
    private final MillstoneOutlet outlet;
    private final MillstoneHandPush handPush = new MillstoneHandPush();
    private MillstoneAnimal animal;
    private Key harnessRefund;
    private MillstoneFeed feed;
    private boolean returnChest;
    private boolean dirtyTrack = true;
    private boolean loaded = true;
    private int step;
    private int progress;
    private int animalCredit;
    private int frames;
    private int quietTicks;
    private Item input = Item.empty();
    private Item result = Item.empty();
    private int unitsPerInput;
    private int stepsRequired;
    private int pendingOutput;
    private MillstoneTrack.Pose pose;

    MillstoneController(Furniture furniture, CookeryMessages messages, MillstoneTicker ticker, MillstoneRecipes recipes) {
        super(furniture);
        this.messages = messages;
        this.ticker = ticker;
        this.recipes = recipes;
        center = furniture.position();
        track = new MillstoneTrack(center);
        pose = track.flat(0);
        visual = new MillstoneVisual(center, pose);
        outlet = new MillstoneOutlet(center);
    }

    @Override
    public void gatherElements(Consumer<FurnitureElement> consumer) {
        consumer.accept(visual);
    }

    @Override
    public InteractionResult useOnFurniture(FurnitureHitBox hitbox, InteractEntityContext context) {
        Player player = context.getPlayer();
        if (!furniture().canInteract(player)) return InteractionResult.PASS;

        Item held = context.getItem();
        InteractionHand hand = context.getHand();
        Key id = held.isEmpty() ? null : held.id();
        MillstoneAnimal selection = LEAD.equals(id) ? MillstoneAnimal.DONKEY : MillstoneAnimal.forEgg(id);
        if (selection != null && animal == null) {
            animal = selection;
            if (!refreshTrack()) {
                animal = null;
                tell(player, "millstone-blocked");
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            harnessRefund = player.canInstabuild() ? null : id;
            take(player, held, hand, 1);
            handPush.reset();
            if (hasBatch()) ticker.wake(this);
            tell(player, "millstone-worker-bound");
        } else if (CHEST.equals(id) && (animal == null || !animal.canCarryChest)) {
            tell(player, "millstone-no-feed-animal");
            return InteractionResult.SUCCESS_AND_CANCEL;
        } else if (SHEARS.equals(id) && animal != null) {
            Key refundKey = harnessRefund;
            animal = null;
            harnessRefund = null;
            animalCredit = 0;
            var previousFeed = feed;
            feed = null;
            if (previousFeed != null) {
                previousFeed.close();
                previousFeed.drain(item -> player.giveItem(item, false));
                if (returnChest) player.giveItem(Item.byId(CHEST), false);
                returnChest = false;
            }
            if (refundKey != null) player.giveItem(Item.byId(refundKey), false);
            pose = track.flat(step);
            if (hasBatch()) ticker.wake(this);
            tell(player, "millstone-unbound");
        } else if (CHEST.equals(id) && feed == null) {
            feed = new MillstoneFeed(this, messages.text((org.bukkit.entity.Player) player.platformPlayer(), "millstone-feed-title"));
            returnChest = !player.canInstabuild();
            take(player, held, hand, 1);
            tell(player, "millstone-feed-attached");
        } else if (held.isEmpty() && pendingOutput > 0) {
            ejectOutput();
            tryFeed();
        } else if (held.isEmpty() && feed != null) {
            ((org.bukkit.entity.Player) player.platformPlayer()).openInventory(feed.getInventory());
            return InteractionResult.SUCCESS_AND_CANCEL;
        } else if (held.isEmpty() && context.isSecondaryUseActive() && hasBatch()) {
            ticker.remove(this);
            player.giveItem(input, false);
            clearBatch();
        } else if (recipes.find(held) != null) {
            int taken = startBatch(held);
            if (taken == 0) {
                tell(player, animal != null && dirtyTrack ? "millstone-blocked" : "millstone-occupied");
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            take(player, held, hand, taken);
            if (animal == null) tell(player, "millstone-push");
        } else {
            return InteractionResult.PASS;
        }
        player.swingHand(hand);
        changed();
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    int startBatch(Item item) {
        if (hasBatch() || pendingOutput != 0) return 0;
        var recipe = recipes.find(item);
        if (recipe == null) return 0;
        Item output = Item.byId(recipe.output());
        if (output == null || output.isEmpty() || animal != null && !refreshTrack()) return 0;

        int take = Math.min(item.count(), CAPACITY);
        input = item.copyWithCount(take);
        result = output;
        unitsPerInput = recipe.count();
        stepsRequired = recipe.steps();
        progress = 0;
        ticker.wake(this);
        changed();
        return take;
    }

    private static void take(Player player, Item held, InteractionHand hand, int count) {
        if (!player.canInstabuild()) {
            if (held.count() == count) player.setItemInHand(hand, Item.empty());
            else held.shrink(count);
        }
    }

    boolean hasBatch() {
        return !input.isEmpty();
    }

    boolean tick() {
        if (animal != null && dirtyTrack && !refreshTrack()) {
            changed();
            return false;
        }
        int steps = animal == null ? handPush.measure(furniture(), center, pose.angle()) : animalSteps();
        if (steps == 0) {
            if (animal == null && ++quietTicks == MillstoneVisual.FRAME_TICKS) changed();
            return true;
        }
        quietTicks = 0;
        for (int i = 0; i < steps; i++) {
            int next = (step + 1) % MillstoneTrack.STEPS;
            var candidate = animal == null ? track.flat(next) : track.pose(next);
            if (animal != null && !track.canStep(pose, candidate)) {
                changed();
                return false;
            }
            step = next;
            pose = candidate;
            furniture().setUnsaved();
            if (++progress == stepsRequired) {
                pendingOutput = input.count() * unitsPerInput;
                clearBatch();
                ejectOutput();
                changed();
                // 下轮供料由调度器在迭代结束后唤醒
                return false;
            }
        }
        if (++frames % MillstoneVisual.FRAME_TICKS == 0) render(true);
        return true;
    }

    private int animalSteps() {
        animalCredit += MillstoneTrack.STEPS;
        int ticks = animal.ticksPerTurn;
        int steps = animalCredit / ticks;
        animalCredit %= ticks;
        return steps;
    }

    private void ejectOutput() {
        while (pendingOutput > 0 && !result.isEmpty()) {
            int count = Math.min(pendingOutput, result.maxStackSize());
            pendingOutput -= count;
            boolean success = false;
            try {
                success = outlet.eject(result.copyWithCount(count));
            } finally {
                if (!success) pendingOutput += count;
            }
            if (!success) break;
        }
        if (pendingOutput == 0 && !hasBatch()) result = Item.empty();
        markChanged();
    }

    private void clearBatch() {
        input = Item.empty();
        progress = 0;
        frames = 0;
        handPush.reset();
    }

    void tryFeed() {
        if (loaded && feed != null && animal != null && !hasBatch() && pendingOutput == 0) feed.supply();
    }

    void feedAvailable(MillstoneFeed source) {
        if (loaded && source == feed) ticker.deferFeed(this);
    }

    boolean trackIncludes(Block block) {
        return animal != null && block.getWorld().getUID().equals(center.world().uuid())
                && Math.abs(block.getX() + .5 - center.x) < 4 && Math.abs(block.getZ() + .5 - center.z) < 4
                && Math.abs(block.getY() - center.y) < 3;
    }

    void invalidateTrack() { dirtyTrack = true; }

    private boolean refreshTrack() {
        track.refresh();
        var current = track.pose(step);
        dirtyTrack = current == null;
        if (dirtyTrack) return false;
        pose = current;
        return true;
    }

    void markChanged() { furniture().setUnsaved(); }

    private void changed() {
        render(false);
        markChanged();
    }

    private void render(boolean moving) {
        visual.render(pose, animal, feed != null, input, moving);
    }

    private void tell(Player player, String key) {
        messages.actionBar((org.bukkit.entity.Player) player.platformPlayer(), key);
    }

    @Override
    public void onLoad() {
        loaded = true;
        visual.open();
        if (animal != null) refreshTrack();
        render(false);
        if (hasBatch()) ticker.wake(this);
        else if (pendingOutput == 0) tryFeed();
    }

    @Override
    public void preRemove(Player player) {
        loaded = false;
        if (harnessRefund != null) drop(Item.byId(harnessRefund));
        if (feed != null) {
            feed.close();
            feed.drain(this::drop);
            if (returnChest) drop(Item.byId(CHEST));
        }
        drop(input);
        if (pendingOutput > 0 && !result.isEmpty()) ejectOutput();
        onUnload();
    }

    private void drop(Item item) {
        if (item != null && !item.isEmpty()) {
            ItemDrops.spawn(center.world().minecraftWorld(), center.x, center.y + 1, center.z, item);
        }
    }

    @Override
    public void onUnload() {
        loaded = false;
        if (feed != null) feed.close();
        ticker.remove(this);
        visual.close();
        markChanged();
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        var state = new CompoundTag();
        if (animal != null) state.putString("animal", animal.name());
        if (harnessRefund != null) state.putString("harness", harnessRefund.asString());
        if (feed != null) {
            state.put("feed", feed.save());
            state.putBoolean("chest_paid", returnChest);
        }
        state.putInt("step", step);
        state.putInt("progress", progress);
        if (hasBatch()) state.put("input_item", input.toNBT());
        if (!result.isEmpty() && (hasBatch() || pendingOutput != 0)) state.put("result_item", result.toNBT());
        state.putInt("result_count", unitsPerInput);
        state.putInt("required_steps", stepsRequired);
        state.putInt("output", pendingOutput);
        state.putInt("item_version", VersionHelper.WORLD_VERSION);
        tag.put(DATA, state);
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        var state = tag.getCompound(DATA);
        if (state == null) return;
        String savedAnimal = state.getString("animal", "");
        animal = savedAnimal.isEmpty() ? (state.getBoolean("bound", false) ? MillstoneAnimal.DONKEY : null)
                : MillstoneAnimal.valueOf(savedAnimal);
        String refund = state.getString("harness", "");
        harnessRefund = refund.isEmpty() ? (state.getBoolean("lead", false) ? LEAD : null) : Key.of(refund);
        int version = state.getInt("item_version", VersionHelper.WORLD_VERSION);
        var inventory = state.getList("feed");
        if (inventory != null && animal != null && animal.canCarryChest) {
            feed = new MillstoneFeed(this, null);
            feed.load(inventory, version);
            returnChest = state.getBoolean("chest_paid", false);
        }
        step = Math.floorMod(state.getInt("step", 0), MillstoneTrack.STEPS);
        stepsRequired = Math.clamp(state.getInt("required_steps", MillstoneTrack.STEPS), MillstoneTrack.STEPS, MillstoneTrack.STEPS * 16);
        progress = Math.clamp(state.getInt("progress", 0), 0, stepsRequired - 1);
        unitsPerInput = Math.clamp(state.getInt("result_count", 1), 1, 64);
        pendingOutput = Math.clamp(state.getInt("output", 0), 0, CAPACITY * 64);
        input = item(state, "input_item", version);
        int oldInput = Math.clamp(state.getInt("input", 0), 0, CAPACITY);
        if (input.isEmpty() && oldInput > 0) input = Item.byId(WHEAT).count(oldInput);
        result = item(state, "result_item", version);
        if (result.isEmpty() && (oldInput > 0 || pendingOutput > 0)) {
            Item flour = Item.byId(FLOUR);
            if (flour != null) result = flour;
        }
        pose = track.flat(step);
    }

    private static Item item(CompoundTag state, String key, int version) {
        var saved = state.get(key);
        if (saved == null) return Item.empty();
        Object stack = ItemStackUtils.parseMinecraftItem(saved, version);
        return stack == null ? Item.empty() : ItemStackUtils.wrap(stack);
    }
}
