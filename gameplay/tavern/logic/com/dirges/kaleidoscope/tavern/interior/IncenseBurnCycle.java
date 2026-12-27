package com.dirges.kaleidoscope.tavern.interior;

import org.bukkit.util.BoundingBox;

public final class IncenseBurnCycle {
    public static final int INTERVAL=120,CURE_TICKS=60,RADIUS=32;
    public record Mode(boolean open,boolean powered){
        private static final Mode[] STATES = {
            new Mode(false, false), new Mode(false, true),
            new Mode(true, false), new Mode(true, true)
        };

        public static Mode of(boolean open, boolean powered) {
            return STATES[(open ? 2 : 0) + (powered ? 1 : 0)];
        }

        public Mode toggle() { return of(!open, powered); }
        public Mode power(boolean signal) { return powered == signal ? this : of(signal, signal); }
    }
    private IncenseBurnCycle(){ }
    public static boolean due(long time,long previous){return time!=previous&&time%INTERVAL==0;}
    public static BoundingBox area(int x,int y,int z){return new BoundingBox(x-RADIUS,y-RADIUS,z-RADIUS,x+RADIUS+1d,y+RADIUS+1d,z+RADIUS+1d);}
}
