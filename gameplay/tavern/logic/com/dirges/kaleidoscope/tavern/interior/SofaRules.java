package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.core.util.Direction;
import java.util.*;

/** Original IConnectionBlock rules and sofa geometry; the behavior keeps the two connection families separate. */
public final class SofaRules {
    public static final Set<String> CONNECTIONS=Set.of("single","left","right","middle","left_corner","right_corner");
    public record Neighbor(Direction facing,String connection) { }
    public record Box(double x,double y,double z,double maxX,double maxY,double maxZ) { }
    private SofaRules(){ }
    // ItemDisplay rotates the model by 180 degrees around Y before applying entity yaw.
    public static Direction furnitureFacing(float yaw) {
        return switch (Math.floorMod(Math.round(yaw / 90f), 4)) {
            case 0 -> Direction.SOUTH;
            case 1 -> Direction.WEST;
            case 2 -> Direction.NORTH;
            default -> Direction.EAST;
        };
    }
    public static String connection(Direction facing,Neighbor left,Neighbor right,Neighbor front){
        boolean a=left!=null&&(left.facing==facing||left.facing==facing.counterClockWise()&&Set.of("single","right","right_corner").contains(left.connection));
        boolean b=right!=null&&(right.facing==facing||right.facing==facing.clockWise()&&Set.of("single","left","left_corner").contains(right.connection));
        if(a&&b)return "middle";
        if(front!=null&&front.facing==facing.clockWise()&&!front.connection.equals("left_corner"))return b?"left":"right_corner";
        if(front!=null&&front.facing==facing.counterClockWise()&&!front.connection.equals("right_corner"))return a?"right":"left_corner";
        return a?"right":b?"left":"single";
    }
    public static boolean update(Direction facing,String connection,Direction side){
        if(connection.equals("left_corner")&&side==facing.clockWise()||connection.equals("right_corner")&&side==facing.counterClockWise())return false;
        return side==facing||side==facing.clockWise()||side==facing.counterClockWise();
    }
    public static List<Box> boxes(Direction facing,String connection){
        var parts=new ArrayList<Box>();parts.add(new Box(0,0,0,16,8,16));
        parts.add(switch(facing){case SOUTH->new Box(0,8,0,16,18,5);case EAST->new Box(0,8,0,5,18,16);case WEST->new Box(11,8,0,16,18,16);default->new Box(0,8,11,16,18,16);});
        if(connection.equals("left_corner")||connection.equals("right_corner")){
            boolean left=connection.equals("left_corner");
            parts.add(switch(facing){
                case SOUTH->left?new Box(0,8,0,5,18,16):new Box(11,8,0,16,18,16);
                case EAST->left?new Box(0,8,11,16,18,16):new Box(0,8,0,16,18,5);
                case WEST->left?new Box(0,8,0,16,18,5):new Box(0,8,11,16,18,16);
                default->left?new Box(11,8,0,16,18,16):new Box(0,8,0,5,18,16);
            });
        }
        return List.copyOf(parts);
    }
}
