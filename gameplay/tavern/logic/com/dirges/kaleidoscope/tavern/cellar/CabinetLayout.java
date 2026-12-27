package com.dirges.kaleidoscope.tavern.cellar;

import net.momirealms.craftengine.core.util.Direction;

public final class CabinetLayout {
    public record Layout(float x,float y,float z,float yaw,float scale) { }
    private CabinetLayout() { }
    public static boolean left(Direction facing,double x,double z) {
        return switch(facing){case NORTH->x>.5;case SOUTH->x<.5;case EAST->z<.5;case WEST->z>.5;default->false;};
    }
    public static int target(boolean insert,boolean clickedLeft,boolean leftFilled,boolean rightFilled,boolean wide,boolean irregular) {
        if (wide) return !insert && leftFilled ? 0 : -1;
        if (insert && irregular) return leftFilled || rightFilled ? -1 : 0;
        boolean leftAvailable = leftFilled != insert;
        boolean rightAvailable = rightFilled != insert;
        if (clickedLeft && leftAvailable) return 0;
        if (rightAvailable) return 1;
        return leftAvailable ? 0 : -1;
    }
    public static boolean acceptsSlot(int slot,boolean irregular,boolean wide,boolean leftFilled,boolean rightFilled) {
        if(slot<0||slot>1||wide)return false;
        if(irregular)return slot==0&&!leftFilled&&!rightFilled;
        return slot==0?!leftFilled:!rightFilled;
    }
    public static int signal(boolean left,boolean right,boolean wide){return wide&&left?3:(left?1:0)+(right?1:0);}
    static final java.util.List<Direction> HORIZONTAL = java.util.List.of(
            Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST);

    static int facingIndex(Direction facing) {
        return switch (facing) {
            case NORTH -> 0;
            case SOUTH -> 1;
            case EAST -> 2;
            case WEST -> 3;
            default -> throw new IllegalArgumentException("Cabinet facing must be horizontal");
        };
    }

    private static final Layout[][] LAYOUTS = new Layout[HORIZONTAL.size()][3];
    static {
        for (Direction facing : HORIZONTAL) {
            Layout[] row = LAYOUTS[facingIndex(facing)];
            row[0] = create(facing, 0, false);
            row[1] = create(facing, 1, false);
            row[2] = create(facing, 0, true);
        }
    }

    public static Layout layout(Direction facing,int slot,boolean wide) {
        if(slot<0||slot>1)throw new IllegalArgumentException("Cabinet slot must be 0 or 1");
        return LAYOUTS[facingIndex(facing)][wide ? 2 : slot];
    }

    private static Layout create(Direction facing, int slot, boolean wide) {
        float x=wide?0:(facing==Direction.NORTH||facing==Direction.SOUTH?.25f:-.25f)*(slot==0?1:-1);
        float yaw=switch(facing){case NORTH->0;case SOUTH->(float)Math.PI;case EAST->-(float)Math.PI/2;case WEST->(float)Math.PI/2;default->throw new IllegalArgumentException("Cabinet facing must be horizontal");};
        return new Layout(facing==Direction.NORTH?x:facing==Direction.SOUTH?-x:0,.0125f,facing==Direction.EAST?x:facing==Direction.WEST?-x:0,yaw,.9f);
    }
    public static String connection(boolean left,boolean right){return left?(right?"middle":"right"):(right?"left":"single");}
    public static String neighbor(String current,boolean left,boolean connected) {
        // "right" denotes a cabinet with a neighbour on its left.
        boolean keepOther = switch (current) {
            case "single" -> false;
            case "middle" -> true;
            case "left" -> left;
            case "right" -> !left;
            default -> throw new IllegalArgumentException(current);
        };
        return left ? connection(connected, keepOther) : connection(keepOther, connected);
    }
}
