package net.kaleidoscope.cookery.block.entity;

import net.kaleidoscope.cookery.block.entity.render.TrackedPlayers;
import net.kaleidoscope.cookery.util.BlockEntityNbt;
import net.kaleidoscope.cookery.util.DropUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.adventure.text.Component;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.util.Vector;

import java.util.Set;
import java.util.function.Consumer;

public final class KitchenShelfController extends BlockEntityController {
    private static final String DATA = "kaleidoscopecookery:kitchen_shelf";
    public static final int CAPACITY = 256;
    private final Property<Direction> facing;
    private final KitchenShelfElement element;
    // Vanilla item counts have a smaller range. Store the full components once and the quantity separately.
    private Item sample = Item.empty();
    private int count;
    private boolean powered;
    private int pulseDelay;

    public Item peekOne() { return count == 0 ? Item.empty() : sample.copyWithCount(1); }
    public void removeOne() {
        if (count == 0) return;
        if (--count == 0) sample = Item.empty();
        changed();
    }

    @Override
    public <C extends BlockEntityController> net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker<C>
            createBlockEntityTicker(net.momirealms.craftengine.core.world.CEWorld world, ImmutableBlockState state) {
        return createTickerHelper((w, pos, current, controller) -> tick());
    }

    private void tick() {
        KitchenAutomation.hoppers(blockEntity, this);
        var source = KitchenAutomation.block(blockEntity);
        boolean signal = source.isBlockPowered() || source.isBlockIndirectlyPowered();
        if (signal != powered) {
            powered = signal;
            pulseDelay = signal ? 4 : 0;
            blockEntity.world.blockEntityChanged(blockEntity.pos);
        } else if (pulseDelay > 0 && --pulseDelay == 0) {
            var behavior = blockEntity.blockState.behavior().getFirst(net.kaleidoscope.cookery.block.behavior.KitchenShelfBehavior.class);
            if (behavior != null) behavior.pulse(blockEntity);
        }
    }

    public KitchenShelfController(BlockEntity block, Property<Direction> facing) {
        super(block);
        this.facing = facing;
        element = new KitchenShelfElement(this, block);
    }

    public int count() { return count; }
    Item sample() { return sample; }
    Direction front(ImmutableBlockState state) { return state.get(facing); }

    public Component preview() {
        if (count == 0) return Component.translatable("kaleidoscopecookery.shelf.empty");
        Component name = sample.hoverNameComponent()
                .orElseGet(() -> Component.translatable(ItemStackUtils.getBukkitStack(sample).translationKey()));
        return name.append(Component.text(" × " + count));
    }

    public int insert(Item item, int requested) {
        if (item.isEmpty() || (count != 0 && !sample.isSimilar(item))) return 0;
        int limit = item.maxStackSize() == 1 ? 1 : CAPACITY;
        int added = Math.min(Math.min(requested, item.count()), limit - count);
        if (added <= 0) return 0;
        if (count == 0) sample = item.copyWithCount(1);
        count += added;
        changed();
        return added;
    }

    public void dispenseMatching(Set<Key> wanted) {
        if (count > 0 && wanted.contains(sample.id())) dispense(1);
    }

    public void dispense(int requested) {
        int amount = Math.min(requested, count);
        if (amount <= 0) return;
        Direction front = front(blockEntity.blockState);
        World world = (World) blockEntity.world.world().platformWorld();
        Location mouth = new Location(world, blockEntity.pos.x() + 0.5 + front.stepX() * 0.68,
                blockEntity.pos.y() + 0.45, blockEntity.pos.z() + 0.5 + front.stepZ() * 0.68);
        Item taken = sample;
        count -= amount;
        if (count == 0) sample = Item.empty();
        changed();
        Vector velocity = new Vector(front.stepX() * 0.2, 0.15, front.stepZ() * 0.2);
        while (amount > 0) {
            int stack = Math.min(amount, taken.maxStackSize());
            world.dropItem(mouth, ItemStackUtils.getBukkitStack(taken.copyWithCount(stack)), drop -> drop.setVelocity(velocity));
            amount -= stack;
        }
    }

    private void changed() {
        blockEntity.world.blockEntityChanged(blockEntity.pos);
        redraw(blockEntity.blockState);
    }

    private void redraw(ImmutableBlockState state) {
        if (element.rebuild(front(state))) TrackedPlayers.forEach(blockEntity, element::update);
    }

    @Override
    public void onLoad() {
        redraw(blockEntity.blockState);
    }

    @Override
    public boolean hasElement() { return true; }

    @Override
    public void gatherElements(Consumer<BlockEntityElement> consumer) { consumer.accept(element); }

    @Override
    public void preBlockStateChange(ImmutableBlockState newState) {
        if (blockEntity.world != null && newState.owner() == blockEntity.blockState.owner()) redraw(newState);
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        if (count == 0 && !powered) return;
        CompoundTag data = BlockEntityNbt.newData();
        if (count > 0) BlockEntityNbt.putItem(data, "item", sample);
        data.putBoolean("powered", powered);
        data.putInt("delay", pulseDelay);
        data.putInt("count", count);
        tag.put(DATA, data);
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        CompoundTag data = tag.getCompound(DATA);
        powered = data != null && data.getBoolean("powered", false);
        pulseDelay = data == null ? 0 : Math.clamp(data.getInt("delay", 0), 0, 4);
        sample = data == null ? Item.empty() : BlockEntityNbt.getItem(data, "item", BlockEntityNbt.dataVersion(data));
        count = sample.isEmpty() ? 0 : Math.clamp(data.getInt("count", 0), 0, CAPACITY);
        sample = count == 0 ? Item.empty() : sample.copyWithCount(1);
    }

    @Override
    public void onRemove() {
        Item toDrop = sample;
        int remaining = count;
        sample = Item.empty();
        count = 0;
        while (remaining > 0) {
            int stack = Math.min(remaining, toDrop.maxStackSize());
            DropUtils.dropOnRemove(blockEntity, toDrop.copyWithCount(stack));
            remaining -= stack;
        }
        super.onRemove();
    }
}
