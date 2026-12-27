package net.kaleidoscope.client;

final class Motion {
    static final int PRESS_TICKS=9;
    static Press press(float tick) {
        float t=Math.clamp(tick/6f,0f,1f);
        return new Press(t*t*t,smooth(Math.clamp((tick-6f)/3f,0f,1f)));
    }
    record Press(float slam,float recovery) {
        float blend(float from,float to){return from+(to-from)*recovery;}
        float arm(float rest){return blend(-2.85f+2.13f*slam,rest);}
        float scale(){return blend(1.35f,1);}
        float angle(boolean first){return blend(first?-72+108*slam:8+82*slam,0);}
        float x(boolean first,float side){return blend(0,side*(first?.48f:-.34f));}
        float y(boolean first){return first?blend(-1.08f+.82f*slam,-.52f):blend(-.72f+1.18f*slam,.54f);}
        float z(boolean first){return first?blend(-.48f-.48f*slam,-.72f):blend(-.12f-.42f*slam,-.12f);}
    }
    static float bite(float tick,float duration) {
        if(tick<0 || tick>=duration) return 0;
        float blend=Math.min(1,Math.min(tick,duration-tick)/3);
        return smooth(blend)*(.8f+.2f*(float)Math.cos(tick*Math.PI/4));
    }
    private static float smooth(float t) {return t*t*(3-2*t);}
}
