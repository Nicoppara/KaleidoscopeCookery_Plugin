package com.dirges.kaleidoscope.end.excavation;

import com.dirges.kaleidoscope.end.platform.EndPlatform;
import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.context.ContextHolder;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelAccessorProxy;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.inventory.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Base64;
import java.util.List;
import java.util.function.Consumer;

/** Only active brushing/decay schedules a native block tick; loot rolls once and survives unload/reload. */
public final class BrushableBlockController extends BlockEntityController {
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final String DATA = "kaleidoscope_end:archaeology";

    private final BrushableBlockBehavior behavior;
    private final ItemDisplaySlots display;
    private ExcavationProgress progress = ExcavationProgress.EMPTY;
    private boolean processing;
    private int lastDust = -1;
    private long scheduledAt;
    private boolean rolled;
    private boolean loaded;
    private Direction face;
    private Item loot = Item.empty();
    private Object adapter;
    private ItemDisplaySlots.Appearance appearance;

    public BrushableBlockController(BlockEntity entity, BrushableBlockBehavior behavior) {
        super(entity);
        this.behavior = behavior;
        this.display = new ItemDisplaySlots(behavior.plugin, entity.pos, 1);
    }

    private org.bukkit.World world() {
        return (org.bukkit.World) this.blockEntity.world.world().platformWorld();
    }

    public Location location() {
        return new Location(world(),
                this.blockEntity.pos.x(), this.blockEntity.pos.y(), this.blockEntity.pos.z());
    }

    private Object level() {
        return this.blockEntity.world.world().minecraftWorld();
    }

    private long time() {
        return this.behavior.platform.levelGameTime(level());
    }

    public int brushes() {
        return progress.count();
    }

    public Item loot() {
        return this.loot.copy();
    }

    public boolean rolled() {
        return this.rolled;
    }

    public static int stage(int count) {
        return count == 0 ? 0 : (count < 3 ? 1 : (count < 6 ? 2 : 3));
    }

