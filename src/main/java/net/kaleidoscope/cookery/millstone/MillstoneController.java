package net.kaleidoscope.cookery.millstone;

import net.kaleidoscope.cookery.api.MillstoneAccess.Attachment;
import net.kaleidoscope.cookery.api.MillstoneAccess.Worker;
import net.kaleidoscope.cookery.item.ItemDrops;
import net.kaleidoscope.cookery.message.CookeryMessages;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.event.FurnitureInteractEvent;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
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
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.libraries.nbt.Tag;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;

import java.util.function.Consumer;

final class MillstoneController extends FurnitureController {
    private static final double LEASH_SEARCH_RANGE = 6;
    private static final Key LEAD = Key.of("minecraft:lead");
    private static final Key SHEARS = Key.of("minecraft:shears");
    private static final Key CHEST = Key.of("minecraft:chest");
    private static final Key WHEAT = Key.of("minecraft:wheat");
    private static final Key FLOUR = Key.of("kaleidoscopecookery:flour");
    private static final String DATA = "kaleidoscopecookery:millstone_trial";

    private final CookeryMessages messages;
    private final MillstoneTicker ticker;
    private final MillstoneAnimalClicks animalClicks;
    private final MillstoneRecipes recipes;
    private final WorldPosition center;
    private final MillstoneTrack track;
    private final MillstoneVisual visual;
    private final MillstoneOutlet outlet;
    private final MillstoneHandPush handPush;
    private MillstoneAnimal animal;
    private final MillstoneAnimalPolicy animalPolicy;
    private boolean animalAllowed = true;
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
    private final MillstoneBatches batches = new MillstoneBatches();
    private Item output = Item.empty();
    private int pendingOutput;
    private Tag pendingItemTag;
    private boolean ejectingOutput;
    private MillstoneTrack.Pose pose;

