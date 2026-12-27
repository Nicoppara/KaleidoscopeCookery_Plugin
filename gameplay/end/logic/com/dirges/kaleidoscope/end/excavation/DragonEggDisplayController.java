package com.dirges.kaleidoscope.end.excavation;

import com.dirges.kaleidoscope.end.platform.EndPlatform;
import com.dirges.kaleidoscope.end.bootstrap.KaleidoscopeEndPlugin;
import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import com.dirges.kaleidoscope.runtime.compat.WorldGameRules;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Eight stored stacks, no container automation or ticker in the source block. */
public final class DragonEggDisplayController extends BlockEntityController {
    private final KaleidoscopeEndPlugin plugin;
    private final EndPlatform platform;
    private final ItemStack[] items = new ItemStack[8];
    private final ItemDisplaySlots display;
    private Direction facing;
    private boolean persistPending;
    private boolean removed;
    private boolean unloaded;
    private boolean suppressDrops;
    private boolean creativeShell;
    private long breakRevision;

    public DragonEggDisplayController(BlockEntity entity, KaleidoscopeEndPlugin plugin, EndPlatform platform, Direction placedFacing) {
        super(entity);
        this.plugin = plugin;
        this.platform = platform;
        this.facing = placedFacing != null ? placedFacing : Direction.SOUTH;
        this.persistPending = placedFacing != null;
        Arrays.setAll(this.items, i -> ItemStack.empty());
        this.display = new ItemDisplaySlots(plugin, entity.pos, 8);
    }

    private World world() {
        return (World) this.blockEntity.world.world().platformWorld();
    }

    private Location location() {
        return new Location(world(), this.blockEntity.pos.x(), this.blockEntity.pos.y(), this.blockEntity.pos.z());
    }

    private boolean owned() {
        return this.plugin.isEnabled()
                && !this.removed
                && !this.unloaded
                && this.blockEntity.world != null
                && Bukkit.isOwnedByCurrentRegion(world(), this.blockEntity.pos.x() >> 4, this.blockEntity.pos.z() >> 4);
    }

    public List<ItemStack> snapshotItems() {
        if (!owned()) {
            return List.of();
        }
        List<ItemStack> result = new ArrayList<>(8);
        for (int slot = 0; slot < 8; slot++) {
            if (!this.items[slot].isEmpty()) {
                result.add(this.items[slot].clone());
            }
        }
        return result;
    }

    private boolean fits(ItemStack stack) {
        if (Items.id(stack).equals("kaleidoscopecookery:fruit_basket")) {
            return false;
        }
        return this.platform.canFitInsideContainer(stack);
    }

    public boolean interact(Player actor) {
        if (!owned()
                || !Bukkit.isOwnedByCurrentRegion(actor)
                || actor.getWorld() != world()
                || !actor.isValid()
                || actor.isDead()
                || actor.getGameMode() == GameMode.SPECTATOR) {
            return false;
        }
        if (actor.isSneaking()) {
            for (int slot = 0; slot < 8; slot++) {
                if (!this.items[slot].isEmpty()) {
                    ItemStack give = this.items[slot];
                    this.items[slot] = ItemStack.empty();
                    changed();
                    actor.getInventory().addItem(give).values().forEach(left -> world().dropItem(actor.getLocation(), left));
                    world().playSound(location(), Sound.ENTITY_ITEM_FRAME_REMOVE_ITEM, 1, 1);
                    break;
                }
            }
            return true;
        }
        ItemStack held = actor.getInventory().getItemInMainHand();
        if (held.isEmpty()) {
            return false;
        }
        if (!fits(held)) {
            return true;
        }
        int remaining = held.getAmount();
        // ItemHandlerHelper.insertItemStacked merges all existing stacks before filling holes.
        for (int slot = 0; slot < 8 && remaining > 0; slot++) {
            if (!this.items[slot].isEmpty() && this.items[slot].isSimilar(held)) {
                int amount = Math.min(remaining, Math.max(0, Math.min(64, this.items[slot].getMaxStackSize()) - this.items[slot].getAmount()));
                this.items[slot].add(amount);
                remaining -= amount;
            }
        }
        for (int slot = 0; slot < 8 && remaining > 0; slot++) {
            if (this.items[slot].isEmpty()) {
                int amount = Math.min(remaining, Math.min(64, held.getMaxStackSize()));
                this.items[slot] = held.asQuantity(amount);
                remaining -= amount;
            }
        }
        if (remaining != held.getAmount()) {
            held.setAmount(remaining);
            changed();
            world().playSound(location(), Sound.ENTITY_ITEM_FRAME_ADD_ITEM, 1, 1);
        }
        return true;
    }

    private void changed() {
        this.blockEntity.world.blockEntityChanged(this.blockEntity.pos);
        render();
    }

