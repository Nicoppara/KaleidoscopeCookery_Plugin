package com.dirges.kaleidoscope.cookery.furnishing;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.entity.furniture.*;
import net.momirealms.craftengine.core.entity.furniture.behavior.*;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;

/** Only the owning region changes a bench. Neighbours exchange immutable grid positions. */
final class BambooBenches implements AutoCloseable {
    private record Cell(UUID world, int x, double y, int z, Direction facing) {
        Cell side(Direction side) {
            var delta = side.vector();
            return new Cell(world, x + delta.x(), y, z + delta.z(), facing);
        }
    }

    private final ConcurrentHashMap<Cell, Bench> grid = new ConcurrentHashMap<>();
    private final ModulePlugin plugin;
    private final DiningFurniture dining;
    private volatile boolean closed;

    BambooBenches(ModulePlugin plugin, DiningFurniture dining) {
        this.plugin = plugin;
        this.dining = dining;
    }

    FurnitureBehaviorTemplate template(FurnitureDefinition definition) {
        return new FurnitureBehaviorTemplate(definition) {
            @Override public FurnitureController createController(Furniture furniture) {
                return new Bench(furniture);
            }
        };
    }

    private final class Bench extends FurnitureController {
        private final AtomicBoolean scheduled = new AtomicBoolean();
        private volatile Cell cell;
        private boolean locked;
        private ItemDisplay seat;
        private boolean mounting;

        Bench(Furniture furniture) { super(furniture); }

        @Override public void loadCustomData(CompoundTag tag) { locked = tag.getBoolean("locked", false); }
        @Override public void saveCustomData(CompoundTag tag) { tag.putBoolean("locked", locked); }

        @Override public void onPlace(Player player) {
            if (player == null || !player.isSecondaryUseActive()) return;
            locked = true;
            furniture.setUnsaved();
            if (cell != null) {
                grid.remove(cell, this);
                notifySides(cell);
                refresh();
            }
        }

        @Override public void onLoad() {
            if (closed) return;
            var at = ((BukkitFurniture) furniture).location();
            var facing = switch (Math.floorMod(Math.round(furniture.position().yRot / 90f), 4)) {
                case 0 -> Direction.SOUTH;
                case 1 -> Direction.WEST;
                case 2 -> Direction.NORTH;
                default -> Direction.EAST;
            };
            cell = new Cell(at.getWorld().getUID(), at.getBlockX(), at.getY(), at.getBlockZ(), facing);
            if (!locked) {
                grid.put(cell, this);
                notifySides(cell);
            }
            refresh();
        }

        private void notifySides(Cell at) {
            var left = grid.get(at.side(at.facing.clockWise()));
            var right = grid.get(at.side(at.facing.counterClockWise()));
            if (left != null) left.refresh();
            if (right != null) right.refresh();
        }

        private void refresh() {
            if (closed || cell == null || !plugin.isEnabled() || !scheduled.compareAndSet(false, true)) return;
            var entity = (Entity) furniture.metaDataEntity.platformEntity();
            var task = ModuleTasks.entity(entity).run(plugin, ignored -> {
                scheduled.set(false);
                Cell at = cell;
                if (closed || at == null || !furniture.isValid() || !Bukkit.isOwnedByCurrentRegion(entity)) return;
                boolean left = !locked && grid.containsKey(at.side(at.facing.counterClockWise()));
                boolean right = !locked && grid.containsKey(at.side(at.facing.clockWise()));
                String next = left ? (right ? "middle" : "left") : (right ? "right" : "ground");
                if (!next.equals(furniture.currentVariant().name()) && furniture.setVariant(next, true))
                    furniture.setUnsaved();
            }, () -> scheduled.set(false));
            if (task == null) scheduled.set(false);
        }

        @Override public void onUnload() {
            var at = cell;
            cell = null;
            if (at != null && grid.remove(at, this)) notifySides(at);
            dining.release(seat);
            seat = null;
        }

        @Override public void preRemove(Player player) { onUnload(); }

        @Override public InteractionResult useOnFurniture(FurnitureHitBox box, InteractEntityContext context) {
            if (context.getPlayer() == null || context.getHand() != InteractionHand.MAIN_HAND
                    || context.getPlayer().isSecondaryUseActive()) return InteractionResult.PASS;
            var player = (org.bukkit.entity.Player) context.getPlayer().platformPlayer();
            Cell at = cell;
            if (closed || mounting || at == null || !furniture.isValid() || player.getGameMode() == GameMode.SPECTATOR
                    || !player.getWorld().getUID().equals(at.world) || seat != null && seat.isValid())
                return InteractionResult.FAIL;
            mounting = true;
            try {
                seat = dining.sit(new Location(player.getWorld(), at.x, at.y, at.z), at.facing, player,
                        () -> cell == at && furniture.isValid());
                return seat == null ? InteractionResult.FAIL : InteractionResult.SUCCESS_AND_CANCEL;
            } finally {
                mounting = false;
            }
        }
    }

    @Override public void close() {
        closed = true;
        grid.clear();
    }
}
