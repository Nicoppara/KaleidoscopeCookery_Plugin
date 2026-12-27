package com.dirges.kaleidoscope.tavern.cellar;

import net.momirealms.craftengine.core.util.Direction;

public final class CellarLayout {
    public record Layout(float x,float y,float z,float yaw,float pitch) { }
    private CellarLayout(){ }
    public static int slot(Direction facing,Direction face,double x,double y,double z) {
        if(face!=facing||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z))return -1;
        double horizontal=switch(facing){case NORTH->1-x;case SOUTH->x;case EAST->1-z;case WEST->z;default->Double.NaN;};
        if(!Double.isFinite(horizontal)||horizontal<0||horizontal>1||y<0||y>1)return -1;
        int column=Math.min(2,(int)(horizontal*3)),row=2-Math.min(2,(int)(y*3));
        return column+row*3;
    }
    private static final Layout[][] LAYOUTS = new Layout[CabinetLayout.HORIZONTAL.size()][9];
    static {
        for (Direction facing : CabinetLayout.HORIZONTAL) {
            Layout[] row = LAYOUTS[CabinetLayout.facingIndex(facing)];
            for (int slot = 0; slot < row.length; slot++) row[slot] = create(facing, slot);
        }
    }

    public static Layout layout(Direction facing,int slot) {
        if(slot<0||slot>=9)throw new IllegalArgumentException("Cellar slot must be 0..8");
        return LAYOUTS[CabinetLayout.facingIndex(facing)][slot];
    }

    private static Layout create(Direction facing, int slot) {
        float x=.825f-(slot%3)*.325f-.5f,y=.78f-(slot/3)*.29f-.5f,z=-.125f;
        float yaw=CabinetLayout.layout(facing,0,true).yaw();
        return new Layout(facing==Direction.NORTH?x:facing==Direction.SOUTH?-x:facing==Direction.EAST?-z:z,y,
            facing==Direction.NORTH?z:facing==Direction.SOUTH?-z:facing==Direction.EAST?x:-x,yaw,-(float)Math.PI/2);
    }
    public static boolean rising(boolean previous,boolean next){return !previous&&next;}
    public static double launchFactor(double unit){if(!Double.isFinite(unit)||unit<0||unit>=1)throw new IllegalArgumentException("Expected [0,1) random value");return .5+unit*2;}
}
