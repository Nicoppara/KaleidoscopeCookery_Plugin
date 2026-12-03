package net.kaleidoscope.cookery.millstone;

import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurnitureManager;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.core.MutableBlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.EntityGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelHeightAccessorProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidStateProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.CollisionContextProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.VoxelShapeProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

import java.util.Arrays;
import java.util.List;

final class MillstoneTrack {
    static final int STEPS = 120;
    static final double RADIUS = 2.50;
    private static final double SIDE = -.50;
    private static final double STEP_HEIGHT = .51;
    private static final double REACH_Y = 1.01;
    private static final double WIDTH = .64;
    private static final double HEIGHT = 1.55;
    private static final double EPSILON = 1e-5;
    private static final Cell UNAVAILABLE = new Cell(true, List.of());

    private double width = WIDTH;
    private double bodyHeight = HEIGHT;
    private double radius = 4;
    private final Furniture furniture;
    private final WorldPosition center;
    private final Object level;
    private final double baseAngle;
    private final Pose[] poses = new Pose[STEPS];
    private Pose[] flatPoses;

    MillstoneTrack(Furniture furniture, WorldPosition center) {
        this.furniture = furniture;
        this.center = center;
        level = center.world().minecraftWorld();
        baseAngle = Math.toRadians(-center.yRot());
    }

    double radius() { return radius; }

    double upperReach() { return Math.ceil(REACH_Y + bodyHeight); }

    void refresh(MillstoneAnimal animal) {
        width = Math.max(WIDTH, animal.halfWidth());
        bodyHeight = Math.max(HEIGHT, animal.height());
        radius = Math.max(4, Math.ceil(Math.hypot(RADIUS, SIDE) + width));
        var height = LevelHeightAccessorProxy.INSTANCE;
        int ceiling = height.getMaxY(level) + 1;
        int minY = Math.max(height.getMinY(level), (int) Math.floor(center.y - REACH_Y) - 1);
        int maxY = Math.min(ceiling - 1, (int) Math.floor(center.y + REACH_Y + bodyHeight));
        if (minY > maxY) {
            Arrays.fill(poses, null);
            return;
        }
        var cells = new Cells(minY, maxY);
        Object area = AABBProxy.INSTANCE.newInstance(center.x - radius, minY, center.z - radius,
                center.x + radius, maxY + 1d, center.z + radius);
        var blockers = EntityGetterProxy.INSTANCE.getEntities(level, null, area, this::isOtherCollider);
        var bounds = AABBProxy.INSTANCE;
        Object[] furnitureBoxes = new Object[blockers.size()];
        for (int i = 0; i < blockers.size(); i++) furnitureBoxes[i] = EntityProxy.INSTANCE.getBoundingBox(blockers.get(i));
        for (int index = 0; index < STEPS; index++) {
            Pose flat = flat(index);
            double floor = floorAt(cells, flat.x(), flat.z(), ceiling);
            if (Double.isFinite(floor)) {
                for (Object box : furnitureBoxes) {
                    if (bounds.getMinY(box) < floor + bodyHeight && bounds.getMaxY(box) > floor + EPSILON
                            && overlaps(box, 0, 0, flat.x(), flat.z(), width)) {
                        floor = Double.NaN;
                        break;
                    }
                }
            }
            poses[index] = Double.isFinite(floor)
                    ? new Pose(flat.x(), floor, flat.z(), flat.angle(), flat.yaw(), MillstoneArm.tilt(floor - center.y))
                    : null;
        }
    }

    private boolean isOtherCollider(Object entity) {
        var owner = BukkitFurnitureManager.instance().loadedFurnitureByColliderEntityId(EntityProxy.INSTANCE.getId(entity));
        return owner != null && owner != furniture && HardCollision.INSTANCE.canBeCollidedWith(entity, null);
    }

    Pose flat(int step) {
        if (flatPoses == null) flatPoses = new Pose[STEPS];
        Pose pose = flatPoses[step];
        if (pose == null) flatPoses[step] = pose = flatPose(step);
        return pose;
    }

    private Pose flatPose(int step) {
        double angle = baseAngle + step * (Math.PI * 2 / STEPS);
        double sin = Math.sin(angle);
        double cos = Math.cos(angle);
        double x = center.x - RADIUS * cos + SIDE * sin;
        double z = center.z + RADIUS * sin + SIDE * cos;
        double tangentX = RADIUS * sin + SIDE * cos;
        double tangentZ = RADIUS * cos - SIDE * sin;
        return new Pose(x, center.y, z, (float) angle, (float) Math.toDegrees(Math.atan2(-tangentX, tangentZ)), 0);
    }

    Pose pose(int step) {
        return poses[step];
    }

    boolean canStep(Pose from, Pose to) {
        return to != null && Math.abs(from.y() - to.y()) <= STEP_HEIGHT;
    }

