package net.kaleidoscope.cookery.millstone;

import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidStateProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.CollisionContextProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.VoxelShapeProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

    private final WorldPosition center;
    private final double baseAngle;
    private final Pose[] poses = new Pose[STEPS];

    MillstoneTrack(WorldPosition center) {
        this.center = center;
        baseAngle = Math.toRadians(-center.yRot());
    }

    void refresh() {
        var cells = new HashMap<CellPos, Cell>();
        for (int index = 0; index < STEPS; index++) {
            Pose flat = flat(index);
            double floor = floorAt(cells, flat.x(), flat.z());
            poses[index] = Double.isFinite(floor)
                    ? new Pose(flat.x(), floor, flat.z(), flat.angle(), flat.yaw(), (float) Math.atan2(floor - center.y, RADIUS))
                    : null;
        }
    }

    Pose flat(int step) {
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

    private double floorAt(Map<CellPos, Cell> cells, double x, double z) {
        int x0 = (int) Math.floor(x - WIDTH), x1 = (int) Math.floor(x + WIDTH);
        int z0 = (int) Math.floor(z - WIDTH), z1 = (int) Math.floor(z + WIDTH);
        int y0 = (int) Math.floor(center.y - REACH_Y) - 1;
        int y1 = (int) Math.floor(center.y + REACH_Y + HEIGHT);
        double floor = Double.NEGATIVE_INFINITY;
        for (int columnX = x0; columnX <= x1; columnX++) {
            for (int columnZ = z0; columnZ <= z1; columnZ++) {
                for (int y = y0; y <= y1; y++) {
                    Cell cell = cells.computeIfAbsent(new CellPos(columnX, y, columnZ), this::readCell);
                    if (cell == UNAVAILABLE) {
                        return Double.NaN;
                    }
                    for (Object box : cell.boxes()) {
                        double top = y + AABBProxy.INSTANCE.getMaxY(box);
                        if (top <= center.y + REACH_Y && top > floor && overlaps(box, columnX, columnZ, x, z, WIDTH)) {
                            floor = top;
                        }
                    }
                }
            }
        }
        if (floor < center.y - REACH_Y) {
            return Double.NaN;
        }
        for (int columnX = x0; columnX <= x1; columnX++) {
            for (int columnZ = z0; columnZ <= z1; columnZ++) {
                for (int y = (int) Math.floor(floor); y <= y1; y++) {
                    Cell cell = cells.get(new CellPos(columnX, y, columnZ));
                    if (cell.fluid() && y < floor + HEIGHT && y + 1 > floor + EPSILON) {
                        return Double.NaN;
                    }
                    for (Object box : cell.boxes()) {
                        var bounds = AABBProxy.INSTANCE;
                        if (y + bounds.getMinY(box) < floor + HEIGHT && y + bounds.getMaxY(box) > floor + EPSILON
                                && overlaps(box, columnX, columnZ, x, z, WIDTH)) {
                            return Double.NaN;
                        }
                    }
                }
            }
        }
        return floor;
    }

    private Cell readCell(CellPos cell) {
        var world = center.world();
        var cw = (org.bukkit.World) world.platformWorld();
        if (cell.y() < cw.getMinHeight() || cell.y() >= cw.getMaxHeight()) {
            return UNAVAILABLE;
        }
        Object level = world.minecraftWorld();
        Object pos = BlockPosProxy.INSTANCE.newInstance(cell.x(), cell.y(), cell.z());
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
    private record CellPos(int x, int y, int z) {}
    private record Cell(boolean fluid, List<Object> boxes) {}

    @ReflectionProxy(name = "net.minecraft.world.phys.shapes.VoxelShape")
    public interface Shape {
        Shape INSTANCE = ASMProxyFactory.create(Shape.class);

        @MethodInvoker(name = "toAabbs")
        List<Object> toAabbs(Object shape);
    }
}
