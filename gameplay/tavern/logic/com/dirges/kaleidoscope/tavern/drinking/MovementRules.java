package com.dirges.kaleidoscope.tavern.drinking;

public final class MovementRules {
    private MovementRules() { }
    public record Motion(double x,double y,double z) {
        public boolean finite() { return Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z); }
    }
    public static Motion boat(Motion input,int amplifier,boolean forward) {
        double x=input.x,z=input.z;
        if(forward) {
            float multiplier=1.3f+Math.min(amplifier*.2f,1f); x*=multiplier; z*=multiplier;
            if (x*x + z*z > 1.2 * 1.2) {
                double ratio = 1.2 / Math.hypot(x, z);
                x *= ratio;
                z *= ratio;
            }
        } else {
            if (x*x + z*z <= 1e-4) return input;
            x *= .85f;
            z *= .85f;
        }
        return new Motion(x,input.y,z);
    }
    public static Motion jump(Motion input,float power,boolean sprint,float yaw,boolean reverse) {
        if(power<=1e-5f) return input;
        double y=reverse?-Math.max(input.y,power):Math.max(input.y,power);
        float angle=yaw*(float)(Math.PI/180);
        return new Motion(input.x+(sprint?-Math.sin(angle)*.2:0),y,input.z+(sprint?Math.cos(angle)*.2:0));
    }
    public static final class Jumps {
        private int remaining;
        private boolean down;
        public boolean press(int amplifier,boolean ground,boolean climbing,boolean pressed,boolean falling,boolean allowed) {
            if(amplifier<0 || amplifier>255) throw new IllegalArgumentException("Invalid multi-jump amplifier");
            if(ground||climbing) remaining=amplifier+1;
            boolean jump=!ground && !down && remaining>0 && falling && pressed && allowed;
            down=pressed; return jump;
        }
        public void spend() { if(remaining<=0) throw new IllegalStateException("No air jumps left"); remaining--; }
        public void reset() { remaining=0; down=false; }
        public int remaining() { return remaining; }
    }
}
