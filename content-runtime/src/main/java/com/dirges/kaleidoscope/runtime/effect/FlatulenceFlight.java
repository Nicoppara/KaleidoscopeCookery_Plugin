package com.dirges.kaleidoscope.runtime.effect;

// The upstream DistanceTrigger uses the absolute Y difference from the first sampled block.
enum FlatulenceFlight {
    BOOST(100,320), CLOUDS(300,500), RECOIL(1000,1200), ORBIT(3000,3200);
    private final int distance, ceiling;
    final String event;
    private static final FlatulenceFlight[] GOALS=values();

    FlatulenceFlight(int distance,int ceiling){
        this.distance=distance;
        this.ceiling=ceiling;
        this.event="nitrogen_"+distance;
    }

    int bit(){return 1<<ordinal();}

    record Boost(double maxSpeed, double acceleration) {}

    static final class Progress {
        private final int start;
        private int awarded;
        private double lastY, impulse;
        private int lastTick;

        Progress(int start) { this.start = start; }

        <T> void check(double y, java.util.function.BiConsumer<T,String> award, T player) {
            int fresh=reached(start,y) & ~awarded;
            if(fresh==0)return;
            for(var goal:GOALS)if((fresh & goal.bit())!=0){
                award.accept(player,goal.event);
                awarded|=goal.bit();
            }
        }

        double boost(double velocity, boolean grounded, int tick, double y, Boost boost) {
            // Reconstruct residual upward velocity only when another boost is requested.
            int elapsed=tick-lastTick;
            double rise=y-lastY;
            if(!grounded && elapsed>0 && elapsed<=40 && rise>0 && rise<=3.9*elapsed) {
                double residual=(impulse+3.92)*Math.pow(.98,elapsed)-3.92;
                if(residual>0)velocity=Math.max(velocity,Math.min(residual,Math.min(boost.maxSpeed(),rise/elapsed)));
            }
            lastTick=tick;
            lastY=y;
            impulse=Math.min(boost.maxSpeed(),velocity+boost.acceleration());
            return impulse;
        }
    }

    static int reached(int start,double current){
        if(start < -60)return 0;
        int result=0;
        for(var goal:GOALS)
            if(current<=goal.ceiling && Math.abs(current-start)>=goal.distance)result|=goal.bit();
        return result;
    }
}
