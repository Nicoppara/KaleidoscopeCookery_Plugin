package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.core.util.Direction;
import java.util.List;

/** The two source step boxes per half, including the open space behind the upper steps. */
public final class LadderCollision {
    public record Box(double x,double y,double z,double maxX,double maxY,double maxZ) { }
    private LadderCollision(){ }
    private record Steps(List<Box> lower, List<Box> upper) {}

    private static final Steps SOUTH = new Steps(
            List.of(new Box(0,0,0,16,16,12),new Box(0,0,12,16,8,16)),
            List.of(new Box(0,0,0,16,16,4),new Box(0,0,4,16,8,8)));
    private static final Steps EAST = new Steps(
            List.of(new Box(0,0,0,12,16,16),new Box(12,0,0,16,8,16)),
            List.of(new Box(0,0,0,4,16,16),new Box(4,0,0,8,8,16)));
    private static final Steps WEST = new Steps(
            List.of(new Box(4,0,0,16,16,16),new Box(0,0,0,4,8,16)),
            List.of(new Box(12,0,0,16,16,16),new Box(8,0,0,12,8,16)));
    private static final Steps NORTH = new Steps(
            List.of(new Box(0,0,4,16,16,16),new Box(0,0,0,16,8,4)),
            List.of(new Box(0,0,12,16,16,16),new Box(0,0,8,16,8,12)));

    public static List<Box> boxes(Direction facing, boolean upper) {
        Steps steps = switch (facing) {
            case SOUTH -> SOUTH;
            case EAST -> EAST;
            case WEST -> WEST;
            default -> NORTH;
        };
        return upper ? steps.upper : steps.lower;
    }
}
