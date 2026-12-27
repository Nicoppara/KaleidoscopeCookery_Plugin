package com.dirges.kaleidoscope.tavern.cellar;

public final class GlassHolderLayout {
    public record Offset(float x,float y,float z) { }
    public enum Action {PASS,OCCUPIED,PUT,TAKE}
    public record Transfer(Action action,int hand,int stored) { }
    private GlassHolderLayout(){ }
    public static Transfer transfer(int stored,int hand,boolean emptyCup,boolean creative) {
        if(stored<0||hand<0)throw new IllegalArgumentException("Negative cup count");
        if(hand==0)return stored==0?new Transfer(Action.PASS,0,0):new Transfer(Action.TAKE,1,stored-1);
        if(!emptyCup)return new Transfer(Action.PASS,hand,stored);
        if(stored>0)return new Transfer(Action.OCCUPIED,hand,stored);
        return new Transfer(Action.PUT,creative?hand:hand-1,1);
    }
    public static int slot(double x,double z) {
        if(!Double.isFinite(x)||!Double.isFinite(z)||x<0||x>1||z<0||z>1)return -1;
        return (x>.5?1:0)+(z>.5?2:0);
    }
    // Displays rotate around their centre, so the four positions are centre-relative.
    private static final Offset[] OFFSETS = {
        new Offset(-.25f, -.24f, -.25f), new Offset(.25f, -.24f, -.25f),
        new Offset(-.25f, -.24f, .25f), new Offset(.25f, -.24f, .25f)
    };

    public static Offset offset(int slot) {
        if(slot<0||slot>3)throw new IllegalArgumentException("Glassware holder slot must be 0..3");
        return OFFSETS[slot];
    }
}
