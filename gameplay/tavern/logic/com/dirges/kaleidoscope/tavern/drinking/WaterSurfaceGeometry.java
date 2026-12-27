package com.dirges.kaleidoscope.tavern.drinking;

import java.util.List;

/** The source checks twelve specific cells, not a full 3x3x2 scan or only source water. */
public final class WaterSurfaceGeometry {
    public record Offset(int x,int y,int z) { }
    public record Bounds(double minX,double minY,double minZ,double maxX,double maxY,double maxZ) { }
    public static final List<Offset> OFFSETS=List.of(new Offset(1,0,1),new Offset(1,0,0),new Offset(1,-1,0),new Offset(1,0,-1),
            new Offset(0,0,1),new Offset(0,0,0),new Offset(0,-1,0),new Offset(0,0,-1),
            new Offset(-1,0,1),new Offset(-1,0,0),new Offset(-1,-1,0),new Offset(-1,0,-1));
    private WaterSurfaceGeometry(){ }
    public static boolean overlapsColumn(Bounds bounds, int x, int z) {
        return bounds.maxX > x && bounds.minX < x + 1d && bounds.maxZ > z && bounds.minZ < z + 1d;
    }

    public static boolean intersects(Bounds bounds,int x,int y,int z,double height) {
        return overlapsColumn(bounds, x, z) && intersectsHeight(bounds, y, height);
    }

    public static boolean intersectsHeight(Bounds bounds, int y, double height) {
        if(!Double.isFinite(height)||height<=0||height>1)return false;
        double surface=y+height;
        return bounds.maxY > surface && bounds.minY < surface + 1;
    }
    public static double raise(double previous,double entityY,int blockY,double height) {
        double candidate=blockY+height-entityY;
        return Double.isFinite(candidate)&&candidate>previous?candidate:previous;
    }
}
