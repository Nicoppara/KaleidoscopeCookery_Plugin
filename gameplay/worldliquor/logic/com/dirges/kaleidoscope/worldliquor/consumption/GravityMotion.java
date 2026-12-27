package com.dirges.kaleidoscope.worldliquor.consumption;

final class GravityMotion {
    private GravityMotion(){ }
    static double boost(boolean flying,boolean water,boolean lava,boolean levitation,boolean slowFalling){return flying||water||lava||levitation?0:slowFalling?.09:.16;}
    static double levitation(int amplifier){if(amplifier<0)throw new IllegalArgumentException("Missing levitation");return -.05*((double)amplifier+1);}
    static double eyeOffset(float height,float eyeHeight){return height-2d*eyeHeight;}
    record Chunks(int minX,int minZ,int maxX,int maxZ) { }
    static Chunks collisionChunks(double minX,double minZ,double maxX,double maxZ) {
        if(!Double.isFinite(minX)||!Double.isFinite(minZ)||!Double.isFinite(maxX)||!Double.isFinite(maxZ)||minX>maxX||minZ>maxZ)return null;
        // Collision block neighbors and entity-section queries extend beyond the shifted player box.
        int left = chunk(minX - 3), right = chunk(maxX + 3);
        int near = chunk(minZ - 3), far = chunk(maxZ + 3);
        if (right - left > 8 || far - near > 8) return null;
        return new Chunks(left, near, right, far);
    }

    private static int chunk(double coordinate) {
        return (int) Math.floor(coordinate) >> 4;
    }
}
