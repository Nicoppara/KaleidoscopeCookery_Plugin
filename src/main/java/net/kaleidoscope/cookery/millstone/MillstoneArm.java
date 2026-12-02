package net.kaleidoscope.cookery.millstone;

final class MillstoneArm {
    static final float FRAME_Y = .6f;
    static final float JOINT_Y = FRAME_Y + 13f / 16;
    static final float JOINT_RADIUS = 17f / 16;
    static final float DRAWBAR_LENGTH = 29f / 16;
    static final float TIP_RADIUS = JOINT_RADIUS + DRAWBAR_LENGTH;
    static final double HALF_WIDTH = 2d / 16;

    private MillstoneArm() {}

    static float tilt(double rise) {
        return (float) Math.atan2(rise, TIP_RADIUS);
    }

    static float lengthScale(float tilt) {
        return (float) (1 / Math.cos(tilt));
    }
}
