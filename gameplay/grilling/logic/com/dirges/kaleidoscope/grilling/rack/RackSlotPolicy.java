package com.dirges.kaleidoscope.grilling.rack;

import net.momirealms.craftengine.core.util.Direction;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.List;

public final class RackSlotPolicy {
    public static final int SIZE=9;
    private RackSlotPolicy(){ }
    public static boolean accepts(int slot,boolean seasoning,boolean tool){return slot>=0&&slot<SIZE&&(slot<5?seasoning:tool);}
    public static int spiceLevel(List<Boolean> occupied){if(occupied.size()!=SIZE)throw new IllegalArgumentException("Expected nine cells");int count=0;for(int i=0;i<5;i++)if(occupied.get(i))count++;return Math.min(4,count);}
    public static boolean category(boolean oilA,boolean oilB,boolean seasoningA,boolean seasoningB,boolean toolA,boolean toolB,boolean sameId,boolean sameComponents) {
        if(oilA&&oilB)return sameId;
        if(seasoningA&&seasoningB)return true;
        if(toolA&&toolB)return sameId;
        return sameComponents;
    }
    public record Pose(Vector3f translation,Quaternionf rotation) { }
    public static Pose hook(Direction facing,int index) {
        if(index<0||index>=3)throw new IllegalArgumentException("Only the first three occupied tool cells are rendered by source");
        float yaw=switch(facing){case WEST->-(float)Math.PI/2;case NORTH->-(float)Math.PI;case EAST->-3*(float)Math.PI/2;default->0;};
        var root=new Quaternionf().rotateY(yaw);
        return new Pose(new Vector3f(index==0?-.284f:index==1?0:.278f,-.5f,-.30f).rotateY(yaw),
                root.rotateX(-(float)Math.PI).rotateY((float)Math.toRadians(25)).rotateZ(-(float)Math.PI/4));
    }
    public record Box(double x,double y,double z,double maxX,double maxY,double maxZ) { }
    private static final Box NORTH = new Box(1,5,11,15,14,16);
    private static final Box SOUTH = new Box(1,5,0,15,14,5);
    private static final Box EAST = new Box(0,5,1,5,14,15);
    private static final Box WEST = new Box(11,5,1,16,14,15);

    public static Box shape(Direction facing) {
        return switch (facing) {
            case SOUTH -> SOUTH;
            case EAST -> EAST;
            case WEST -> WEST;
            default -> NORTH;
        };
    }
}
