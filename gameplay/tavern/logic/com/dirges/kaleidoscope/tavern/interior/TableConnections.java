package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.core.util.Direction;

/** Source table rows lock their axis while connected; isolated tables can join either axis. */
public final class TableConnections {
    public record State(Direction.Axis axis,int position) { }
    private static final State[][] STATES = new State[Direction.Axis.values().length][4];
    static {
        for (var axis : Direction.Axis.values()) {
            for (int i = 0; i < 4; i++) STATES[axis.ordinal()][i] = new State(axis, i);
        }
    }
    static State state(Direction.Axis axis, int position) { return STATES[axis.ordinal()][position]; }
    private TableConnections(){ }
    public static boolean canCheck(State self,Direction.Axis axis){return axis!=Direction.Axis.Y&&(self.position==0||self.axis==axis);}
    public static State update(State self,Direction.Axis axis,State positive,State negative){
        if(!canCheck(self,axis))return self;
        boolean a=positive!=null&&(positive.axis==axis||positive.position==0),b=negative!=null&&(negative.axis==axis||negative.position==0);
        return a || b ? state(axis, a ? (b ? 2 : 1) : 3) : state(self.axis, 0);
    }
}
