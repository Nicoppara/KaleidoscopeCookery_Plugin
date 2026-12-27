package com.dirges.kaleidoscope.grilling.orchard;

import java.util.*;
import java.util.function.*;

/** Build the source tree before touching the world; blocked leaves retain the source RNG order. */
public final class PepperTreePlan {
    public static final String SOIL_TAG="kaleidoscope_grilling:pepper_tree_soil";
    public record Pos(int x,int y,int z) { }
    public record Cell(Pos pos,boolean log,int distance,boolean pepper) { }
    private static final int[][] CROWN = {{0,0},{-1,0},{1,0},{0,-1},{0,1}};
    private PepperTreePlan() { }
    public static List<Cell> create(IntUnaryOperator nextInt,DoubleSupplier nextFloat,IntPredicate columnClear,Predicate<Pos> empty,boolean dirt) {
        int height=2+nextInt.applyAsInt(2);
        for(int y=0;y<height+3;y++) if(!columnClear.test(y)) return List.of();
        if(!dirt) return List.of();
        var cells=new LinkedHashMap<Pos,Cell>(32);
        for(int y=0;y<=height;y++) {Pos pos=new Pos(0,y,0);cells.put(pos,new Cell(pos,true,0,false));}
        for(int x=-1;x<=1;x++) for(int z=-1;z<=1;z++) leaf(cells,new Pos(x,height,z),height,empty,nextInt);
        for(int[] offset:CROWN) leaf(cells,new Pos(offset[0],height+1,offset[1]),height,empty,nextInt);
        for(int x=-1;x<=1;x++) for(int z=-1;z<=1;z++) {
            if(x==0 && z==0) continue;
            if(nextFloat.getAsDouble()<.4f) continue;
            leaf(cells,new Pos(x,height-1,z),height,empty,nextInt);
        }
        if(height-2>0) for(int d=-1;d<=1;d+=2) {
            if(nextFloat.getAsDouble()<.5f) continue;
            leaf(cells,new Pos(d,height-2,0),height,empty,nextInt);
            leaf(cells,new Pos(0,height-2,d),height,empty,nextInt);
        }
        return List.copyOf(cells.values());
    }
    private static void leaf(Map<Pos,Cell> cells,Pos pos,int height,Predicate<Pos> empty,IntUnaryOperator nextInt) {
        if(cells.containsKey(pos) || !empty.test(pos)) return;
        int distance=Math.max(1,Math.min(7,Math.abs(pos.x)+Math.abs(pos.z)+Math.max(0,pos.y-height)));
        cells.put(pos,new Cell(pos,false,distance,nextInt.applyAsInt(4)==0));
    }
}
