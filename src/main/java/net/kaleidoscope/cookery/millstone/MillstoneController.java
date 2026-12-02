package net.kaleidoscope.cookery.millstone;

import net.kaleidoscope.cookery.item.ItemDrops;
import net.kaleidoscope.cookery.message.CookeryMessages;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;
import net.momirealms.craftengine.core.entity.furniture.element.FurnitureElement;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.block.Block;

import java.util.function.Consumer;

final class MillstoneController extends FurnitureController {
    private static final Key LEAD = Key.of("minecraft:lead");
    private static final Key SHEARS = Key.of("minecraft:shears");
    private static final Key WHEAT = Key.of("minecraft:wheat");
    private static final Key FLOUR = Key.of("kaleidoscopecookery:flour");
    private static final String DATA = "kaleidoscopecookery:millstone_trial";
    private static final int CAPACITY = 8;

    private final CookeryMessages messages;
    private final MillstoneTicker ticker;
    private final WorldPosition center;
    private final MillstoneTrack track;
    private final MillstoneVisual visual;
    private boolean bound;
    private boolean returnLead;
    private boolean dirtyTrack = true;
    private int step;
    private int progress;
    private int input;
    private int output;
    private MillstoneTrack.Pose pose;

    MillstoneController(Furniture furniture, CookeryMessages messages, MillstoneTicker ticker) {
        super(furniture);
        this.messages = messages;
        this.ticker = ticker;
        center = furniture.position();
        track = new MillstoneTrack(center);
        pose = track.flat(0);
        visual = new MillstoneVisual(center, pose);
    }

    @Override
    public void gatherElements(Consumer<FurnitureElement> consumer) {
        consumer.accept(visual);
    }

    @Override
    public InteractionResult useOnFurniture(FurnitureHitBox hitbox, InteractEntityContext context) {
        Player player = context.getPlayer();
        if (!furniture().canInteract(player)) {
            return InteractionResult.PASS;
        }
        Item held = context.getItem();
        InteractionHand hand = context.getHand();
        Key id = held.isEmpty() ? null : held.id();
        if (LEAD.equals(id) && !bound) {
            if (!refreshTrack()) {
                tell(player, "millstone-blocked");
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            bound = true;
            returnLead = !player.canInstabuild();
            take(player, held, hand, 1);
            tell(player, "millstone-bound");
            if (hasBatch()) {
                ticker.wake(this);
            }
        } else if (SHEARS.equals(id) && bound) {
            ticker.remove(this);
            bound = false;
            if (returnLead) {
                player.giveItem(Item.byId(LEAD), false);
            }
            returnLead = false;
            tell(player, "millstone-unbound");
        } else if (WHEAT.equals(id) && input == 0 && output == 0) {
            if (!bound) {
                tell(player, "millstone-needs-donkey");
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            if (!refreshTrack()) {
                tell(player, "millstone-blocked");
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            input = Math.min(held.count(), CAPACITY);
            take(player, held, hand, input);
            ticker.wake(this);
        } else if (held.isEmpty() && output > 0) {
            Item flour = Item.byId(FLOUR);
            if (flour == null || flour.isEmpty()) {
                return InteractionResult.PASS;
            }
            player.giveItem(flour.count(output), false);
            output = 0;
        } else if (held.isEmpty() && context.isSecondaryUseActive() && input > 0) {
            ticker.remove(this);
            player.giveItem(Item.byId(WHEAT).count(input), false);
            input = 0;
            progress = 0;
        } else {
            return InteractionResult.PASS;
        }
        player.swingHand(hand);
        changed();
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    private static void take(Player player, Item held, InteractionHand hand, int count) {
        if (!player.canInstabuild()) {
            if (held.count() == count) {
                player.setItemInHand(hand, Item.empty());
            } else {
                held.shrink(count);
            }
        }
    }

    boolean hasBatch() {
        return bound && input > 0;
    }

    boolean tick() {
        if (dirtyTrack && !refreshTrack()) {
            changed();
            return false;
        }
        int next = (step + 1) % MillstoneTrack.STEPS;
        var candidate = track.pose(next);
        if (!track.canStep(pose, candidate)) {
            changed();
            return false;
        }
        step = next;
        pose = candidate;
        furniture().setUnsaved();
        if (++progress >= MillstoneTrack.STEPS) {
            output = input;
            input = 0;
            progress = 0;
            changed();
            return false;
        }
        if (progress % MillstoneVisual.FRAME_TICKS == 0) {
            visual.render(pose, true, true, true);
        }
        return true;
    }

    boolean trackIncludes(Block block) {
        return block.getWorld().getUID().equals(center.world().uuid()) && Math.abs(block.getX() + .5 - center.x) < 4
                && Math.abs(block.getZ() + .5 - center.z) < 4 && Math.abs(block.getY() - center.y) < 3;
    }

    void invalidateTrack() {
        dirtyTrack = true;
    }

    private boolean refreshTrack() {
        track.refresh();
        dirtyTrack = false;
        var current = track.pose(step);
        if (current == null) {
            dirtyTrack = true;
            return false;
        }
        pose = current;
        return true;
    }

    private void changed() {
        visual.render(pose, bound, input != 0, false);
        furniture().setUnsaved();
    }

    private void tell(Player player, String key) {
        messages.actionBar((org.bukkit.entity.Player) player.platformPlayer(), key);
    }

    @Override
    public void onLoad() {
        visual.open();
        if (bound) {
            refreshTrack();
        }
        visual.render(pose, bound, input != 0, false);
        if (hasBatch()) {
            ticker.wake(this);
        }
    }

    @Override
    public void preRemove(Player player) {
        if (returnLead) {
            drop(LEAD, 1);
        }
        drop(WHEAT, input);
        drop(FLOUR, output);
        onUnload();
    }

    private void drop(Key key, int count) {
        if (count > 0) {
            Item item = Item.byId(key);
            if (item != null && !item.isEmpty()) {
                ItemDrops.spawn(center.world().minecraftWorld(), center.x, center.y + 1, center.z, item.count(count));
            }
        }
    }

    @Override
    public void onUnload() {
        ticker.remove(this);
        visual.close();
        furniture().setUnsaved();
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        var state = new CompoundTag();
        state.putBoolean("bound", bound);
        state.putBoolean("lead", returnLead);
        state.putInt("step", step);
        state.putInt("progress", progress);
        state.putInt("input", input);
        state.putInt("output", output);
        tag.put(DATA, state);
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        var state = tag.getCompound(DATA);
        if (state != null) {
            bound = state.getBoolean("bound", false);
            returnLead = state.getBoolean("lead", false);
            step = Math.floorMod(state.getInt("step", 0), MillstoneTrack.STEPS);
            progress = Math.clamp(state.getInt("progress", 0), 0, MillstoneTrack.STEPS - 1);
            input = Math.clamp(state.getInt("input", 0), 0, CAPACITY);
            output = Math.clamp(state.getInt("output", 0), 0, CAPACITY);
            pose = track.flat(step);
        }
    }
}
