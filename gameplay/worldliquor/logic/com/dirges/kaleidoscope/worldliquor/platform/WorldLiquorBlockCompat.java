package com.dirges.kaleidoscope.worldliquor.platform;

import com.dirges.kaleidoscope.worldliquor.cellar.WorldLiquorBlockBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.CreatureSpawnEvent;

/** Multi-version (1.21.1-26.4.1) NMS bridge for World Liquor blocks and directional chair seats. */
public final class WorldLiquorBlockCompat implements WorldLiquorBlockBridge {
    // The server uses a dummy world to check bucket pickup before the real event.
    private static boolean preview(LevelAccessor world) {
        return switch (world.getClass().getName()) {
            case "org.bukkit.craftbukkit.util.DummyLevelAccessor",
                 "org.bukkit.craftbukkit.util.DummyGeneratorAccess" -> true;
            default -> false;
        };
    }

    public WorldLiquorBlockCompat() { }

    @Override
    public Entity mountWorldLiquorChairSeat(Player actor, double x, int blockY, double z) {
        if (!Bukkit.isOwnedByCurrentRegion(actor) || !actor.isValid() || actor.isInsideVehicle()) return null;
        var origin = actor.getWorld();
        int cx = Mth.floor(x) >> 4, cz = Mth.floor(z) >> 4;
        if (!Bukkit.isOwnedByCurrentRegion(origin, cx, cz) || !origin.isChunkLoaded(cx, cz)) return null;
        var rider = ((CraftPlayer) actor).getHandle();
        if (!(((net.minecraft.world.entity.Entity) rider).level() instanceof ServerLevel world)) return null;
        var seat = new WorldLiquorChairSeatEntity(world);
        seat.setPos(x, blockY + .9, z);
        seat.setYRot(0);
        seat.setXRot(0);
        var entity = seat.getBukkitEntity();
        entity.setPersistent(false);
        if (!world.addFreshEntity(seat, CreatureSpawnEvent.SpawnReason.CUSTOM)) return null;
        boolean attached = false;
        try {
            // Spawning runs plugin callbacks which may move or mount the rider.
            attached = Bukkit.isOwnedByCurrentRegion(actor) && actor.isValid() && actor.getWorld() == origin
                    && !actor.isInsideVehicle() && Bukkit.isOwnedByCurrentRegion(entity) && entity.isValid()
                    && entity.addPassenger(actor);
            return attached ? entity : null;
        } finally {
            if (!attached && Bukkit.isOwnedByCurrentRegion(entity)) seat.discard();
        }
    }

    @Override
    public void beforeRemoveWorldLiquorChairSeat(Entity entity) {
        if (entity instanceof CraftEntity craft && craft.getHandle() instanceof WorldLiquorChairSeatEntity) {
            entity.eject();
        }
    }

    @Override
    public boolean isRedstoneConductor(Object level, Object pos) {
        Object above = LocationUtils.above(pos);
        BlockState state = (BlockState) BlockGetterProxy.INSTANCE.getBlockState(level, above);
        return state.isRedstoneConductor((BlockGetter) level, (BlockPos) above);
    }

    @Override
    public Object pickupFixedChairWater(Object[] args) {
        // Keep the serialized waterlogged=true/false tokens but bypass CE's automatically appended Boolean behavior.
        // The BucketPickup signature is (rider, world, pos, current state).
        if (args.length != 4 || !(args[1] instanceof LevelAccessor world)
                || !(args[2] instanceof BlockPos pos) || !(args[3] instanceof BlockState raw)) {
            return ItemStack.EMPTY;
        }
        var state = BlockStateUtils.getNullableCustomBlockState(raw);
        if (state == null || !state.owner().value().id().asString().startsWith("kaleidoscope_world_liquor:bar_stool_")) {
            return ItemStack.EMPTY;
        }
        var legacy = state.<String>getProperty("waterlogged");
        if (legacy == null || !"true".equals(state.get(legacy))) {
            return ItemStack.EMPTY;
        }
        // CraftBukkit asks with a read-only singleton before firing the real bucket-fill event.
        if (preview(world)) {
            return new ItemStack(Items.WATER_BUCKET);
        }
        if (world.getBlockState(pos) != raw) {
            return ItemStack.EMPTY;
        }
        var dry = (BlockState) state.with(legacy, "false").customBlockState().minecraftState();
        return world.setBlock(pos, dry, 3) ? new ItemStack(Items.WATER_BUCKET) : ItemStack.EMPTY;
    }

    private static final class WorldLiquorChairSeatEntity extends Display.ItemDisplay {
        private static final Direction[] EXIT_ORDER = {
                Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST
        };

        @SuppressWarnings("unchecked")
        private WorldLiquorChairSeatEntity(ServerLevel world) {
            super((EntityType<Display.ItemDisplay>) EntityTypesProxy.ITEM_DISPLAY, world);
        }

        @Override
        public Vec3 getDismountLocationForPassenger(LivingEntity rider) {
            AABB boundingBox = rider.getBoundingBox();
            Vec3 mountedAt = rider.position();
            double x = getX(), y = getY(), z = getZ();
            for (Direction direction : EXIT_ORDER) {
                double exitX = x + direction.getStepX(), exitZ = z + direction.getStepZ();
                AABB moved = boundingBox.move(exitX - mountedAt.x, y - mountedAt.y, exitZ - mountedAt.z);
                // Native exits are synchronous. Do not read a foreign/unloaded chunk, and do not
                // prefer a later direction when the higher-priority one could not be checked.
                if (!collisionNeighborhoodReadable(moved)) {
                    return super.getDismountLocationForPassenger(rider);
                }
                if (level().noCollision(rider, moved)) {
                    return new Vec3(exitX, y + .1, exitZ);
                }
            }
            return super.getDismountLocationForPassenger(rider);
        }

        private boolean collisionNeighborhoodReadable(AABB box) {
            // Collision traversal can include neighboring shapes outside the precise box.
            var world = getBukkitEntity().getWorld();
            for (int x = Mth.floor(box.minX - 1.000001) >> 4, maxX = Mth.floor(box.maxX + 1.000001) >> 4; x <= maxX; x++) {
                for (int z = Mth.floor(box.minZ - 1.000001) >> 4, maxZ = Mth.floor(box.maxZ + 1.000001) >> 4; z <= maxZ; z++) {
                    if (!Bukkit.isOwnedByCurrentRegion(world, x, z) || !world.isChunkLoaded(x, z)) {
                        return false;
                    }
                }
            }
            return true;
        }

        @Override
        public void tick() {
            super.tick();
            if (this.tickCount > 1 && getPassengers().isEmpty()) {
                discard();
            }
        }
    }
}