    private void render() {
        float angle = switch (this.facing) {
            case SOUTH -> 0;
            case WEST -> 90;
            case NORTH -> 180;
            case EAST -> 270;
            default -> throw new IllegalStateException("Invalid shell facing");
        };
        Quaternionf rotation = new Quaternionf().rotateY((float) Math.toRadians(-angle));
        Quaternionf itemRotation = new Quaternionf(rotation).rotateY(-(float) Math.PI / 2).rotateX((float) Math.PI / 6);
        List<ItemDisplaySlots.Draw> draws = new ArrayList<>();
        for (int row = 0; row < 2; row++) {
            float x = 0.1f;
            for (int column = 0; column < 4; column++) {
                int slot = row * 4 + column;
                if (this.items[slot].isEmpty()) {
                    continue;
                }
                x += 0.15f;
                Vector3f offset = new Vector3f(x - 0.5f, -0.2f, 0.35f + row * 0.32f + (slot % 2 == 0 ? -0.01f : 0.01f) - 0.5f).rotate(rotation);
                draws.add(new ItemDisplaySlots.Draw(
                        new ItemDisplaySlots.Appearance(ItemStackUtils.wrap(this.items[slot].asOne()), new Vector3f(0.375f), itemRotation, (byte) 8, -1),
                        offset
                ));
            }
        }
        this.display.publish(draws);
    }

    @Override
    public boolean hasElement() {
        return true;
    }

    @Override
    public void gatherElements(Consumer<BlockEntityElement> consumer) {
        consumer.accept(this.display);
    }

    @Override
    public void onLoad() {
        this.unloaded = false;
        if (this.persistPending && this.blockEntity.world != null) {
            this.persistPending = false;
            this.blockEntity.world.blockEntityChanged(this.blockEntity.pos);
        }
        this.display.activate();
        render();
    }

    @Override
    public void onUnload() {
        this.unloaded = true;
        this.display.deactivate();
    }

    @Override
    public void preBlockStateChange(ImmutableBlockState state) {
        if (owned()) {
            render();
        }
    }

    public void drops(boolean allowed) {
        this.suppressDrops = !allowed;
        long revision = ++this.breakRevision;
        net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(this.plugin, location(), task -> {
            if (!this.removed && revision == this.breakRevision) {
                this.suppressDrops = false;
            }
        });
    }

    public void playerBreak(Player actor) {
        if (owned() && Bukkit.isOwnedByCurrentRegion(actor)) {
            this.creativeShell = actor.getGameMode() == GameMode.CREATIVE;
        }
    }

    @Override
    public void onRemove() {
        if (this.removed) {
            return;
        }
        this.removed = true;
        this.display.deactivate();
        ItemStack[] contents = this.items.clone();
        Arrays.setAll(this.items, i -> ItemStack.empty());
        if (this.suppressDrops || this.blockEntity.world == null || !WorldGameRules.blockDrops(world())) {
            return;
        }
        Location at = location().add(0.5, 0.5, 0.5);
        for (ItemStack stack : contents) {
            if (!stack.isEmpty()) {
                world().dropItem(at, stack);
            }
        }
        if (this.creativeShell) {
            ItemStack shell = Items.create(DragonEggShellBehavior.ID, 1);
            if (shell != null && !shell.isEmpty()) {
                world().dropItem(at, shell);
            }
        }
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        CompoundTag data = new CompoundTag();
        data.putInt("version", 1);
        data.putString("facing", this.facing.name().toLowerCase(Locale.ROOT));
        for (int slot = 0; slot < 8; slot++) {
            if (!this.items[slot].isEmpty()) {
                data.putString("slot_" + slot, com.dirges.kaleidoscope.runtime.util.Items.encodeBytes(this.items[slot]));
            }
        }
        tag.put(DragonEggShellBehavior.ID, data);
    }

    private static Direction parseFacing(String raw) {
        if (raw == null || raw.isEmpty()) {
            return Direction.SOUTH;
        }
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "north" -> Direction.NORTH;
            case "east" -> Direction.EAST;
            case "west" -> Direction.WEST;
            default -> Direction.SOUTH;
        };
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        CompoundTag data = tag.getCompound(DragonEggShellBehavior.ID);
        if (data == null) {
            return;
        }
        if (data.getInt("version", 1) != 1) {
            throw new IllegalArgumentException("Unsupported dragon shell inventory version");
        }
        this.facing = parseFacing(data.getString("facing", "south"));
        this.persistPending = false;
        ItemStack[] prepared = new ItemStack[8];
        for (int slot = 0; slot < 8; slot++) {
            String encoded = data.getString("slot_" + slot, "");
            ItemStack stack;
            try {
                stack = encoded.isEmpty() ? ItemStack.empty() : com.dirges.kaleidoscope.runtime.util.Items.decodeBytes(encoded, 2_800_000);
            } catch (RuntimeException error) {
                throw new IllegalArgumentException("Invalid saved dragon shell item in slot " + slot, error);
            }
            if (!stack.isEmpty() && (stack.getAmount() < 1 || stack.getAmount() > Math.min(64, stack.getMaxStackSize()) || !fits(stack))) {
                throw new IllegalArgumentException("Invalid dragon shell stack");
            }
            prepared[slot] = stack;
        }
        System.arraycopy(prepared, 0, this.items, 0, 8);
    }
}
