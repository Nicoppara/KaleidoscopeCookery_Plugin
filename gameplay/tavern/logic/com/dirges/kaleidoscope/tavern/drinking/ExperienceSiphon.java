package com.dirges.kaleidoscope.tavern.drinking;

public final class ExperienceSiphon {
    public static final double RADIUS=8,TOUCH_DISTANCE=1.5;
    public static final int INTERVAL=5;
    public record Pull(boolean touch,double x,double y,double z){ }
    private ExperienceSiphon(){ }
    public static Pull pull(double px, double py, double pz, double ox, double oy, double oz) {
        float dx = (float) (ox - px), dy = (float) (oy - py), dz = (float) (oz - pz);
        float squared = dx * dx + dy * dy + dz * dz;
        double x = px - ox, y = py + .5 - oy, z = pz - oz;
        double length = Math.sqrt(x * x + y * y + z * z);
        if (!Double.isFinite(length) || !Float.isFinite(squared))
            throw new IllegalArgumentException("Invalid XP attraction positions");
        // Speed is capped within one block, including a coincident orb.
        float distance = squared <= 1 ? 1 : (float) Math.sqrt(squared);
        boolean touch = distance < TOUCH_DISTANCE;
        if (length < 1e-4) return new Pull(touch, 0, 0, 0);
        double scale = (.5 + 1d / distance) / length;
        return new Pull(touch, x * scale, y * scale, z * scale);
    }
}