    private boolean valid() {
        if (!this.loaded || !this.behavior.plugin.isEnabled() || this.blockEntity.world == null) return false;
        var pos = this.blockEntity.pos;
        var world = world();
        return Bukkit.isOwnedByCurrentRegion(world, pos.x() >> 4, pos.z() >> 4)
                && CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(), pos.y(), pos.z())) == this.blockEntity.blockState;
    }

    private void changed() {
        this.blockEntity.world.blockEntityChanged(this.blockEntity.pos);
    }

    private void schedule(int delay) {
        long due = time() + Math.max(1, delay);
        if (this.scheduledAt != 0 && this.scheduledAt <= due) {
            return;
        }
        this.scheduledAt = due;
        LevelAccessorProxy.INSTANCE.scheduleTick$0(
                level(),
                LocationUtils.toBlockPos(this.blockEntity.pos),
                BlockStateUtils.getBlockOwner(this.blockEntity.blockState.customBlockState().minecraftState()),
                Math.max(1, delay)
        );
    }

    public Object adapter(EndPlatform.ArchaeologyBrushHook nativeHook) {
        if (!valid()) {
            return null;
        }
        if (this.adapter == null) {
            this.adapter = nativeHook.createAdapter(LocationUtils.toBlockPos(this.blockEntity.pos), this::nativeBrush);
        }
        return this.adapter;
    }

    private Boolean nativeBrush(Object[] args) {
        // 1.21.2-26.3: brush(long, ServerLevel, LivingEntity/Player, Direction, ItemStack)
        if (args.length >= 5) {
            Entity entity = EntityProxy.INSTANCE.getBukkitEntity(args[2]);
            if (!(entity instanceof org.bukkit.entity.Player actor)) {
                return false;
            }
            return brush((Long) args[0], actor, DIRECTIONS[((Enum<?>) args[3]).ordinal()], ItemStackUtils.asCraftMirror(args[4]));
        }
        // 1.21.1: brush(long, Player, Direction)
        if (args.length == 3) {
            Entity entity = EntityProxy.INSTANCE.getBukkitEntity(args[1]);
            if (!(entity instanceof org.bukkit.entity.Player actor)) {
                return false;
            }
            ItemStack tool = resolveActiveBrush(actor);
            if (tool == null) {
                return false;
            }
            return brush((Long) args[0], actor, DIRECTIONS[((Enum<?>) args[2]).ordinal()], tool);
        }
        return false;
    }

    private static ItemStack resolveActiveBrush(org.bukkit.entity.Player actor) {
        ItemStack active = actor.getActiveItem();
        if (active != null && active.getType() == Material.BRUSH) {
            return active;
        }
        ItemStack main = actor.getInventory().getItemInMainHand();
        if (main.getType() == Material.BRUSH) {
            return main;
        }
        ItemStack off = actor.getInventory().getItemInOffHand();
        return off.getType() == Material.BRUSH ? off : null;
    }

    private boolean isActorUnchanged(org.bukkit.entity.Player actor, Location before) {
        if (!Bukkit.isOwnedByCurrentRegion(actor) || !actor.isValid() || actor.isDead()) {
            return false;
        }
        GameMode mode = actor.getGameMode();
        if (mode == GameMode.SPECTATOR || mode == GameMode.ADVENTURE) {
            return false;
        }
        return actor.getWorld() == world() && actor.getLocation().distanceSquared(before) == 0;
    }

    private static boolean isHoldingSameBrush(org.bukkit.entity.Player actor, ItemStack tool) {
        Object raw = ItemStackUtils.wrap(tool).minecraftItem();
        return ItemStackUtils.wrap(actor.getInventory().getItemInMainHand()).minecraftItem() == raw
                || ItemStackUtils.wrap(actor.getInventory().getItemInOffHand()).minecraftItem() == raw;
    }

    private boolean unchanged(org.bukkit.entity.Player actor, Location before, ImmutableBlockState expected, ItemStack tool) {
        return valid()
                && this.blockEntity.blockState == expected
                && isActorUnchanged(actor, before)
                && isHoldingSameBrush(actor, tool);
    }

    private boolean passesAntiGrief(org.bukkit.entity.Player actor, Location before, Location at, ImmutableBlockState expected, ItemStack tool) {
        if (!BukkitCraftEngine.instance().antiGriefProvider().test(actor, Flag.BREAK, at)) {
            return false;
        }
        if (!unchanged(actor, before, expected, tool)) {
            return false;
        }
        if (!BukkitCraftEngine.instance().antiGriefProvider().test(actor, Flag.INTERACT, at)) {
            return false;
        }
        return unchanged(actor, before, expected, tool);
    }

    // Intermediate strokes within one dust stage have no block event.
    private BlockData proposedState(ImmutableBlockState state, int next, boolean complete) {
        if (complete) return this.behavior.turnsInto.createBlockData();
        if (this.behavior.hasDustedProperty()) {
            state = state.with(state.<Integer>getProperty("dusted"), stage(next));
        }
        return CraftEngineBlocks.getBukkitBlockData(state);
    }

    private void rollLoot(org.bukkit.entity.Player actor, Location at, ItemStack tool) {
        Player cePlayer = BukkitAdaptor.adapt(actor);
        World world = this.blockEntity.world.world();
        ContextHolder holder = ContextHolder.builder()
                .withParameter(DirectContextParameters.POSITION, new WorldPosition(world, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5))
                .withParameter(DirectContextParameters.WORLD, world)
                .withOptionalParameter(DirectContextParameters.PLAYER, cePlayer)
                .withParameter(DirectContextParameters.ITEM_IN_HAND, ItemStackUtils.wrap(tool))
                .build();
        List<Item> items = this.behavior.loot.getRandomItems(holder, world, cePlayer);
        if (items.isEmpty() && this.behavior.emptyPurpurLoot()) {
            net.momirealms.craftengine.core.block.BlockDefinition fallbackBlock =
                    CraftEngineBlocks.byId(net.momirealms.craftengine.core.util.Key.of("kaleidoscope_end:suspicious_end_stone"));
            BrushableBlockBehavior fallback = fallbackBlock == null ? null : BrushableBlockBehavior.from(fallbackBlock.defaultState());
            if (fallback != null) {
                items = fallback.loot.getRandomItems(holder, world, cePlayer);
            }
        }
        if (items.size() > 1) {
            throw new IllegalStateException("Archaeology table must produce at most one stack");
        }
        this.loot = items.isEmpty() ? Item.empty() : items.getFirst().copy();
        this.rolled = true;
        changed();
    }

    static boolean withinReach(Location eye, Location block) {
        double dx = eye.getX() - (block.getX() + 0.5);
        double dy = eye.getY() - (block.getY() + 0.5);
        double dz = eye.getZ() - (block.getZ() + 0.5);
        return eye.getWorld() == block.getWorld() && dx * dx + dy * dy + dz * dz <= 64;
    }

    public boolean brush(long now, org.bukkit.entity.Player actor, Direction direction, ItemStack tool) {
        if (!valid() || !Bukkit.isOwnedByCurrentRegion(actor) || tool.getType() != Material.BRUSH || actor.getWorld() != world()) {
            return false;
        }
        ImmutableBlockState expected = this.blockEntity.blockState;
        Location before = actor.getLocation();
        Location at = location();
        if (!unchanged(actor, before, expected, tool) || !withinReach(actor.getEyeLocation(), at)) {
            return false;
        }
        if (processing) return false;
        processing = true;
        try {
            if (!passesAntiGrief(actor, before, at, expected, tool)) return false;
            ExcavationProgress previous = progress;
            progress = previous.touch(now);
            if (now < previous.readyAt()) return false;

            var pending = progress;
            int next = pending.count() + 1;
            boolean complete = next == ExcavationProgress.REQUIRED;
            BlockData replacement = null;
            if (complete || stage(next) != stage(pending.count())) {
                replacement = proposedState(expected, next, complete);
                var change = new EntityChangeBlockEvent(actor, at.getBlock(), replacement);
                if (!change.callEvent() || pending != progress || !unchanged(actor, before, expected, tool)) return false;
            }
            if (!rolled) rollLoot(actor, at, tool);
            if (pending != progress || !unchanged(actor, before, expected, tool)) return false;
            if (face == null) {
                face = direction;
                appearance = null;
            }
            if (complete) {
                finish(actor, at, replacement);
                return true;
            }
            progress = pending.advance();
            sync();
            return false;
        } finally {
            processing = false;
            if (loaded && progress.count() > 0 && valid()) {
                changed();
                queueDecay();
            }
        }
    }

    private void finish(org.bukkit.entity.Player actor, Location at, BlockData replacement) {
        BlockState previous = at.getBlock().getState();
        var reward = loot;
        var side = face;
        at.getBlock().setBlockData(replacement, true);
        if (!reward.isEmpty()) behavior.platform.dropArchaeologyLoot(at, previous, actor, side, reward);
        at.getWorld().playSound(at, Sound.ITEM_BRUSH_BRUSHING_SAND_COMPLETE, SoundCategory.BLOCKS, 1, 1);
    }

    private void queueDecay() {
        if (!behavior.egg() && progress.count() > 0) schedule(progress.delay(time()));
    }

    public void decay() {
        scheduledAt = 0;
        if (!valid() || behavior.egg() || progress.count() == 0) return;
        var next = progress.decay(time());
        if (next != progress) {
            progress = next;
            if (next.count() == 0) {
                face = null;
                appearance = null;
            }
            sync();
            changed();
        }
        queueDecay();
    }

    private void sync() {
        int dust = stage(progress.count());
        if (this.behavior.hasDustedProperty()) {
            ImmutableBlockState state = this.blockEntity.blockState;
            Property<Integer> property = state.getProperty("dusted");
            if (state.get(property) == dust) {
                return;
            }
            ImmutableBlockState next = state.with(property, dust);
            if (!CraftEngineBlocks.place(location(), next, false)) {
                throw new IllegalStateException("Cannot update archaeology dust state");
            }
            this.blockEntity.setBlockState(next);
            render();
            return;
        }
        if (this.lastDust != dust) {
            render();
        }
    }

    private void render() {
        int dust = stage(progress.count());
        this.lastDust = dust;
        if (dust == 0 || this.loot.isEmpty() || this.face == null) {
            this.display.publish(List.of());
            return;
        }
        if (this.appearance == null) {
            this.appearance = new ItemDisplaySlots.Appearance(
                    this.loot.copyWithCount(1),
                    new Vector3f(0.5f),
                    new Quaternionf().rotationY((float) Math.toRadians(this.face.axis() == Direction.Axis.X ? 176 : 86)),
                    (byte) 8,
                    -1
            );
        }
        this.display.publish(List.of(new ItemDisplaySlots.Draw(this.appearance, previewOffset(this.face, dust))));
    }

    public static Vector3f previewOffset(Direction face, int dust) {
        float offset = dust / 10f * 0.75f;
        return switch (face) {
            case EAST -> new Vector3f(0.23f + offset, 0, 0);
            case WEST -> new Vector3f(-0.25f - offset, 0, 0);
            case UP -> new Vector3f(0, 0.25f + offset, 0);
            case DOWN -> new Vector3f(0, -0.23f - offset, 0);
            case NORTH -> new Vector3f(0, 0, -0.25f - offset);
            case SOUTH -> new Vector3f(0, 0, 0.23f + offset);
        };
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
        this.loaded = true;
        progress = progress.resume(time());
        this.display.activate();
        render();
        if (progress.count() > 0 && !this.behavior.egg()) {
            schedule(1);
        }
    }

    @Override
    public void onUnload() {
        this.loaded = false;
        this.scheduledAt = 0;
        this.display.deactivate();
    }

    @Override
    public void onRemove() {
        onUnload();
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        CompoundTag data = new CompoundTag();
        data.putInt("version", 1);
        data.putInt("brushes", progress.count());
        data.putBoolean("rolled", this.rolled);
        data.putLong("reset_at", progress.decayAt());
        data.putLong("cooldown", progress.readyAt());
        data.putInt("face", this.face == null ? -1 : this.face.ordinal());
        if (!this.loot.isEmpty()) {
            data.putString("loot", com.dirges.kaleidoscope.runtime.util.Items.encodeBytes(ItemStackUtils.getBukkitStack(this.loot)));
        }
        tag.put(DATA, data);
    }

    private static void validateSavedState(CompoundTag data, int count, int direction, boolean wasRolled, String encoded) {
        boolean invalidVersion = data.getInt("version", 1) != 1;
        boolean invalidRange = count < 0 || count > 9 || direction < -1 || direction >= DIRECTIONS.length || encoded.length() > 131072;
        boolean invalidConsistency = (!wasRolled && !encoded.isEmpty()) || (count > 0 && (!wasRolled || direction < 0));
        boolean invalidTimers = data.getLong("reset_at", 0) < 0 || data.getLong("cooldown", 0) < 0;
        if (invalidVersion || invalidRange || invalidConsistency || invalidTimers) {
            throw new IllegalArgumentException("Invalid archaeology saved state");
        }
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        CompoundTag data = tag.getCompound(DATA);
        if (data == null) {
            return;
        }
        int count = data.getInt("brushes", 0);
        int direction = data.getInt("face", -1);
        boolean wasRolled = data.getBoolean("rolled", false);
        String encoded = data.getString("loot", "");
        validateSavedState(data, count, direction, wasRolled, encoded);
        Item value = encoded.isEmpty() ? Item.empty() : ItemStackUtils.wrap(com.dirges.kaleidoscope.runtime.util.Items.decodeBytes(encoded, 131072));
        if (!value.isEmpty() && (value.count() < 1 || value.count() > 64)) {
            throw new IllegalArgumentException("Invalid archaeology loot count");
        }
        progress = new ExcavationProgress(count, data.getLong("reset_at", 0), data.getLong("cooldown", 0));
        this.face = direction < 0 ? null : DIRECTIONS[direction];
        this.rolled = wasRolled;
        this.loot = value;
        this.appearance = null;
    }

    public void copyFrom(CompoundTag tag) {
        loadCustomData(tag);
        changed();
        if (this.loaded) {
            render();
        }
    }

    public static BrushableBlockController at(Location at) {
        if (!at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4) || !Bukkit.isOwnedByCurrentRegion(at)) {
            return null;
        }
        ImmutableBlockState state = CraftEngineBlocks.getCustomBlockState(at.getBlock());
        if (BrushableBlockBehavior.from(state) == null) {
            return null;
        }
        BlockEntity entity = BukkitAdaptor.adapt(at.getWorld()).storageWorld()
                .getBlockEntityAtIfLoaded(new BlockPos(at.getBlockX(), at.getBlockY(), at.getBlockZ()), true);
        return entity == null ? null : entity.controller.get(BrushableBlockController.class, 0);
    }
}