    MillstoneController(Furniture furniture, CookeryMessages messages, MillstoneTicker ticker,
                        MillstoneAnimalClicks animalClicks, MillstoneAnimalPolicy animalPolicy, MillstoneRecipes recipes) {
        super(furniture);
        this.messages = messages;
        this.ticker = ticker;
        this.animalClicks = animalClicks;
        this.animalPolicy = animalPolicy;
        this.recipes = recipes;
        center = furniture.position();
        track = new MillstoneTrack(furniture, center);
        handPush = new MillstoneHandPush(center);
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
        Object sound = null;
        boolean lead = LEAD.equals(id);
        EntityType egg = lead ? null : MillstoneAnimal.forEgg(id);
        if (lead || egg != null) {
            Worker selection = egg == null ? null : new Worker(egg, false);
            if (lead ? !animalPolicy.allowLead() : !animalPolicy.allowEgg()) {
                tell(player, "millstone-animal-method-disabled");
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            if (lead && animal == null) {
                var carrier = leashedAnimal((org.bukkit.entity.Player) player.platformPlayer());
                if (carrier == null) {
                    tell(player, "millstone-animal-leash-required");
                    return InteractionResult.SUCCESS_AND_CANCEL;
                }
                selection = MillstoneAnimal.resolve(carrier);
                if (selection == null) {
                    tell(player, "millstone-animal-identity-required");
                    return InteractionResult.SUCCESS_AND_CANCEL;
                }
            }
            Attachment result = attachAnimal(selection, player.canInstabuild() ? null : id);
            if (result == Attachment.ATTACHED) take(player, held, hand, 1);
            tell(player, switch (result) {
                case ATTACHED -> "millstone-worker-bound";
                case ALREADY_ATTACHED -> "millstone-animal-already-attached";
                case DISALLOWED_TYPE -> "millstone-animal-type-disabled";
                case BABY_DISABLED -> "millstone-animal-baby-disabled";
                default -> "millstone-blocked";
            });
            if (result == Attachment.ATTACHED) player.swingHand(hand);
            return InteractionResult.SUCCESS_AND_CANCEL;
        } else if (CHEST.equals(id) && (animal == null || !animal.canCarryChest())) {
            tell(player, "millstone-no-feed-animal");
            return InteractionResult.SUCCESS_AND_CANCEL;
        } else if (SHEARS.equals(id) && animal != null) {
            releaseAnimal(player);
        } else if (CHEST.equals(id) && feed == null) {
            feed = new MillstoneFeed(this, messages.text((org.bukkit.entity.Player) player.platformPlayer(), "millstone-feed-title"));
            returnChest = !player.canInstabuild();
            take(player, held, hand, 1);
            tell(player, "millstone-feed-attached");
        } else if (held.isEmpty() && pendingOutput > 0) {
            ejectOutput();
            if (hasPendingOutput()) recoverOutput((org.bukkit.entity.Player) player.platformPlayer());
            if (hasPendingOutput()) tell(player, "millstone-output-full");
            tryFeed();
        } else if (held.isEmpty() && context.isSecondaryUseActive() && hasBatch()) {
            ticker.remove(this);
            batches.drain(item -> player.giveItem(item, false));
            resetProgress();
        } else if (held.isEmpty() && feed != null) {
            ((org.bukkit.entity.Player) player.platformPlayer()).openInventory(feed.getInventory());
            return InteractionResult.SUCCESS_AND_CANCEL;
        } else {
            var recipe = recipes.find(held);
            if (recipe == null) return InteractionResult.PASS;
            boolean wasEmpty = !hasBatch();
            int taken = offer(held, recipe);
            if (taken == 0) {
                tell(player, "millstone-occupied");
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            take(player, held, hand, taken);
            if (wasEmpty) {
                if (animal == null) tell(player, "millstone-push");
                else if (animalAllowed && pendingOutput == 0 && dirtyTrack && !refreshTrack()) tell(player, "millstone-blocked");
            }
            sound = MillstoneEffects.LOAD;
        }
        player.swingHand(hand);
        changed(sound);
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    private Location centerLocation() {
        return new Location((World) center.world().platformWorld(), center.x, center.y, center.z);
    }

    private LivingEntity leashedAnimal(org.bukkit.entity.Player player) {
        var location = centerLocation();
        LivingEntity closest = null;
        double distance = LEASH_SEARCH_RANGE * LEASH_SEARCH_RANGE;
        for (LivingEntity candidate : player.getWorld().getNearbyEntitiesByType(LivingEntity.class, location, LEASH_SEARCH_RANGE)) {
            if (!candidate.isLeashed() || !player.equals(candidate.getLeashHolder())) continue;
            double next = candidate.getLocation().distanceSquared(location);
            if (next <= distance) {
                closest = candidate;
                distance = next;
            }
        }
        return closest;
    }

    Attachment attachAnimal(Worker worker, Key refund) {
        if (!loaded) return Attachment.NOT_A_LOADED_MILLSTONE;
        if (animal != null) return Attachment.ALREADY_ATTACHED;
        var location = centerLocation();
        Attachment rejected = animalPolicy.rejection(worker, location);
        if (rejected != null) return rejected;
        animal = MillstoneAnimal.of(worker, location);
        if (!refreshTrack()) {
            animal = null;
            return Attachment.BLOCKED;
        }
        animalAllowed = true;
        ticker.track(this);
        animalClicks.register(visual.animalId(), this);
        harnessRefund = refund;
        handPush.reset();
        if (hasBatch()) ticker.wake(this);
        changed();
        return Attachment.ATTACHED;
    }

    void useAnimal(org.bukkit.entity.Player viewer) {
        if (!loaded || animal == null || !viewer.isOnline() || viewer.getGameMode() == GameMode.SPECTATOR
                || viewer.getWorld() != center.world().platformWorld()) return;
        var pose = visual.animalPose(viewer.getUniqueId());
        if (pose == null) return;
        var eye = viewer.getEyeLocation();
        double x = Math.max(0, Math.abs(eye.getX() - pose.x()) - animal.halfWidth());
        double y = eye.getY() - Math.clamp(eye.getY(), pose.y(), pose.y() + animal.height());
        double z = Math.max(0, Math.abs(eye.getZ() - pose.z()) - animal.halfWidth());
        double range = viewer.getAttribute(Attribute.ENTITY_INTERACTION_RANGE).getValue();
        if (x * x + y * y + z * z > range * range) return;

        var player = BukkitAdaptor.adapt(viewer);
        if (player == null || !furniture().canInteract(player)) return;
        var held = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (!held.isEmpty() && SHEARS.equals(held.id())) {
            var furniture = (BukkitFurniture) furniture();
            var location = new Location(viewer.getWorld(), pose.x(), pose.y(), pose.z());
            if (new FurnitureInteractEvent(viewer, furniture, InteractionHand.MAIN_HAND, location, furniture.hitboxes().getFirst()).callEvent()) {
                if (!loaded || animal == null) return;
                releaseAnimal(player);
                player.swingHand(InteractionHand.MAIN_HAND);
                changed();
            }
            return;
        }
        String message = hasBatch() ? (ticker.isRunning(this) ? "millstone-animal-working" : "millstone-animal-paused")
                : "millstone-animal-idle";
        viewer.sendActionBar(Component.text(messages.text(viewer, message), NamedTextColor.YELLOW));
    }

    private void releaseAnimal(Player player) {
        animalClicks.unregister(visual.animalId(), this);
        ticker.untrack(this);
        Key refundKey = harnessRefund;
        animal = null;
        animalAllowed = true;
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
    }

    private int offer(Item item, MillstoneRecipes.Recipe recipe) {
        boolean wasEmpty = !hasBatch();
        int taken = batches.offer(item, recipe, progress != 0);
        if (taken != 0 && wasEmpty && pendingOutput == 0 && animalAllowed) {
            ticker.wake(this);
        }
        return taken;
    }

    int supply(Item item) {
        var recipe = recipes.find(item);
        if (recipe == null) return 0;
        int taken = offer(item, recipe);
        if (taken != 0) changed(MillstoneEffects.LOAD);
        return taken;
    }

    private static void take(Player player, Item held, InteractionHand hand, int count) {
        if (!player.canInstabuild()) {
            if (held.count() == count) player.setItemInHand(hand, Item.empty());
            else held.shrink(count);
        }
    }

    boolean hasBatch() {
        return batches.first() != null;
    }

    boolean tick() {
        var batch = batches.first();
        if (batch == null || pendingOutput != 0 || !animalAllowed) return false;
        if (animal != null && dirtyTrack && !refreshTrack()) {
            changed();
            return false;
        }
        int steps = animal == null ? handPush.measure(pose.angle()) : animalSteps();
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
            if (++progress == batch.steps) {
                batches.finish();
                pendingOutput = batch.count * batch.units;
                output = batch.result;
                pendingItemTag = batch.cachedOutputTag();
                resetProgress();
                markChanged();
                ticker.deferOutput(this);
                return false;
            }
        }
        markChanged();
        if (++frames % MillstoneVisual.FRAME_TICKS == 0) {
            visual.render(pose, animal, feed != null, batches.views(), true,
                    frames % MillstoneEffects.DUST_INTERVAL == 0 ? batch : null, frames, null);
        }
        return true;
    }

    private int animalSteps() {
        animalCredit += MillstoneTrack.STEPS;
        int ticks = animal.ticksPerTurn();
        int steps = animalCredit / ticks;
        animalCredit %= ticks;
        return steps;
    }

    void finishOutput() {
        if (!loaded) return;
        ejectOutput();
        if (!loaded) return;
        changed(MillstoneEffects.FINISH);
        if (!hasPendingOutput()) ticker.deferFeed(this);
    }

    private void ejectOutput() {
        if (ejectingOutput) return;
        ejectingOutput = true;
        try {
            while (hasPendingOutput()) {
                int count = Math.min(pendingOutput, output.maxStackSize());
                if (!outlet.eject(output.copyWithCount(count))) break;
                pendingOutput -= count;
            }
        } finally {
            ejectingOutput = false;
            outputChanged();
        }
    }

    private void outputChanged() {
        if (pendingOutput == 0) {
            output = Item.empty();
            pendingItemTag = null;
        }
        markChanged();
    }

    boolean hasPendingOutput() { return pendingOutput > 0; }

    void tellPendingOutput(org.bukkit.entity.Player player) {
        messages.actionBar(player, "millstone-output-collect");
    }

    private void recoverOutput(org.bukkit.entity.Player player) {
        if (ejectingOutput) return;
        // 由背包明确返回余量，整叠装不下时只结算背包取到的份数
        var inventory = player.getInventory();
        while (hasPendingOutput()) {
            int count = Math.min(pendingOutput, output.maxStackSize());
            var stack = ItemStackUtils.getBukkitStack(output.copyWithCount(count));
            var remainder = inventory.addItem(stack).get(0);
            pendingOutput -= count - (remainder == null ? 0 : remainder.getAmount());
            if (remainder != null) break;
        }
        outputChanged();
    }

    private void resetProgress() {
        progress = 0;
        frames = 0;
        handPush.reset();
    }

    void tryFeed() {
        if (!loaded || pendingOutput != 0 || !animalAllowed) return;
        if (hasBatch()) ticker.wake(this);
        else if (feed != null && animal != null) feed.supply();
    }

    void feedAvailable(MillstoneFeed source) {
        if (loaded && source == feed) ticker.deferFeed(this);
    }

    double trackRadius() {
        return track.radius();
    }

    boolean trackIncludes(Block block) {
        double radius = track.radius();
        return Math.abs(block.getX() + .5 - center.x) < radius && Math.abs(block.getZ() + .5 - center.z) < radius
                && block.getY() >= center.y - 3 && block.getY() <= center.y + track.upperReach();
    }

    boolean trackIncludes(Object box) {
        var bounds = AABBProxy.INSTANCE;
        double radius = track.radius();
        return bounds.getMinX(box) < center.x + radius && bounds.getMaxX(box) > center.x - radius
                && bounds.getMinZ(box) < center.z + radius && bounds.getMaxZ(box) > center.z - radius
                && bounds.getMinY(box) < center.y + track.upperReach() && bounds.getMaxY(box) > center.y - 3;
    }

    void invalidateTrack() {
        dirtyTrack = true;
        if (loaded && animalAllowed && hasBatch() && !hasPendingOutput()) ticker.wake(this);
    }

    private boolean refreshTrack() {
        track.refresh(animal);
        var current = track.pose(step);
        dirtyTrack = current == null;
        if (dirtyTrack) return false;
        pose = current;
        return true;
    }

    void markChanged() { furniture().setUnsaved(); }

    private void changed() {
        changed(null);
    }

    private void changed(Object sound) {
        visual.render(pose, animal, feed != null, batches.views(), false, null, 0, sound);
        markChanged();
    }

    private void tell(Player player, String key) {
        messages.actionBar((org.bukkit.entity.Player) player.platformPlayer(), key);
    }

    @Override
    public void onLoad() {
        loaded = true;
        visual.open();
        if (animal != null) {
            animalAllowed = animalPolicy.rejection(animal.worker(), centerLocation()) == null;
            refreshTrack();
            if (animalAllowed) ticker.track(this);
            animalClicks.register(visual.animalId(), this);
        }
        visual.render(pose, animal, feed != null, batches.views(), false, null, 0, null);
        if (pendingOutput > 0) ejectOutput();
        tryFeed();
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
        batches.drain(this::drop);
        if (hasPendingOutput()) {
            ejectOutput();
            if (hasPendingOutput() && player != null) recoverOutput((org.bukkit.entity.Player) player.platformPlayer());
        }
        onUnload();
    }

    private void drop(Item item) {
        if (item != null && !item.isEmpty()) {
            ItemDrops.spawnOwned(center.world().minecraftWorld(), center.x, center.y + 1, center.z, item);
        }
    }

    @Override
    public void onUnload() {
        loaded = false;
        animalClicks.unregister(visual.animalId(), this);
        if (feed != null) feed.close();
        ticker.untrack(this);
        ticker.remove(this);
        visual.close();
        markChanged();
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        var state = new CompoundTag();
        if (animal != null) {
            state.putString("animal", animal.worker().type().key().asString());
            if (animal.worker().baby()) state.putBoolean("animal_baby", true);
        }
        if (harnessRefund != null) state.putString("harness", harnessRefund.asString());
        if (feed != null) {
            state.put("feed", feed.save());
            state.putBoolean("chest_paid", returnChest);
        }
        state.putInt("step", step);
        state.putInt("progress", progress);
        if (hasBatch()) state.put("batches", batches.save());
        if (hasPendingOutput()) {
            if (pendingItemTag == null) pendingItemTag = output.toNBT();
            state.put("pending_item", pendingItemTag);
        }
        state.putInt("output", pendingOutput);
        state.putInt("item_version", VersionHelper.WORLD_VERSION);
        tag.put(DATA, state);
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        var state = tag.getCompound(DATA);
        if (state == null) return;
        String savedAnimal = state.getString("animal", "");
        Worker worker = savedAnimal.isEmpty() ? (state.getBoolean("bound", false) ? new Worker(EntityType.DONKEY, false) : null)
                : MillstoneAnimal.load(savedAnimal, state.getBoolean("animal_baby", false));
        animal = worker == null ? null : MillstoneAnimal.of(worker, centerLocation());
        String refund = state.getString("harness", "");
        harnessRefund = refund.isEmpty() ? (state.getBoolean("lead", false) ? LEAD : null) : Key.of(refund);
        int version = state.getInt("item_version", VersionHelper.WORLD_VERSION);
        var inventory = state.getList("feed");
        if (inventory != null && animal != null && animal.canCarryChest()) {
            feed = new MillstoneFeed(this, null);
            feed.load(inventory, version);
            returnChest = state.getBoolean("chest_paid", false);
        }
        step = Math.floorMod(state.getInt("step", 0), MillstoneTrack.STEPS);
        pendingOutput = Math.clamp(state.getInt("output", 0), 0, MillstoneBatches.CAPACITY * 64);
        output = item(state, "pending_item", version);
        pendingItemTag = null;
        var storedBatches = state.getList("batches");
        if (storedBatches != null) batches.load(storedBatches, version);
        if (state.get("input_item") != null || state.get("input") != null || state.get("result_item") != null) {
            loadPreviousBatch(state, version);
        }
        if (output.isEmpty()) pendingOutput = 0;
        var first = batches.first();
        progress = first == null ? 0 : Math.clamp(state.getInt("progress", 0), 0, first.steps - 1);
        pose = track.flat(step);
    }

    private void loadPreviousBatch(CompoundTag state, int version) {
        Item previousResult = item(state, "result_item", version);
        int oldCount = Math.clamp(state.getInt("input", 0), 0, MillstoneBatches.PER_POSITION);
        if (previousResult.isEmpty() && (oldCount > 0 || pendingOutput > 0)) {
            Item flour = Item.byId(FLOUR);
            if (flour != null) previousResult = flour;
        }
        if (pendingOutput != 0) output = previousResult;
        Item previousInput = item(state, "input_item", version);
        if (previousInput.isEmpty() && oldCount > 0) {
            Item wheat = Item.byId(WHEAT);
            if (wheat != null) previousInput = wheat.count(oldCount);
        }
        batches.restore(previousInput, previousInput.count(), previousResult, state.getInt("result_count", 1),
                state.getInt("required_steps", MillstoneTrack.STEPS));
    }

    static Item item(CompoundTag state, String key, int version) {
        var saved = state.get(key);
        if (saved == null) return Item.empty();
        Object stack = ItemStackUtils.parseMinecraftItem(saved, version);
        return stack == null ? Item.empty() : ItemStackUtils.wrap(stack);
    }
}
