package com.dirges.kaleidoscope.grilling.consumption;

final class InvincibilityParticles {
    record Offset(double x,double y,double z) { }
    private InvincibilityParticles(){ }
    static boolean due(long now,long previous) {
        if(now<0)return false;
        previous=Math.max(0,previous);
        // A destination world's clock may precede the stored time; do not silence the effect until it catches up.
        return now<previous||now-previous>=6;
    }
    static Offset orbit(double angleSample,double heightSample) {
        double angle=angleSample*Math.PI*2;
        return new Offset(Math.cos(angle)*.45,.3+heightSample*1.4,Math.sin(angle)*.45);
    }
}