    private double floorAt(Cells cells, double x, double z, int ceiling) {
        int x0 = (int) Math.floor(x - width), x1 = (int) Math.floor(x + width);
        int z0 = (int) Math.floor(z - width), z1 = (int) Math.floor(z + width);
        int y0 = cells.minY;
        int y1 = cells.maxY;
        double floor = Double.NEGATIVE_INFINITY;
        for (int columnX = x0; columnX <= x1; columnX++) {
            for (int columnZ = z0; columnZ <= z1; columnZ++) {
                for (int y = y0; y <= y1; y++) {
                    Cell cell = cells.at(columnX, y, columnZ);
                    if (cell == UNAVAILABLE) {
                        return Double.NaN;
                    }
                    for (Object box : cell.boxes()) {
                        double top = y + AABBProxy.INSTANCE.getMaxY(box);
                        if (top <= center.y + REACH_Y && top > floor && overlaps(box, columnX, columnZ, x, z, width)) {
                            floor = top;
                        }
                    }
                }
            }
        }
        if (floor < center.y - REACH_Y || floor + bodyHeight > ceiling) {
            return Double.NaN;
        }
        for (int columnX = x0; columnX <= x1; columnX++) {
            for (int columnZ = z0; columnZ <= z1; columnZ++) {
                for (int y = (int) Math.floor(floor); y <= y1; y++) {
                    Cell cell = cells.at(columnX, y, columnZ);
                    if (cell.fluid() && y < floor + bodyHeight && y + 1 > floor + EPSILON) {
                        return Double.NaN;
                    }
                    for (Object box : cell.boxes()) {
                        var bounds = AABBProxy.INSTANCE;
                        if (y + bounds.getMinY(box) < floor + bodyHeight && y + bounds.getMaxY(box) > floor + EPSILON
                                && overlaps(box, columnX, columnZ, x, z, width)) {
                            return Double.NaN;
                        }
                    }
                }
            }
        }
        return floor;
    }

    private Cell readCell(Object pos) {
        Object state = BlockGetterProxy.INSTANCE.getBlockStateIfLoaded(level, pos);
        if (state == null) {
            return UNAVAILABLE;
        }
        var blocks = BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE;
        Object shape = blocks.getCollisionShape(state, level, pos, CollisionContextProxy.INSTANCE.empty());
        boolean fluid = FluidStateProxy.INSTANCE.getAmount(blocks.getFluidState(state)) > 0;
        return new Cell(fluid, VoxelShapeProxy.INSTANCE.isEmpty(shape) ? List.of() : Shape.INSTANCE.toAabbs(shape));
    }

    private static boolean overlaps(Object box, int cellX, int cellZ, double x, double z, double margin) {
        var bounds = AABBProxy.INSTANCE;
        return cellX + bounds.getMinX(box) < x + margin && cellX + bounds.getMaxX(box) > x - margin
                && cellZ + bounds.getMinZ(box) < z + margin && cellZ + bounds.getMaxZ(box) > z - margin;
    }

    record Pose(double x, double y, double z, float angle, float yaw, float tilt) {}
    private final class Cells {
        private final int minX = (int) Math.floor(center.x - radius);
        private final int minZ = (int) Math.floor(center.z - radius);
        private final int depth = (int) Math.floor(center.z + radius) - minZ + 1;
        private final int minY, maxY, height;
        private final Cell[] data;
        private final Object queryPos = MutableBlockPosProxy.INSTANCE.newInstance();

        private Cells(int minY, int maxY) {
            this.minY = minY;
            this.maxY = maxY;
            height = maxY - minY + 1;
            data = new Cell[((int) Math.floor(center.x + radius) - minX + 1) * depth * height];
        }

        private Cell at(int x, int y, int z) {
            int index = ((x - minX) * depth + z - minZ) * height + y - minY;
            Cell cell = data[index];
            if (cell == null) {
                MutableBlockPosProxy.INSTANCE.setWithOffset(queryPos, BlockPosProxy.ZERO, x, y, z);
                data[index] = cell = readCell(queryPos);
            }
            return cell;
        }
    }

    @ReflectionProxy(name = "net.minecraft.world.entity.Entity")
    public interface HardCollision {
        HardCollision INSTANCE = ASMProxyFactory.create(HardCollision.class);

        @MethodInvoker(name = "canBeCollidedWith")
        boolean canBeCollidedWith(Object entity, @Type(name = "net.minecraft.world.entity.Entity") Object other);
    }
    private record Cell(boolean fluid, List<Object> boxes) {}

    @ReflectionProxy(name = "net.minecraft.world.phys.shapes.VoxelShape")
    public interface Shape {
        Shape INSTANCE = ASMProxyFactory.create(Shape.class);

        @MethodInvoker(name = "toAabbs")
        List<Object> toAabbs(Object shape);
    }
}
