package com.dirges.kaleidoscope.grilling.cookery;

import net.momirealms.craftengine.core.util.Direction;
import java.util.List;

public final class ApplianceShapes {
    public record Box(double x,double y,double z,double maxX,double maxY,double maxZ) { }
    public static final Box PLATE=new Box(1,0,1,15,7,15);
    public static final List<Box> BOTTLES=List.of(new Box(5,0,5,11,12.25,11),new Box(2,0,4,15,12.25,14),new Box(2,0,1.25,15,12.25,15),new Box(.75,0,1.75,15,12.25,16));
    // Same bottom iron-trapdoor geometry as the kitchen frying pan, on both client and server.
    private static final Box GRILL=new Box(0,0,0,16,3,16);
    private ApplianceShapes(){ }
    public static Box grill(Direction facing){return GRILL;}
}
