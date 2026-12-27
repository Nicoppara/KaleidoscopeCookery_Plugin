package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.core.util.Direction;
import java.util.*;

public final class StoolCollision {
    public record Box(double x,double y,double z,double maxX,double maxY,double maxZ) { }
    private static final List<Box> NORTH=List.of(new Box(5,0,5,11,2,11),new Box(7,1,7,9,12,9),new Box(2,12,3,14,15,14),new Box(2,15,11,14,21,14));
    private static final List<Box> SOUTH = rotate(Direction.SOUTH);
    private static final List<Box> EAST = rotate(Direction.EAST);
    private static final List<Box> WEST = rotate(Direction.WEST);

    private StoolCollision(){ }
    public static List<Box> boxes(Direction facing) {
        return switch (facing) {
            case SOUTH -> SOUTH;
            case EAST -> EAST;
            case WEST -> WEST;
            default -> NORTH;
        };
    }

    private static List<Box> rotate(Direction facing) {
        return NORTH.stream().map(box->switch(facing){
            case SOUTH->new Box(16-box.maxX,box.y,16-box.maxZ,16-box.x,box.maxY,16-box.z);
            case EAST->new Box(16-box.maxZ,box.y,box.x,16-box.z,box.maxY,box.maxX);
            case WEST->new Box(box.z,box.y,16-box.maxX,box.maxZ,box.maxY,16-box.x);
            default->box;
        }).toList();
    }
    public static float facingYaw(Direction facing){return switch(facing){case EAST->-90;case SOUTH->0;case WEST->90;default->180;};}
    public static float rotation(float bodyYaw) {
        if(!Float.isFinite(bodyYaw))throw new IllegalArgumentException("Invalid stool body yaw");
        double value=(180d-bodyYaw)%360;return (float)(value>=180?value-360:value< -180?value+360:value);
    }
}
