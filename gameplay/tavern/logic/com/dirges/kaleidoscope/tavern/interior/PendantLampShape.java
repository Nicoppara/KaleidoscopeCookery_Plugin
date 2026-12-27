package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.core.util.Direction;

public final class PendantLampShape {
    public record Box(double x,double y,double z,double maxX,double maxY,double maxZ) { }
    private PendantLampShape(){ }
    private static final Box UPPER_X = new Box(5,0,1,11,16,15);
    private static final Box LOWER_X = new Box(5,1,1,11,16,15);
    private static final Box UPPER_Z = new Box(1,0,5,15,16,11);
    private static final Box LOWER_Z = new Box(1,1,5,15,16,11);

    public static Box outline(Direction facing, boolean upper) {
        if (facing.axis() == Direction.Axis.X) return upper ? UPPER_X : LOWER_X;
        return upper ? UPPER_Z : LOWER_Z;
    }
}
